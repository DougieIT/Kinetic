package com.specknet.pdiotapp.monitoring

import android.content.Context
import android.content.Intent
import android.util.Log
import com.specknet.pdiotapp.classification.ActivityClassifier
import com.specknet.pdiotapp.classification.ClassificationSession
import com.specknet.pdiotapp.classification.InferenceWorker
import com.specknet.pdiotapp.classification.ModelConfig
import com.specknet.pdiotapp.classification.SensorWindow
import com.specknet.pdiotapp.classification.loadModelFile
import com.specknet.pdiotapp.history.PredictionRecorder
import com.specknet.pdiotapp.utils.Constants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import org.tensorflow.lite.Interpreter

/** Each uninterrupted stream belongs to exactly one successful login. */
internal class MonitoringClassifier(
    private val currentUser: () -> MonitoringSession.User?,
    predict: CoroutineScope.(Array<FloatArray>) -> List<String>,
    private val publish: (MonitoringSession.User, List<String>) -> Unit,
    release: () -> Unit
) {
    private class Stream(val user: MonitoringSession.User) {
        val window = SensorWindow(50)
        val timing = ClassificationSession()
    }

    private class Input(val source: Stream, val readings: Array<FloatArray>)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var stream: Stream? = null
    private var closed = false

    private val inference = InferenceWorker<Input, Pair<Stream, List<String>>>(
        scope,
        predict = { input ->
            val outputs = if (isCurrent(input.source)) predict(input.readings) else emptyList()
            input.source to outputs
        },
        publish = { (source, outputs) ->
            synchronized(this) {
                if (outputs.isNotEmpty() && isCurrent(source)) publish(source.user, outputs)
            }
        },
        close = release
    )

    @Synchronized
    private fun isCurrent(source: Stream) =
        stream === source && source.user === currentUser()

    @Synchronized
    fun onReading(x: Float, y: Float, z: Float) {
        if (closed) return
        val user = currentUser() ?: return reset()
        val active = stream?.takeIf { it.user === user } ?: Stream(user).also { stream = it }
        active.window.add(x, y, z)
        active.timing.snapshotIfDue(active.window)?.let { inference.submit(Input(active, it)) }
    }

    @Synchronized
    fun reset() {
        stream = null
    }

    @Synchronized
    fun close() {
        closed = true
        stream = null
        scope.cancel()
    }

    companion object {
        @JvmStatic
        fun create(context: Context, recorder: PredictionRecorder): MonitoringClassifier {
            // Only the sequential inference worker loads, runs and closes these models.
            val models = mutableListOf<Interpreter>()
            return MonitoringClassifier(
                currentUser = MonitoringSession::currentUser,
                predict = { readings ->
                    try {
                        while (models.size < 3) {
                            ensureActive()
                            models.add(Interpreter(context.assets.loadModelFile("TRY_2.tflite")))
                        }
                        models.map { model ->
                            ensureActive()
                            ActivityClassifier.runModel(
                                model, readings, ModelConfig.try2Normalization, ModelConfig.activityLabels
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e("MonitoringClassifier", "Prediction failed", e)
                        emptyList()
                    }
                },
                publish = { user, predictions ->
                    predictions.forEach { recorder.record(user.email, it) }
                    context.sendBroadcast(Intent(Constants.ACTION_ACTIVITY_PREDICTION).apply {
                        setPackage(context.packageName)
                        putExtra(Constants.PREDICTION_SESSION, user.token)
                        putStringArrayListExtra(Constants.PREDICTIONS, ArrayList(predictions))
                    })
                },
                release = { models.forEach { it.close() } }
            )
        }
    }
}

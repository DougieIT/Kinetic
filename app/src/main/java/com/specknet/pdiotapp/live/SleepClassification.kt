package com.specknet.pdiotapp.live

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.specknet.pdiotapp.R
import com.specknet.pdiotapp.classification.ActivityClassifier.runModel
import com.specknet.pdiotapp.classification.ClassificationSession
import com.specknet.pdiotapp.classification.ModelConfig.activityLabels
import com.specknet.pdiotapp.classification.ModelConfig.try2Normalization
import com.specknet.pdiotapp.classification.SensorWindow
import com.specknet.pdiotapp.classification.loadModelFile
import com.specknet.pdiotapp.utils.Constants
import com.specknet.pdiotapp.sensor.RESpeckLiveData
import org.tensorflow.lite.Interpreter
import java.io.IOException
import java.time.Duration
import java.time.LocalDateTime

class SleepClassification : AppCompatActivity() {

    lateinit var wakefulModel : Interpreter
    lateinit var turningModel : Interpreter
    lateinit var respeckLiveUpdateReceiver: BroadcastReceiver
    lateinit var wakefulTextView: TextView
    lateinit var turnsTextView: TextView
    lateinit var efficiencyTextView: TextView
    lateinit var startRecordButton : Button
    lateinit var qualityTextView: TextView

    lateinit var startedRecording : LocalDateTime

    var lastPosition = "N/A"
    var turns = 0

    var sleepingReadings = 0

    var recording : Boolean = false

    val turnPositionMap: Map<Int, String> = mapOf(

        0 to "lying on back",
        1 to "lying on left",
        2 to "lying on stomach",
        3 to "lying on right",

    )


    @RequiresApi(Build.VERSION_CODES.O)
    @SuppressLint("MissingInflatedId")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Set the layout for this activity
        setContentView(R.layout.activity_sleep)

        wakefulTextView = findViewById(R.id.wakefulTextView)
        turnsTextView = findViewById(R.id.turnsTextView)
        efficiencyTextView = findViewById(R.id.efficiencyTextView)
        startRecordButton = findViewById(R.id.startRecordingButton)

        try {
            wakefulModel = Interpreter(assets.loadModelFile("TRY_2.tflite"))
            turningModel = Interpreter(assets.loadModelFile("TRY_2.tflite"))
        } catch (e: IOException) {
            Log.e("ModelError", "Error loading models", e)
        }

        startRecordButton.setOnClickListener {
            Log.d("RECORDING: ", recording.toString())
            if (recording) {
                startRecordButton.text = "Start Recording"
                startRecordButton.setBackgroundColor(ContextCompat.getColor(this, R.color.green_theme))
                wakefulTextView.text = "N/A"
                turnsTextView.text = "0"
                efficiencyTextView.text = "N/A"
                recording = false
            } else {
                startedRecording = LocalDateTime.now()
                startRecordButton.setText("Stop Recording")
                startRecordButton.setBackgroundColor(ContextCompat.getColor(this, R.color.red))
                lastPosition = "N/A"
                turns = 0
                sleepingReadings = 0
                recording = true
            }
        }
        respeckListener(windowSize=50)
    }

    fun respeckListener(windowSize: Int) {
        // Set up the broadcast receiver
        if (recording) {
            val session = ClassificationSession()
            respeckLiveUpdateReceiver = object : BroadcastReceiver() {
                private val sensorWindow = SensorWindow(windowSize)

                @RequiresApi(Build.VERSION_CODES.O)
                override fun onReceive(context: Context, intent: Intent) {
                    Log.d("receives data", "receives data")
                    if (intent.action == Constants.ACTION_RESPECK_LIVE_BROADCAST) {

                        val liveData =
                            intent.getSerializableExtra(Constants.RESPECK_LIVE_DATA) as RESpeckLiveData

                        // Get all relevant intent contents
                        val x = liveData.accelX
                        val y = liveData.accelY
                        val z = liveData.accelZ

                        sensorWindow.add(x, y, z)
                        Log.d("window size", sensorWindow.size.toString())
                        if (sensorWindow.isReady) {
                            Log.d("correct window size", "correct window size")
                        }
                        session.snapshotIfDue(sensorWindow)?.let { inputData ->
                            runOnUiThread {
                                Log.d("UI thread", "UI Thread")
                                // Wakefulness
                                Log.d("tensor shape", "1, ${inputData.size}, 3")
                                Log.d("Running model", "Running model")
                                val wakefulModelOutput = runModel(
                                    wakefulModel,
                                    arrayOf(*inputData),
                                    try2Normalization, activityLabels
                                )
                                wakefulTextView.text = wakefulModelOutput

                                // Position Changes
                                Log.d("tensor shape", "1, ${inputData.size}, 3")
                                Log.d("Running model", "Running model")
                                val turnModelOutput = runModel(
                                    turningModel,
                                    arrayOf(*inputData),
                                    try2Normalization,
                                    activityLabels
                                )  // need new params here
                                if (turnModelOutput != lastPosition) {
                                    turns = turns + 1
                                    turnsTextView.text = turns.toString()
                                }
                                lastPosition = turnModelOutput

                                // Efficiency
                                var totalTimeMeasured = Duration.between(startedRecording, LocalDateTime.now())
                                var secondsBetween = totalTimeMeasured.seconds
                                var readings = secondsBetween/2
                                if (wakefulModelOutput == "Awake"){
                                    sleepingReadings += 1
                                }


                                val sleep_effiency = sleepingReadings / readings
                                efficiencyTextView.text = (100 * sleep_effiency).toString()

                                // Quality Index
                                val idealSleepDuration = 8 * 60 * 60

                                val durationFactor = 1 - Math.abs(secondsBetween - idealSleepDuration).toDouble() / idealSleepDuration

                                val maxExpectedTurns = 40
                                val turnFactor = 1 - Math.min(turns.toDouble() / maxExpectedTurns, 1.0)

                                val w1 = 0.4 // Weight for efficiency
                                val w2 = 0.3 // Weight for duration factor
                                val w3 = 0.3 // Weight for turn factor

                                val sqi = (w1 * (sleep_effiency) + (w2 * durationFactor) + (w3 * turnFactor))
                                qualityTextView.text = sqi.toString()



                            }
                        }
                    }
                }
            }
        }

    }


}
package com.specknet.pdiotapp.live

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.interfaces.datasets.ILineDataSet
import com.specknet.pdiotapp.R
import com.specknet.pdiotapp.classification.ActivityClassifier.normalize
import com.specknet.pdiotapp.classification.ActivityClassifier.runModel
import com.specknet.pdiotapp.classification.ClassificationSession
import com.specknet.pdiotapp.classification.ModelConfig.activityLabels
import com.specknet.pdiotapp.classification.ModelConfig.try2Normalization
import com.specknet.pdiotapp.classification.NormalizationParams
import com.specknet.pdiotapp.classification.SensorWindow
import com.specknet.pdiotapp.classification.loadModelFile
import com.specknet.pdiotapp.database.AppDatabase
import com.specknet.pdiotapp.history.ActivityRepository
import com.specknet.pdiotapp.utils.Constants
import com.specknet.pdiotapp.utils.RESpeckLiveData
import com.specknet.pdiotapp.utils.ThingyLiveData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import org.tensorflow.lite.Interpreter
import java.io.IOException

class LiveDataActivity : AppCompatActivity() {
    private val MAX_DATA_SET_SIZE = 200

    // Global graph variables
    lateinit var dataSet_res_accel_x: LineDataSet
    lateinit var dataSet_res_accel_y: LineDataSet
    lateinit var dataSet_res_accel_z: LineDataSet

    lateinit var dataSet_thingy_accel_x: LineDataSet
    lateinit var dataSet_thingy_accel_y: LineDataSet
    lateinit var dataSet_thingy_accel_z: LineDataSet

    var time = 0f
    lateinit var allRespeckData: LineData
    lateinit var allThingyData: LineData

    private lateinit var activityRepository: ActivityRepository

    lateinit var respeckChart: LineChart
    lateinit var thingyChart: LineChart

    lateinit var wakefulTextView: TextView
    lateinit var physicalTextView: TextView
    lateinit var socialTextView: TextView
    // **New TextView for TRY_3.tflite model**
//    lateinit var physicalTextViewNew: TextView

    // Global broadcast receiver so we can unregister it
    lateinit var respeckLiveUpdateReceiver: BroadcastReceiver
    lateinit var thingyLiveUpdateReceiver: BroadcastReceiver
    lateinit var looperRespeck: Looper
    lateinit var looperThingy: Looper

    lateinit var user_email: String

    val filterTestRespeck = IntentFilter(Constants.ACTION_RESPECK_LIVE_BROADCAST)
    val filterTestThingy = IntentFilter(Constants.ACTION_THINGY_BROADCAST)

    // Model interpreters
    lateinit var wakefulModel: Interpreter
    lateinit var physicalModel: Interpreter
    lateinit var socialModel: Interpreter
    // **New Interpreter for TRY_3.tflite**
    lateinit var physicalModelNew: Interpreter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_live_data)
        Log.d("UI FLOW:", "LIVE DATA")


        val db = AppDatabase.getDatabase(applicationContext)
        activityRepository = ActivityRepository(db.activityHistoryManager())

        user_email = intent.getStringExtra("user_email") ?: "No User"

        Log.d("THINGY LIVE", Constants.ACTION_RESPECK_LIVE_BROADCAST)
        Log.d("RESPECK LIVE", Constants.ACTION_THINGY_BROADCAST)

        socialTextView = findViewById(R.id.socialTextView)
        physicalTextView = findViewById(R.id.physicalTextView)
        wakefulTextView = findViewById(R.id.wakefulTextView)
        // **Initialize the new TextView**
//        physicalTextViewNew = findViewById(R.id.physicalTextView)
        setupCharts()

        Log.d("Preload tensor", "got here")
        try {
            wakefulModel = Interpreter(assets.loadModelFile("TRY_2.tflite"))
            physicalModel = Interpreter(assets.loadModelFile("TRY_2.tflite"))
            socialModel = Interpreter(assets.loadModelFile("TRY_2.tflite"))
            // **Load the new physical model**
        } catch (e: IOException) {
            Log.e("ModelError", "Error loading models", e)
        }
        Log.d("Postload tensor", "got here")

        // **2. Update the modelToTextBox map to include the new model and its normalization parameters**
        val modelToTextBox: Map<Interpreter, Pair<TextView, NormalizationParams>> = mapOf(
            wakefulModel to Pair(wakefulTextView, try2Normalization),
            physicalModel to Pair(physicalTextView, try2Normalization),
            socialModel to Pair(socialTextView, try2Normalization),
        )

        val windowSize = 50  // Adjust based on model requirements

        respeckListener(windowSize, modelToTextBox)
        thingyListener()
    }

    fun respeckListener(windowSize: Int, modelViewMap: Map<Interpreter, Pair<TextView, NormalizationParams>>) {
        // Set up the broadcast receiver
        val session = ClassificationSession()
        respeckLiveUpdateReceiver = object : BroadcastReceiver() {
            private val sensorWindow = SensorWindow(windowSize)

            override fun onReceive(context: Context, intent: Intent) {
                Log.d("receives data", "receives data")
                if (intent.action == Constants.ACTION_RESPECK_LIVE_BROADCAST) {

                    val liveData = intent.getSerializableExtra(Constants.RESPECK_LIVE_DATA) as RESpeckLiveData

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
                            // Run each model with its corresponding normalization parameters
                            modelViewMap.forEach { (model, pair) ->
                                val (textbox, params) = pair
                                Log.d("tensor shape", "1, ${inputData.size}, 3")
                                Log.d("Running model", "Running model")
                                val modelOutput = runModel(model, arrayOf(*inputData), params, activityLabels)
                                textbox.text = modelOutput
                                GlobalScope.launch(Dispatchers.IO) {
                                    try {
                                        Log.d("Database entry", "Inserting activity log")
                                        val prediction = activityRepository.recordPrediction(user_email, modelOutput)
                                        Log.d(
                                            "input data",
                                            "Timestamp: ${prediction.timeStamp} Email: $user_email Activity: $modelOutput"
                                        )
                                        Log.d("Database entry", "Activity log inserted")
                                    } catch (e: Exception) {
                                        Log.e("DatabaseError", "Error inserting activity log", e)
                                    }
                                }
                            }
                        }
                    }

                    time += 1
                    updateGraph("respeck", x, y, z) // Visualizing raw data
                }
            }
        }

        // Register receiver on another thread
        val handlerThreadRespeck = HandlerThread("bgThreadRespeckLive")
        handlerThreadRespeck.start()
        looperRespeck = handlerThreadRespeck.looper
        val handlerRespeck = Handler(looperRespeck)
        this.registerReceiver(respeckLiveUpdateReceiver, filterTestRespeck, null, handlerRespeck)
    }

    fun thingyListener() {
        thingyLiveUpdateReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {

                Log.i("thread", "I am running on thread = " + Thread.currentThread().name)

                val action = intent.action

                if (action == Constants.ACTION_THINGY_BROADCAST) {

                    val liveData =
                        intent.getSerializableExtra(Constants.THINGY_LIVE_DATA) as ThingyLiveData
                    Log.d("Live", "onReceive: liveData = $liveData")

                    // Get all relevant intent contents
                    val x = liveData.accelX
                    val y = liveData.accelY
                    val z = liveData.accelZ

                    // **Optional: Normalize the sensor data if needed**
                    // If Thingy data is also used with the model, normalize it similarly
                    // For demonstration, assuming Thingy data uses TRY_2 normalization
                    val normalizedReading = normalize(x, y, z, try2Normalization)

                    time += 1
                    updateGraph("thingy", x, y, z) // Visualizing raw data

                    // If you plan to use Thingy data with the model, implement buffering and model inference here
                    // Example:
                    /*
                    sensorDataBufferThingy.add(normalizedReading)
                    if (sensorDataBufferThingy.size > windowSize) {
                        sensorDataBufferThingy.removeAt(0)
                    }
                    if (sensorDataBufferThingy.size == windowSize) {
                        // Similar model inference as respeckListener
                    }
                    */
                }
            }
        }
        // Register receiver on another thread
        val handlerThreadThingy = HandlerThread("bgThreadThingyLive")
        handlerThreadThingy.start()
        looperThingy = handlerThreadThingy.looper
        val handlerThingy = Handler(looperThingy)
        this.registerReceiver(thingyLiveUpdateReceiver, filterTestThingy, null, handlerThingy)
    }

    fun setupCharts() {
        respeckChart = findViewById(R.id.respeck_chart)
        thingyChart = findViewById(R.id.thingy_chart)

        // Respeck

        time = 0f
        val entries_res_accel_x = ArrayList<Entry>()
        val entries_res_accel_y = ArrayList<Entry>()
        val entries_res_accel_z = ArrayList<Entry>()

        dataSet_res_accel_x = LineDataSet(entries_res_accel_x, "Accel X")
        dataSet_res_accel_y = LineDataSet(entries_res_accel_y, "Accel Y")
        dataSet_res_accel_z = LineDataSet(entries_res_accel_z, "Accel Z")

        dataSet_res_accel_x.setDrawCircles(false)
        dataSet_res_accel_y.setDrawCircles(false)
        dataSet_res_accel_z.setDrawCircles(false)

        dataSet_res_accel_x.setColor(
            ContextCompat.getColor(
                this,
                R.color.red
            )
        )
        dataSet_res_accel_y.setColor(
            ContextCompat.getColor(
                this,
                R.color.green
            )
        )
        dataSet_res_accel_z.setColor(
            ContextCompat.getColor(
                this,
                R.color.blue
            )
        )

        val dataSetsRes = ArrayList<ILineDataSet>()
        dataSetsRes.add(dataSet_res_accel_x)
        dataSetsRes.add(dataSet_res_accel_y)
        dataSetsRes.add(dataSet_res_accel_z)

        allRespeckData = LineData(dataSetsRes)
        respeckChart.data = allRespeckData
        respeckChart.invalidate()

        // Thingy

        time = 0f
        val entries_thingy_accel_x = ArrayList<Entry>()
        val entries_thingy_accel_y = ArrayList<Entry>()
        val entries_thingy_accel_z = ArrayList<Entry>()

        dataSet_thingy_accel_x = LineDataSet(entries_thingy_accel_x, "Accel X")
        dataSet_thingy_accel_y = LineDataSet(entries_thingy_accel_y, "Accel Y")
        dataSet_thingy_accel_z = LineDataSet(entries_thingy_accel_z, "Accel Z")

        dataSet_thingy_accel_x.setDrawCircles(false)
        dataSet_thingy_accel_y.setDrawCircles(false)
        dataSet_thingy_accel_z.setDrawCircles(false)

        dataSet_thingy_accel_x.setColor(
            ContextCompat.getColor(
                this,
                R.color.red
            )
        )
        dataSet_thingy_accel_y.setColor(
            ContextCompat.getColor(
                this,
                R.color.green
            )
        )
        dataSet_thingy_accel_z.setColor(
            ContextCompat.getColor(
                this,
                R.color.blue
            )
        )

        val dataSetsThingy = ArrayList<ILineDataSet>()
        dataSetsThingy.add(dataSet_thingy_accel_x)
        dataSetsThingy.add(dataSet_thingy_accel_y)
        dataSetsThingy.add(dataSet_thingy_accel_z)

        allThingyData = LineData(dataSetsThingy)
        thingyChart.data = allThingyData
        thingyChart.invalidate()
    }

    fun updateGraph(graph: String, x: Float, y: Float, z: Float) {
        if (graph == "respeck") {
            dataSet_res_accel_x.addEntry(Entry(time, x))
            dataSet_res_accel_y.addEntry(Entry(time, y))
            dataSet_res_accel_z.addEntry(Entry(time, z))

            limitDataSetSize(dataSet_res_accel_x, MAX_DATA_SET_SIZE)
            limitDataSetSize(dataSet_res_accel_y, MAX_DATA_SET_SIZE)
            limitDataSetSize(dataSet_res_accel_z, MAX_DATA_SET_SIZE)

            runOnUiThread {
                allRespeckData.notifyDataChanged()
                respeckChart.notifyDataSetChanged()
                respeckChart.invalidate()
                respeckChart.setVisibleXRangeMaximum(150f)
                respeckChart.moveViewToX(respeckChart.lowestVisibleX + 40)
            }
        } else if (graph == "thingy") {
            dataSet_thingy_accel_x.addEntry(Entry(time, x))
            dataSet_thingy_accel_y.addEntry(Entry(time, y))
            dataSet_thingy_accel_z.addEntry(Entry(time, z))

            limitDataSetSize(dataSet_thingy_accel_x, MAX_DATA_SET_SIZE)
            limitDataSetSize(dataSet_thingy_accel_y, MAX_DATA_SET_SIZE)
            limitDataSetSize(dataSet_thingy_accel_z, MAX_DATA_SET_SIZE)

            runOnUiThread {
                allThingyData.notifyDataChanged()
                thingyChart.notifyDataSetChanged()
                thingyChart.invalidate()
                thingyChart.setVisibleXRangeMaximum(150f)
                thingyChart.moveViewToX(thingyChart.lowestVisibleX + 40)
            }
        }
    }

    private fun limitDataSetSize(dataSet: LineDataSet, maxSize: Int) {
        while (dataSet.entryCount > maxSize) {
            dataSet.removeFirst()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(respeckLiveUpdateReceiver)
        unregisterReceiver(thingyLiveUpdateReceiver)
        looperRespeck.quit()
        looperThingy.quit()

        // Close interpreters to free resources
        wakefulModel.close()
        physicalModel.close()
        socialModel.close()
    }
}
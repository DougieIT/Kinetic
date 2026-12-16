package com.specknet.pdiotapp.bluetooth;

import static com.specknet.pdiotapp.utils.Utils.bytesToHex;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.app.NotificationCompat;

import com.polidea.rxandroidble.RxBleClient;
import com.polidea.rxandroidble.RxBleConnection;
import com.polidea.rxandroidble.RxBleDevice;
import com.specknet.pdiotapp.MainActivity;
import com.specknet.pdiotapp.R;
import com.specknet.pdiotapp.classification.MonitoringClassifier;
import com.specknet.pdiotapp.database.AppDatabase;
import com.specknet.pdiotapp.history.ActivityRepository;
import com.specknet.pdiotapp.history.PredictionRecorder;
import com.specknet.pdiotapp.utils.Constants;
import com.specknet.pdiotapp.utils.RESpeckPacketHandler;
import com.specknet.pdiotapp.utils.SpeckIntentFilters;
import com.specknet.pdiotapp.utils.ThingyPacketHandler;
import com.specknet.pdiotapp.utils.Utils;

import java.util.Arrays;
import java.util.Timer;
import java.util.TimerTask;
import java.util.UUID;
import rx.functions.Action1;

import rx.Observable;
import rx.Subscription;
import rx.android.schedulers.AndroidSchedulers;
import rx.schedulers.Schedulers;
import rx.subscriptions.CompositeSubscription;


public class BluetoothSpeckService extends Service {
    private static final String TAG = "BLT";

    private RxBleClient rxBleClient;
    private PredictionRecorder predictionRecorder;
    private MonitoringClassifier classifier;
    // Lifecycle, scans, connection state and subscription replacement run on main.
    private final Handler callbacks = new Handler(Looper.getMainLooper());
    private final CompositeSubscription observers = new CompositeSubscription();
    private final Timer retries = new Timer("BLE retries");
    private BroadcastReceiver scanReceiver;
    private final Runnable retryScan = this::scanForDevices;
    private final Object packetLock = new Object();
    private BluetoothAdapter mBluetoothAdapter;

    private Subscription scanSubscription;
    private boolean mIsServiceRunning = false;

    // all Respeck variables
    private RxBleConnection.RxBleConnectionState mLastRESpeckConnectionState;
    private String RESPECK_UUID;
    private String RESPECK_BLE_ADDRESS;

    private Subscription respeckLiveSubscription;
    private Runnable respeckSubscribe;
    private TimerTask respeckRetry;

    private boolean mIsRESpeckEnabled;

    private RESpeckPacketHandler respeckHandler;

    private RxBleDevice mRESpeckDevice;

    private boolean mIsRESpeckFound;

    private String mRESpeckName;

    private BroadcastReceiver respeckPausedReceiver;
    private BroadcastReceiver respeckIMUChangeReceiver;

    private volatile boolean mIsRESpeckPaused;
    private boolean respeckUseIMUCharacteristic = true;

    private Observable<RxBleConnection> respeckConnection;

    // everything for the Thingy
    private RxBleConnection.RxBleConnectionState mLastThingyConnectionState;

    private String THINGY_UUID;
    private String THINGY_BLE_ADDRESS;

    private Subscription thingyLiveSubscription;
    private Runnable thingySubscribe;
    private TimerTask thingyRetry;

    private boolean mIsThingyEnabled;

    private ThingyPacketHandler thingyHandler;

    private RxBleDevice mThingyDevice;

    private boolean mIsThingyFound;

    private String mThingyName;

    private boolean mIsThingyPaused;

    private Observable<RxBleConnection> thingyConnection;

    public BluetoothSpeckService() {
    }

    @Override
    public void onCreate() {
        Log.d(TAG, "onCreate: here");
        Log.d("UI FLOW:", "BLUE TOOTH");

        super.onCreate();
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O)
            startMyOwnForeground();

        AppDatabase db = AppDatabase.Companion.getDatabase(getApplicationContext());
        predictionRecorder = new PredictionRecorder(new ActivityRepository(db.activityHistoryManager()));
        classifier = MonitoringClassifier.create(getApplicationContext(), predictionRecorder);
    }

    public void onSensorReading(float x, float y, float z) {
        classifier.onReading(x, y, z);
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    private void startMyOwnForeground() {
        Log.d(TAG, "startMyOwnForeground: here");
        final int SERVICE_NOTIFICATION_ID = 8598001;
        String NOTIFICATION_CHANNEL_ID = "com.specknet.pdiotapp";
        String channelName = "Respeck Bluetooth Service";
        NotificationChannel chan = null;
        chan = new NotificationChannel(NOTIFICATION_CHANNEL_ID, channelName, NotificationManager.IMPORTANCE_NONE);
        chan.setLightColor(Color.BLUE);
        chan.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        assert manager != null;
        manager.createNotificationChannel(chan);

        NotificationCompat.Builder notificationBuilder = new NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID);
        Notification notification = notificationBuilder.setOngoing(true)
                .setSmallIcon(R.drawable.vec_wireless_active)
                .setContentTitle("Airrespeck Bluetooth Service")
                .setPriority(NotificationManager.IMPORTANCE_MIN)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build();
        startForeground(SERVICE_NOTIFICATION_ID, notification);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, final int startId) {
        Log.d(TAG, "onStartCommand: here");
        if (mIsServiceRunning) return START_STICKY;
        mIsServiceRunning = true;
        startInForeground();
        observers.add(Observable.fromCallable(() -> RxBleClient.create(getApplicationContext()))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(client -> {
                    if (!mIsServiceRunning) return;
                    rxBleClient = client;
                    initSpeckService();
                    startServiceAndBluetoothScanning();
                }, error -> {
                    Log.e(TAG, "BLE startup failed", error);
                    stopSelf();
                }));
        return START_STICKY;
    }

    private void startInForeground() {
        Log.d(TAG, "startInForeground: here");
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) {
            Intent notificationIntent = new Intent(this, MainActivity.class);
            PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, notificationIntent, 0);

            Notification notification = new Notification.Builder(this).setContentTitle(
                    getText(R.string.notification_speck_title)).setContentText(
                    getText(R.string.notification_speck_text)).setSmallIcon(
                    R.drawable.vec_wireless_active).setContentIntent(pendingIntent).build();

            // Just use a "random" service ID
            final int SERVICE_NOTIFICATION_ID = 8598001;
            startForeground(SERVICE_NOTIFICATION_ID, notification);
        }
    }

    @Override
    public void onDestroy() {
        stopSpeckService();
        Log.i(TAG, "SpeckService has been stopped");
//        int pid = android.os.Process.myPid();
//        android.os.Process.killProcess(pid);

        super.onDestroy();

    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        // We don't allow threads to bind to this service. Once the service is started, it sends updates
        // via broadcasts and there is no need for calls from outside
        return null;
    }

    /**
     * Initiate Bluetooth adapter.
     */
    private void initSpeckService() {
        Log.d(TAG, "initSpeckService: here");
        loadConfigInstanceVariables();

        // Initializes a Bluetooth adapter. For API level 18 and above, get a reference to
        // BluetoothAdapter through BluetoothManager.
        BluetoothManager mBluetoothManager = (BluetoothManager) getApplicationContext().getSystemService(
                Context.BLUETOOTH_SERVICE);
        mBluetoothAdapter = mBluetoothManager.getAdapter();

        // Get singleton instances of packet handler classes
        respeckHandler = new RESpeckPacketHandler(this);
        thingyHandler = new ThingyPacketHandler(this);

        mIsRESpeckPaused = false;
        mIsThingyPaused = false;

        // Register broadcast receiver to receive respeck off signal
        final IntentFilter intentFilterRESpeckPaused = new IntentFilter();
        intentFilterRESpeckPaused.addAction(Constants.ACTION_RESPECK_RECORDING_PAUSE);
        intentFilterRESpeckPaused.addAction(Constants.ACTION_RESPECK_RECORDING_CONTINUE);
        respeckPausedReceiver = new BroadcastReceiver() {

            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent.getAction().equals(Constants.ACTION_RESPECK_RECORDING_PAUSE)) {
                    Log.i(TAG, "Received message to pause RESpeck recording");
                    mIsRESpeckPaused = true;
                } else if (intent.getAction().equals(Constants.ACTION_RESPECK_RECORDING_CONTINUE)) {
                    Log.i(TAG, "Received message to continue RESpeck recording");
                    mIsRESpeckPaused = false;
                }
            }
        };
        registerReceiver(respeckPausedReceiver, intentFilterRESpeckPaused);

        // register IMU mode change broadcast filter
//        final IntentFilter intentFilterRESpeckIMUMode = SpeckIntentFilters.INSTANCE.getRESpeckIMUIntentFilter();
        respeckIMUChangeReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                // maybe the intended state could be included in the broadcast?
                respeckUseIMUCharacteristic = intent
                        .getBooleanExtra(Constants.RESPECK_USE_IMU_CHARACTERISTIC, false);
                Log.i(TAG, String.format("Received RESpeck IMU change intent! Changing characteristic to [%s]", respeckUseIMUCharacteristic));

                // re-establish connection
                if (respeckConnection == null) return;
                setupRespeckSubscription(
                        respeckConnection,
                        respeckUseIMUCharacteristic
                );
            }
        };
        registerReceiver(respeckIMUChangeReceiver, SpeckIntentFilters.INSTANCE.getRESpeckIMUIntentFilter());

        // Provide a method for forcefully scanning for bluetooth devices.
        // Useful when Bluetooth or GPS are dropped.
        // TODO: test with other connected devices
        scanReceiver = new BroadcastReceiver() {
            public void onReceive(Context context, Intent intent) {
                Log.i(TAG, "Received request to scan for Bluetooth devices...");
                startServiceAndBluetoothScanning();
            }
        };
        registerReceiver(scanReceiver, SpeckIntentFilters.INSTANCE.getBluetoothServiceScanForDevicesIntentFilter());

    }

    private void loadConfigInstanceVariables() {
        Log.d(TAG, "loadConfigInstanceVariables: here");
        // Get references to Utils
        mIsRESpeckEnabled = true;
        mIsThingyEnabled = true;

        // Get Bluetooth address
        RESPECK_UUID = Utils.getRESpeckUUID(this);
        THINGY_UUID = Utils.getThingyUUID(this);

        Log.i(TAG, "Respeck uuid found = " + RESPECK_UUID);
        Log.i(TAG, "Thingy uuid found = " + THINGY_UUID);
    }

    /**
     * Check Bluetooth availability and initiate devices scanning.
     */
    private void startServiceAndBluetoothScanning() {
        Log.d(TAG, "startServiceAndBluetoothScanning: here");
        if (!mIsServiceRunning) return;

        // Check if Bluetooth is supported on the device
        if (mBluetoothAdapter == null) {
            Toast.makeText(getApplicationContext(), "This device does not support Bluetooth", Toast.LENGTH_LONG).show();
            return;
        }

        if (scanSubscription == null || scanSubscription.isUnsubscribed()) scanForDevices();
    }

    private void scanForDevices() {
        callbacks.removeCallbacks(retryScan);
        if (!mIsServiceRunning || (mIsRESpeckFound && mIsThingyFound)) return;
        scanSubscription = rxBleClient.scanBleDevices()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(rxBleScanResult -> {
            if (mIsRESpeckEnabled && !mIsRESpeckFound) {
                if (RESPECK_UUID.contains(":")) {
                    // New BLE address
                    if (rxBleScanResult.getBleDevice().getMacAddress().equalsIgnoreCase(RESPECK_UUID)) {
                        RESPECK_BLE_ADDRESS = RESPECK_UUID;
                        mIsRESpeckFound = true;
                        Log.i(TAG, "Connecting after scanning");
                        BluetoothSpeckService.this.connectToRESpeck();
                    }
                } else {
                    // Old UUID
                    byte[] ba = rxBleScanResult.getScanRecord();
                    if (RESPECK_UUID.length() >= 5 && ba != null && ba.length == 62) {
                        byte[] uuid = Arrays.copyOfRange(ba, 7, 15);
                        byte[] uuid4 = Arrays.copyOfRange(ba, 15, 23);
                        Log.i(TAG, "uuid from respeck: " + bytesToHex(uuid));
                        Log.i(TAG, "uuid from respeck4: " + bytesToHex(uuid4));
                        Log.i(TAG, "uuid from config: " + RESPECK_UUID.substring(5));
                        if (bytesToHex(uuid).equalsIgnoreCase(RESPECK_UUID.substring(5)) || bytesToHex(
                                uuid4).equalsIgnoreCase(RESPECK_UUID.substring(5))) {
                            mIsRESpeckFound = true;
                            RESPECK_BLE_ADDRESS = rxBleScanResult.getBleDevice().getMacAddress();
                            Log.i(TAG, "Connecting after scanning to: " + RESPECK_BLE_ADDRESS);
                            BluetoothSpeckService.this.connectToRESpeck();
                        }
                    }
                }
            }

            if (mIsThingyEnabled && !mIsThingyFound) {

                if (rxBleScanResult.getBleDevice().getMacAddress().equalsIgnoreCase(THINGY_UUID)) {
                    THINGY_BLE_ADDRESS = THINGY_UUID;
                    mIsThingyFound = true;
                    Log.i(TAG, "Connecting after scanning");
                    BluetoothSpeckService.this.connectToThingy();
                }

            }

            if (mIsRESpeckFound && mIsThingyFound) scanSubscription.unsubscribe();
        }, throwable -> {
            Log.e(TAG, "Error while scanning: " + throwable.toString());
            Log.e(TAG, "Scanning again in 10 seconds");

            // Try again after timeout
            callbacks.postDelayed(retryScan, 10000);
        });
    }

    private void connectToRESpeck() {
        Log.d(TAG, "connectToRESpeck: here");
        mRESpeckDevice = rxBleClient.getBleDevice(RESPECK_BLE_ADDRESS);
        mRESpeckName = mRESpeckDevice.getName();

        Log.d(TAG, "connectToRESpeck: mRespeckDevice = " + mRESpeckDevice.toString());
        Log.d(TAG, "connectToRESpeck: mRespeckName = " + mRESpeckName);

        observers.add(mRESpeckDevice.observeConnectionStateChanges()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(state -> {
                    RxBleConnection.RxBleConnectionState previous = mLastRESpeckConnectionState;
                    mLastRESpeckConnectionState = state;
                    if (state == RxBleConnection.RxBleConnectionState.DISCONNECTED) {
                        retryRESpeck(previous);
                    } else if (state == RxBleConnection.RxBleConnectionState.CONNECTED && respeckRetry != null) {
                        respeckRetry.cancel();
                        respeckRetry = null;
                    }
                }, error -> Log.e(TAG, "RESpeck state observer failed", error)));
        subscribeRESpeck();
    }

    private void subscribeRESpeck() {
        respeckConnection = establishRESpeckConnection();
        respeckHandler.setFwVersion(getRESpeckFwVersion());
        setupRespeckSubscription(respeckConnection, respeckUseIMUCharacteristic);
    }

    private void retryRESpeck(RxBleConnection.RxBleConnectionState previous) {
        if (!mIsServiceRunning) return;
        // A deliberate characteristic switch already has a replacement queued.
        if (respeckSubscribe != null || respeckRetry != null) return;
        classifier.reset();
        sendBroadcast(new Intent(Constants.ACTION_RESPECK_DISCONNECTED));
        long delay = previous == RxBleConnection.RxBleConnectionState.CONNECTING
                ? Constants.RECONNECTION_TIMEOUT_MILLIS : 10000;
        respeckRetry = scheduleRetry(this::subscribeRESpeck, delay);
    }

    private void connectToThingy() {
        Log.d(TAG, "connectToThingy: here");
        mThingyDevice = rxBleClient.getBleDevice(THINGY_BLE_ADDRESS);
        mThingyName = mThingyDevice.getName();

        Log.d(TAG, "connectToThingy: mThingyDevice = " + mThingyDevice.toString());
        Log.d(TAG, "connectToThingy: mThingyName = " + mThingyName);

        observers.add(mThingyDevice.observeConnectionStateChanges()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(state -> {
                    RxBleConnection.RxBleConnectionState previous = mLastThingyConnectionState;
                    mLastThingyConnectionState = state;
                    if (state == RxBleConnection.RxBleConnectionState.DISCONNECTED) {
                        retryThingy(previous);
                    } else if (state == RxBleConnection.RxBleConnectionState.CONNECTED && thingyRetry != null) {
                        thingyRetry.cancel();
                        thingyRetry = null;
                    }
                }, error -> Log.e(TAG, "Thingy state observer failed", error)));
        subscribeThingy();
    }

    private void subscribeThingy() {
        thingyConnection = establishThingyConnection();
        setupThingySubscription(thingyConnection);
    }

    private void retryThingy(RxBleConnection.RxBleConnectionState previous) {
        if (!mIsServiceRunning) return;
        if (thingySubscribe != null || thingyRetry != null) return;
        sendBroadcast(new Intent(Constants.ACTION_THINGY_DISCONNECTED));
        long delay = previous == RxBleConnection.RxBleConnectionState.CONNECTING
                ? Constants.RECONNECTION_TIMEOUT_MILLIS : 10000;
        thingyRetry = scheduleRetry(this::subscribeThingy, delay);
    }

    /**
     * Subscribes to a RESpeck bluetooth characteristic
     *
     * @param conn   an existing BLE connection
     * @param useIMU toggle to determine characteristic and processing
     * @apiNote is not set up to handle multiple RESpeck versions, characteristic ID is hardcoded!
     * TODO: update to accept a characteristic and consumer instead of a boolean toggle
     */
    private void setupRespeckSubscription(Observable<RxBleConnection> conn, boolean useIMU) {
        String characteristic = useIMU ?
                Constants.RESPECK_IMU_CHARACTERISTIC_UUID :
                Constants.RESPECK_LIVE_V4_CHARACTERISTIC;

        Log.i(TAG, String.format("Setting up subscription, characteristic: %s", characteristic));
        Action1<byte[]> cvHandler = useIMU ?
                (byte[] cv) -> respeckHandler.processRESpeckV6Packet(cv, true) : // if using the IMU, must be V6
                respeckHandler::processRESpeckLivePacket;

        // https://polidea.github.io/RxAndroidBle/#change-notifications
        if (respeckRetry != null) {
            respeckRetry.cancel();
            respeckRetry = null;
        }
        if (respeckSubscribe != null) callbacks.removeCallbacks(respeckSubscribe);
        long delay = respeckLiveSubscription == null ? 1000 : Constants.RESPECK_CHARACTERISTIC_CHANGE_TIMEOUT_MS;
        if (respeckLiveSubscription != null) respeckLiveSubscription.unsubscribe();
        classifier.reset();
        respeckSubscribe = () -> {
            respeckSubscribe = null;
            respeckLiveSubscription = conn
                .flatMap(rxBleConnection -> rxBleConnection.setupNotification(UUID.fromString(characteristic)))
                .doOnNext(notificationObservable -> {
                    // Notification has been set up
                    Log.i(TAG, "Subscribed to RESpeck");
                    Intent respeckFoundIntent = new Intent(Constants.ACTION_RESPECK_CONNECTED);
                    respeckFoundIntent.putExtra(Constants.Config.RESPECK_UUID, RESPECK_UUID);
                    sendBroadcast(respeckFoundIntent);

                })
                .flatMap(notificationObservable -> notificationObservable)
                .subscribe(
                        bytes -> {
                            synchronized (packetLock) {
                                if (!mIsServiceRunning) return;
                                if (mIsRESpeckPaused) {
                                    Log.i(TAG, "RESpeck packet ignored as paused mode on");
                                } else {
                                    cvHandler.call(bytes);
                                }
                            }
                        }, throwable -> {
                            Log.e(TAG, "RESpeck subscription failed", throwable);
                            // Setup may fail without a device state transition.
                            callbacks.post(() -> {
                                if (conn == respeckConnection) retryRESpeck(mLastRESpeckConnectionState);
                            });
                        });
        };
        // Allow the old BLE characteristic to detach before subscribing again.
        callbacks.postDelayed(respeckSubscribe, delay);
    }

    private void setupThingySubscription(Observable<RxBleConnection> conn) {
        String characteristic =
                Constants.THINGY_MOTION_CHARACTERISTIC;

        Log.i(TAG, String.format("Setting up subscription, characteristic: %s", characteristic));

        Action1<byte[]> cvHandler = (byte[] cv) -> thingyHandler.processThingyPacket(cv);

        // https://polidea.github.io/RxAndroidBle/#change-notifications
        if (thingyRetry != null) {
            thingyRetry.cancel();
            thingyRetry = null;
        }
        if (thingySubscribe != null) callbacks.removeCallbacks(thingySubscribe);
        long delay = thingyLiveSubscription == null ? 1000 : Constants.RESPECK_CHARACTERISTIC_CHANGE_TIMEOUT_MS;
        if (thingyLiveSubscription != null) thingyLiveSubscription.unsubscribe();
        thingySubscribe = () -> {
            thingySubscribe = null;
            thingyLiveSubscription = conn
                .flatMap(rxBleConnection -> rxBleConnection.setupNotification(UUID.fromString(characteristic)))
                .doOnNext(notificationObservable -> {
                    // Notification has been set up
                    Log.i(TAG, "Subscribed to Thingy");
                    Intent thingyFoundIntent = new Intent(Constants.ACTION_THINGY_CONNECTED);
                    thingyFoundIntent.putExtra(Constants.Config.THINGY_UUID, THINGY_UUID);
                    sendBroadcast(thingyFoundIntent);

                })
                .flatMap(notificationObservable -> notificationObservable)
                .subscribe(
                        bytes -> {
                            synchronized (packetLock) {
                                if (!mIsServiceRunning) return;
                                if (mIsThingyPaused) {
                                    Log.i(TAG, "Thingy packet ignored as paused mode on");
                                } else {
                                    cvHandler.call(bytes);
                                }
                            }
                        }, throwable -> {
                            Log.e(TAG, "Thingy subscription failed", throwable);
                            // Setup may fail without a device state transition.
                            callbacks.post(() -> {
                                if (conn == thingyConnection) retryThingy(mLastThingyConnectionState);
                            });
                        });
        };
        // Allow the old BLE characteristic to detach before subscribing again.
        callbacks.postDelayed(thingySubscribe, delay);
    }

    private Observable<RxBleConnection> establishRESpeckConnection() {
        Log.d(TAG, "establishRESpeckConnection: here");
        Log.i(TAG, "Connecting to RESpeck...");

        return mRESpeckDevice.establishConnection(false);
    }

    private Observable<RxBleConnection> establishThingyConnection() {
        Log.d(TAG, "establishThingyConnection: here");
        Log.i(TAG, "Connecting to Thingy...");

        return mThingyDevice.establishConnection(false);
    }

    // TODO this could be an enum?
    public String getRESpeckFwVersion() {
        Log.d(TAG, "getRESpeckFwVersion: here");
        try {
            if (mRESpeckName.charAt(3) == '6') {
                Log.d(TAG, "getRESpeckFwVersion: returning" + mRESpeckName.substring(3));
                return mRESpeckName.substring(3);
            } else {
                Log.d(TAG, "getRESpeckFwVersion: returning" + mRESpeckName.substring(4));
                return mRESpeckName.substring(4);
            }
        } catch (Exception e) {
            // not connected yet
            Log.d(TAG, "getRESpeckFwVersion: returning -1");
            return "-1";
        }
    }

    private TimerTask scheduleRetry(Runnable connect, long delay) {
        TimerTask task = new TimerTask() {
            @Override
            public void run() {
                callbacks.post(() -> {
                    if (mIsServiceRunning && (this == respeckRetry || this == thingyRetry)) {
                        connect.run();
                    }
                });
            }
        };
        retries.schedule(task, delay);
        return task;
    }

    private void stopSpeckService() {
        synchronized (packetLock) {
            mIsServiceRunning = false;
        }
        retries.cancel();
        classifier.close();
        predictionRecorder.close();
        callbacks.removeCallbacksAndMessages(null);
        observers.unsubscribe();
        if (scanSubscription != null) scanSubscription.unsubscribe();
        if (respeckLiveSubscription != null) respeckLiveSubscription.unsubscribe();
        if (thingyLiveSubscription != null) thingyLiveSubscription.unsubscribe();
        if (respeckHandler != null) respeckHandler.closeHandler();
        if (respeckPausedReceiver != null) unregisterReceiver(respeckPausedReceiver);
        if (respeckIMUChangeReceiver != null) unregisterReceiver(respeckIMUChangeReceiver);
        if (scanReceiver != null) unregisterReceiver(scanReceiver);
    }

    @Override
    public boolean onUnbind(Intent intent) {
        return super.onUnbind(intent);
    }

}

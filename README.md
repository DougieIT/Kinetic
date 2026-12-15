# Kinetic
### Real-Time Human Activity Recognition

Kinetic is an Android application that uses wearable motion sensors and on-device machine learning to recognise human activities in real time. It integrates Bluetooth Low Energy communication, continuous sensor processing and TensorFlow Lite inference.

The application supports multiple user accounts through Google Firebase Authentication and stores activity classification results locally using Room and SQLite.

Kinetic is designed to help users track their activity levels throughout the day, providing real-time feedback and historical visualisations to better understand their daily activity patterns.

## Features

- Connect a RESpeck or Thingy sensor over Bluetooth Low Energy and view live accelerometer readings.
- Use RESpeck data to recognise 11 physical activity classes, including running, walking and climbing stairs.
- Explore the distribution of activities across a day and view when a particular activity occurred.

<p align="center">
  <img src="docs/screenshots/home.jpeg" width="225" alt="Home screen with options for activity monitoring, sleep, history and Bluetooth">
  <img src="docs/screenshots/activity-history.jpg" width="225" alt="Example activity breakdown and half-hourly chart for sitting or standing">
</p>

**Demo status.** The history screen uses sample data and a fixed account. Sign-in works independently of this screen, so the charts do not reliably represent the signed-in user's recordings. Separate sleep and social classifiers are still in development.

## Technology stack

| Area | Technologies |
| --- | --- |
| Android application | Kotlin, Java, Android SDK |
| Sensor communication | Bluetooth Low Energy, Android broadcasts |
| On-device inference | TensorFlow Lite |
| Authentication | Google Firebase Authentication |
| Local persistence | Room, SQLite |
| Build | Gradle Wrapper, Android Gradle Plugin |

## System architecture

![Wearable sensors send readings to the Android phone, which stores results locally and uses Firebase for authentication](docs/diagrams/system-architecture.png)

The phone runs the classifier, so each prediction can be made without sending sensor readings to a remote inference server. This reduces network dependence, but continuous processing draws power from the phone's battery. Firebase handles registration and sign-in.

## Software architecture

The app groups code by feature and follows an MVC-inspired design. XML layouts define the views. Android Activities respond to user actions and coordinate processing. Room exposes database operations through a data access object (DAO).

![Components involved in receiving sensor readings, classifying movement and querying activity history](docs/diagrams/software-architecture.png)

[BluetoothSpeckService](app/src/main/java/com/specknet/pdiotapp/bluetooth/BluetoothSpeckService.java) passes incoming packets to a sensor-specific handler. [LiveDataActivity](app/src/main/java/com/specknet/pdiotapp/live/LiveDataActivity.kt) receives decoded readings, updates the charts and runs inference. Both the live and history screens use [ActivityHistoryManager](app/src/main/java/com/specknet/pdiotapp/history/ActivityHistoryManager.kt) to access stored predictions.

## Activity recognition

### From sensor readings to predictions

![A two-second window of RESpeck readings becomes a tensor, an activity label and a database record](docs/diagrams/classification-flow.png)

RESpeck supplies 25 readings per second. Each reading contains acceleration along three axes. The app keeps the latest 50 readings, giving the model two seconds of movement to distinguish patterns such as walking and running.

Once the window is full, the app runs inference at most once every two seconds per interpreter. It normalises each axis, shapes the readings into a `[1, 50, 3]` tensor and maps the highest of 11 output scores to an activity label.

### Machine learning

The project explored a hybrid CNN-LSTM model. Convolutional layers extract movement patterns, and the LSTM layers learn how those patterns develop over time.

![CNN-LSTM model from feature extraction to activity classification](docs/diagrams/cnn-lstm-architecture.png)

The Inception module applies several convolution filters in parallel. Different filter widths let the model examine both short movements and longer patterns within the same window.

<p align="center">
  <img src="docs/diagrams/inception-module.png" width="440" alt="Parallel convolution branches followed by batch normalisation and concatenation">
</p>

The Android app loads a bundled TensorFlow Lite model. The current build uses the same model for all three live outputs, which can produce duplicate activity records.

## Performance and evaluation

The project used a 90/10 training and test split with five-fold cross-validation during training. The model scores below come from the physical activity study. They do not measure end-to-end accuracy on a live phone.

| Measurement | Reported result |
| --- | --- |
| Overall accuracy across 11 activity classes | 95% |
| Mean F1 score | 0.95 |
| Time to collect the first 50 readings | 2 seconds |
| Battery consumption during a one-hour app test | Approximately 360 mAh |

An activity change halfway through a window can mix two movements in one prediction. It may take up to about four seconds to collect and classify a window containing only the new activity.

## Limitations and future improvements

- Associate recordings with the authenticated Firebase user ID and separate demo data from real history.
- Save one prediction per physical activity window and integrate independently validated models for other outputs.
- Move inference off the UI thread and test the processing pipeline with recorded sensor data.
- Profile battery use after removing duplicate inference calls.

## Build the app

Install JDK 17 and Android SDK Platform 31. Open the repository root in Android Studio and sync Gradle, or run the included Gradle Wrapper from the repository root.

```sh
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. For Firebase sign-in, use an authorised Firebase project with email/password authentication enabled and a matching `app/google-services.json`. Live classification requires a RESpeck sensor.

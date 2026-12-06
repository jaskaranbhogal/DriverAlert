# DriverAlert

DriverAlert is a Java-based research prototype for real-time driver drowsiness detection. Jaskaran Bhogal and Dev Mondal are developing it for CSC311 – Advanced Programming.

- Live webcam preview with frontal face detection, 68-point facial landmarks, and highlighted eye landmarks.
- Session dashboard with left, right, and average Eye Aspect Ratio (EAR), blinks, continuous eye closure, warning events, processing FPS, and session duration.
- A rolling 45-second EAR graph with the active closure threshold and gaps when tracking is unavailable.
- Text and color cues for tracking, caution, and prolonged eye closure, plus an optional looping warning tone.
- Personalized EAR calibration, adjustable thresholds and durations, recorded video playback, and completed session summaries.
- Rolling eye closure, inner-mouth tracking, potential yawns, blink duration and frequency, plus independent eye and mouth coverage.
- Estimated 3D head pose, neutral calibration, potential nods, sustained orientation events, projected axes, and pose session statistics.
- Explainable experimental fatigue score, independent evidence coverage, configurable notifications, and completed assessment summaries.

Tracking requires one frontal face. Eye classification requires two valid eye measurements, and mouth tracking uses the inner-mouth contour. **Settings** controls the landmark overlay, EAR graph visibility, audible warnings, and volume on compatible audio devices.

![DriverAlert dashboard with the camera off](docs/screenshots/dashboard-idle.png)

## Requirements

- JDK 25. Set `JAVA_HOME` to the JDK 25 installation and check that `java -version` reports version 25.
- Git, a graphical desktop, and a webcam accessible to the launching terminal or IDE.
- Bash, curl, and either `sha256sum` or `shasum` for model setup.
- Internet access for the first Maven and model downloads. After setup, processing runs locally and can run offline.

The Maven Wrapper installs Maven 3.9.11 on first use. The project uses JavaFX 25, JavaCV 1.5.12 with OpenCV 4.11.0, and JUnit Jupiter 5.13.4. Bytedeco supplies both Apple Silicon and Intel macOS native libraries. Use an arm64 JDK on Apple Silicon and an x86_64 JDK on Intel Macs. JavaCV's platform artifact downloads native libraries for several operating systems, so the first build may take a few minutes. The shell commands below target macOS and Linux. On Windows, use `mvnw.cmd` and follow the [model setup instructions](models/README.md).

## Clone and run

```bash
git clone https://github.com/jaskaranbhogal/DriverAlert.git
cd DriverAlert
./scripts/download-models.sh
./mvnw clean verify
./mvnw javafx:run
```

Run the setup and Maven commands from the project root so the app can find `models/`. Maven `clean verify` compiles and runs automated tests without a desktop, camera, or model files. Use `./mvnw clean compile` or `./mvnw clean test` to run the individual build steps.

## Monitoring and fatigue controls

Choose **Open video** and **Play video** to analyze a local recording, or choose **Webcam** and **Start**. While a webcam session is running, use **Calibrate** for a five-second personalized baseline. Open **Settings** to choose threshold mode, sensitivity, and caution or warning duration. **Last summary** opens the completed session's metrics. [Stage 4 guide](docs/stage-4.md)

The fatigue panel shows current MAR and mouth status, potential yawns, average blink duration, rolling eye closure, and event rates. Rolling metrics use a 60-second window by default and become available after 10 valid seconds with at least 70% coverage. Choose the EAR, MAR, or closure trace from the analytics chart. In **Settings**, enable **Mouth points** or expand **Experimental fatigue settings** to change thresholds and coverage requirements. [Stage 5 guide](docs/stage-5.md)

Expand **Head pose** for relative angles, tracking quality, orientation and neutral calibration. Choose **Head pose** in the chart selector for pitch, yaw and roll. **Settings → Head pose settings…** enables the axes and changes the experimental thresholds. [Stage 6 guide](docs/stage-6.md)

Expand **Fatigue assessment** to see the score or partial range, supporting evidence, and available weight. Select **Fatigue score** for the history trace, or open **Settings → Assessment settings…** to change scoring and combined notifications. [Stage 7 guide](docs/stage-7.md)

## Verify with a webcam

1. On macOS, open **System Settings → Privacy & Security → Camera**. If prompted when first starting monitoring, grant access to the terminal or IDE that launched the app. After granting access, click **Start** again. Relaunch the terminal or IDE if macOS asks.
2. Launch the app and click **Start**. Confirm that Camera shows **Connected**, the preview moves, and **FPS** becomes a positive number.
3. Face the camera in good light. Confirm that one face box appears, **Landmarks** reaches **68**, and the eye points are highlighted in amber. Open **Settings** and clear **Show landmarks** and confirm the points disappear while the face box and landmark count remain.
4. Move out of view, then have two people enter the frame. Confirm that tracking becomes unavailable and the landmark count drops to zero in both cases. Return to one visible face to confirm tracking recovers.
5. Click **Stop**. Confirm that the preview clears, Camera shows **Disconnected**, and the webcam indicator turns off. Start again and confirm the preview resumes. Close the window while streaming and verify the camera indicator turns off again.

Run the webcam and audio acceptance checklist on a Mac while seated and stationary. The default thresholds are experimental and use one second for caution and two seconds for warning. [Hardware acceptance checklist](docs/dashboard.md#hardware-acceptance-on-macos)

## Troubleshooting

| Symptom | Action |
| --- | --- |
| Missing model or SHA-256 verification failed | Run `./scripts/download-models.sh` from the project root. It verifies both downloads and replaces invalid files. |
| Webcam cannot open | Grant Camera permission to the terminal or IDE, close other apps using the camera, or reconnect an external camera. Then click **Start** again. |
| Camera stream stalls | Click **Stop**, wait for **Disconnected**, and restart. If the OS camera backend stays blocked, close and relaunch the app. |
| OpenCV native libraries fail to load on macOS | Compare `uname -m` with the architecture reported by `./mvnw -v`. Install a matching JDK 25 and point `JAVA_HOME` to it. |
| Preview works but tracking is unavailable | Face the camera in even lighting, bring your face fully into view, and check that only one person is in the frame. |

## Documentation

- [Stage 7 combined scoring, evidence and alerts](docs/stage-7.md)
- [Stage 6 head pose, calibration, and orientation](docs/stage-6.md)
- [Stage 5 fatigue indicators, settings, and verification](docs/stage-5.md)
- [Stage 4 calibration, recorded video, and summaries](docs/stage-4.md)

- [Dashboard, screenshots, and Stage 3 verification](docs/dashboard.md)
- [Implementation plan](docs/Implementation%20plan.md)
- [EAR and detection algorithms](docs/algorithms.md)
- [Monitoring contract for dashboard integration](docs/monitoring-contract.md)
- [Automated checks and webcam acceptance](docs/testing.md)
- [Model setup](models/README.md)
- [Third-party notices](THIRD_PARTY_NOTICES.md)

## Contributors

- Jaskaran Bhogal
- Dev Mondal

## Limitations and privacy

DriverAlert is an educational research prototype. Use it while stationary. Webcam frames are processed locally in memory and are neither saved nor transmitted.

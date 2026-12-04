# DriverAlert

DriverAlert is a Java-based research prototype for real-time driver drowsiness detection. Jaskaran Bhogal and Dev Mondal are developing it for CSC311 – Advanced Programming.

Stage 1 provides a live webcam preview with frontal face detection, 68-point facial landmark fitting, and separate highlighting for both eyes. The JavaFX window shows camera status, face status, landmark count, measured processing FPS, and errors. Start and Stop control the webcam, and the landmark overlay can be hidden while detection continues. Tracking requires exactly one frontal face and a valid landmark fit. Drowsiness detection, blink counting, calibration, and alerts are planned for later stages.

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
git switch chore/project-setup
./scripts/download-models.sh
./mvnw clean verify
./mvnw javafx:run
```

Run these commands from the project root so the app can find `models/`. Maven `clean verify` compiles and runs automated tests without a desktop, camera, or model files. Use `./mvnw clean compile` or `./mvnw clean test` to run the individual build steps.

## Verify Stage 1 with a webcam

1. On macOS, open **System Settings → Privacy & Security → Camera**. If prompted when first starting monitoring, grant access to the terminal or IDE that launched the app. After granting access, click **Start Monitoring** again. Relaunch the terminal or IDE if macOS asks.
2. Launch the app and click **Start Monitoring**. Confirm that Camera shows **Connected**, the preview moves, and **Processing FPS** becomes a positive number.
3. Face the camera in good light. Confirm that one face box appears, **Landmarks** reaches **68**, and the eye points are highlighted in amber. Clear **Show landmark overlay** and confirm the points disappear while the face box and landmark count remain.
4. Move out of view, then have two people enter the frame. Confirm that tracking becomes unavailable and the landmark count drops to zero in both cases. Return to one visible face to confirm tracking recovers.
5. Click **Stop Monitoring**. Confirm that the preview clears, Camera shows **Disconnected**, and the webcam indicator turns off. Start again and confirm the preview resumes. Close the window while streaming and verify the camera indicator turns off again.

## Troubleshooting

| Symptom | Action |
| --- | --- |
| Missing model or SHA-256 verification failed | Run `./scripts/download-models.sh` from the project root. It verifies both downloads and replaces invalid files. |
| Webcam cannot open | Grant Camera permission to the terminal or IDE, close other apps using the camera, or reconnect an external camera. Then click **Start Monitoring** again. |
| Camera stream stalls | Click **Stop Monitoring**, wait for **Disconnected**, and restart. If the OS camera backend stays blocked, close and relaunch the app. |
| OpenCV native libraries fail to load on macOS | Compare `uname -m` with the architecture reported by `./mvnw -v`. Install a matching JDK 25 and point `JAVA_HOME` to it. |
| Preview works but tracking is unavailable | Face the camera in even lighting, bring your face fully into view, and check that only one person is in the frame. |

## Documentation

- [Implementation plan](docs/Implementation%20plan.md)
- [Model setup](models/README.md)
- [Third-party notices](THIRD_PARTY_NOTICES.md)

## Contributors

- Jaskaran Bhogal
- Dev Mondal

## Limitations and privacy

DriverAlert is an educational research prototype. Use it while stationary. Webcam frames are processed locally in memory and are neither saved nor transmitted.

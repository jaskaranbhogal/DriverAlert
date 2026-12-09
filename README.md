# DriverAlert

DriverAlert is a local Java desktop research prototype that tracks observable eye, mouth and head indicators in webcam feeds and recorded video. Jaskaran Bhogal and Dev Mondal developed it for CSC311 Advanced Programming. The current application identifies itself as `1.0.0-SNAPSHOT`.

- **Dashboard** shows the webcam or recorded video with facial overlays, monitoring status, Eyes, Mouth and Head orientation, and live session counts.
- **Analytics** contains EAR, MAR, PERCLOS, blink metrics, fatigue assessment, head pose, gaze, and live graphs.
- **History** retains sessions locally and supports event timelines, comparison, and CSV, JSON and HTML exports.
- **Settings** contains camera and audio controls, calibration, vision providers, and advanced detection settings. Enable **Diagnostic mode** while stopped to inspect model details in Analytics.

Auto vision uses YuNet and Face Mesh V2 when installed, with Haar/LBF as a fallback. Eye closure requires two reliable eye measurements. Mouth and head readings can remain available independently. [Interface guide](docs/dashboard.md) · [Facial tracking and yawn recognition](docs/stages/stage-13.md)

## Design prototype

[Open the interactive DriverAlert Figma prototype](https://www.figma.com/proto/Low1yeta89qQijn5Wz2W8A/Jaskaran-Bhogal-s-team-library?node-id=3312-43&p=f&t=BCJGXm1Id1wFEAiU-1&scaling=min-zoom&content-scaling=fixed&page-id=0%3A1&starting-point-node-id=3312%3A43&show-proto-sidebar=1)

## UML class diagram

Selected application classes and interfaces (not an exhaustive class inventory).

```mermaid
classDiagram
    direction TB
    DriverAlertApp ..> DashboardController : loads UI
    DashboardController --> MonitoringService : controls
    DashboardController --> AlertService : plays alerts
    DashboardController ..> AlertCoordinator : selects alert
    DashboardController --> CalibrationDialog
    CalibrationDialog --> MonitoringService
    MonitoringService ..> FrameSource : reads
    FrameSource <|.. WebcamSource
    FrameSource <|.. VideoFileSource
    MonitoringService ..> VisionProvider : selects
    VisionProvider <|.. ModernVisionProvider
    VisionProvider <|.. LegacyVisionProvider
    MonitoringService --> ObservationPipeline
    MonitoringService --> CalibrationWizard
    MonitoringService --> CalibrationStore
    ObservationPipeline --> SessionAnalysis
    ObservationPipeline --> PoseAnalysis
    ObservationPipeline --> FatigueAssessmentEngine
    ObservationPipeline --> SessionTimeline
    SessionAnalysis --> FatigueAnalysis
    SessionHistoryView --> SessionHistoryService
    SessionHistoryService --> SessionRepository
    SessionRepository <|.. JsonSessionRepository
    SessionHistoryService ..> SessionRecord
```

See [architecture and threading](docs/architecture.md) for the runtime data flow and lifecycle.

## Requirements

- JDK 25. Set `JAVA_HOME` to the JDK 25 installation and check that `java -version` reports version 25.
- Git, a graphical desktop, and a webcam accessible to the launching terminal or IDE.
- Bash, curl, and either `sha256sum` or `shasum` for model setup.
- Internet access for the first Maven and model downloads. After setup, processing runs locally and can run offline.

The Maven Wrapper installs Maven 3.9.11 on first use. The project uses JavaFX 25 with FXML and CSS, JavaCV 1.5.12 with OpenCV 4.11.0, ONNX Runtime Java 1.23.2 for local inference, Java Sound for alerts, Jackson for local JSON, and JUnit Jupiter 5.13.4. Bytedeco supplies both Apple Silicon and Intel macOS native libraries. Use an arm64 JDK on Apple Silicon and an x86_64 JDK on Intel Macs. JavaCV's platform artifact downloads native libraries for several operating systems, so the first build may take a few minutes. The shell commands below target macOS and Linux. On Windows, use `mvnw.cmd` and follow the [model setup instructions](models/README.md).

## Clone and run

```bash
git clone https://github.com/jaskaranbhogal/DriverAlert.git
cd DriverAlert
./scripts/download-models.sh
./mvnw clean verify
./mvnw javafx:run
```

Run the setup and Maven commands from the project root so the app can find `models/`. Maven `clean verify` compiles and runs automated tests without a desktop, camera, or model files. Use `./mvnw clean compile` or `./mvnw clean test` to run the individual build steps.

## Monitoring

On **Dashboard**, choose **Webcam** and **Start**, or choose **Open video…** and **Play video**. The preview remains visible during warnings. The session panel shows potential yawns, confirmed inattention warnings and elapsed time. When a feature is obscured, its state shows as unavailable.

With the webcam running, choose **Calibrate…** to guide eye, mouth, head pose, and forward gaze calibration. Accepted values save locally and load for the matching vision provider and model. Use **Settings → Calibration** to recalibrate or reset individual measurements. While monitoring, **Analytics** displays the selected live signal and its last 15 seconds. The rolling fatigue metrics use a 60-second window by default and become available after 10 valid seconds at 70% coverage. [Interface guide](docs/dashboard.md) · [Fatigue assessment](docs/stages/stage-7.md)

## History, reports and research

Open **History** after stopping webcam monitoring or finishing a clip. Open **Last summary** to review the latest result or choose **Save latest session** to retain it locally. Automatic saving starts off. Turning it on keeps future completed sessions on this device across restarts. Search and sort saved sessions, select a session to open its summary, filter events or inspect charts, and select multiple rows to compare. Comparison identifies settings differences that affect score interpretation. Choose the report format and destination in **Export**. [History and export details](docs/stages/stage-8.md)

```bash
./scripts/evaluate.sh evaluate evaluation-data/manifests/synthetic-development.json target/research
./scripts/evaluate.sh benchmark-fixture synthetic target/bench 20
```

These commands produce machine-readable and readable reports using a labeled development fixture. Use authorized stationary recordings and timestamped annotations for actual behavior experiments. [Evaluation protocol](docs/evaluation.md) · [Measured benchmarks](docs/benchmark-results.md)

## Package for Apple Silicon

Run `./scripts/package-macos.sh` with an arm64 JDK 25 to create `target/package/DriverAlert.app`. Install the verified models separately into the per-user DriverAlert directory. The build and bundled runtime were verified on Apple Silicon. [Installation and packaging limits](docs/packaging.md)

## Verify with a webcam

1. On macOS, open **System Settings → Privacy & Security → Camera**. If prompted when first starting monitoring, grant access to the terminal or IDE that launched the app. After granting access, click **Start** again. Relaunch the terminal or IDE if macOS asks.
2. Launch the app and click **Start** on **Dashboard**. Confirm that the preview moves and the live indicators update.
3. Face the camera in good light. Confirm the face outline and eye landmarks appear. Clear **Settings → Show landmarks** and check that the points disappear while the face outline remains.
4. Move out of view and return to one visible face. Confirm the affected indicators turn gray when unavailable and resume when tracking recovers.
5. Click **Stop**. Confirm that the preview shows **Camera on standby** and the webcam indicator turns off. Start again and confirm the preview resumes. Close the window while streaming and verify the camera indicator turns off again.

Run the webcam and audio acceptance checklist on a Mac while seated and stationary. The default thresholds are experimental and use one second for caution and two seconds for warning. [Hardware acceptance checklist](docs/dashboard.md#hardware-acceptance-on-macos)

## Troubleshooting

| Symptom | Action |
| --- | --- |
| Missing model or SHA-256 verification failed | Run `./scripts/download-models.sh` from the project root. It verifies pinned downloads and replaces invalid files. |
| Webcam cannot open | Grant Camera permission to the terminal or IDE, close other apps using the camera, or reconnect an external camera. Then click **Start** again. |
| Camera stream stalls | Click **Stop**, wait for **Ready to monitor**, and restart. If the OS camera backend stays blocked, close and relaunch the app. |
| OpenCV native libraries fail to load on macOS | Compare `uname -m` with the architecture reported by `./mvnw -v`. Install a matching JDK 25 and point `JAVA_HOME` to it. |
| Preview works but tracking is unavailable | Face the camera in even lighting, bring your face fully into view, and check that only one person is in the frame. |

## Documentation

- [Documentation index and development stages 1–18](docs/README.md)
- [Technical implementation plan](docs/Implementation%20plan.md)
- [Final technical validation and benchmarks](docs/stages/stage-17.md)
- [CSC311 presentation and submission materials](docs/presentation/README.md)
- [Model setup](models/README.md) · [Third-party notices](THIRD_PARTY_NOTICES.md)

## Contributors

- Jaskaran Bhogal
- Dev Mondal

## Limitations and privacy

DriverAlert is an educational research prototype. Use it while seated and stationary. Webcam frames are processed locally in memory. Calibration profiles retain only scalar baselines and thresholds, timestamps, and model information. Optional session history retains measurements, settings and events. The persisted schema excludes images, raw landmarks, audio and source paths. The combined score describes tracked indicators and provides no evidence of physiological fatigue or driving fitness. Lighting, pose, frame rate and occlusion affect tracking and event coverage.

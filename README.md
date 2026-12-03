# DriverAlert

DriverAlert is a Java-based research prototype for real-time driver drowsiness detection using computer vision. It is being developed for CSC311 – Advanced Programming by Jaskaran Bhogal and Dev Mondal.

The application will use a webcam and pretrained OpenCV models to locate a face, identify eye landmarks, calculate the Eye Aspect Ratio (EAR), and detect sustained eye closure. A JavaFX dashboard will display live monitoring statistics and provide visual and audible warnings when potential signs of fatigue are detected.

## Project status

**Planning / initial development.** The implementation plan is available, but the application, build configuration, model setup scripts, and tests have not yet been implemented. The features and commands below describe the intended system.

## Planned features

- Real-time webcam monitoring with facial landmark overlays.
- Eye Aspect Ratio measurements for both eyes.
- Blink tracking and time-based prolonged eye closure detection.
- Visual caution indicators and audible warnings.
- Tracking-loss handling and personalized EAR calibration.
- JavaFX dashboard with live statistics, EAR history and monitoring controls.
- Recorded video fallback and automated tests for the detection algorithm.

## Technology stack

| Technology | Purpose |
| --- | --- |
| Java 25 | Application logic and concurrency |
| JavaFX 25, FXML and CSS | Desktop interface |
| JavaCV / Bytedeco and OpenCV | Camera capture and computer vision |
| Haar Cascade and LBF Facemark | Pretrained face and 68-point landmark detection |
| Maven | Build and dependency management |
| JUnit 5 | Automated testing |
| GitHub Actions | Continuous integration |

All processing is intended to run locally. No paid APIs, database, backend server, custom model training or dedicated GPU are required.

## How it works

1. Capture webcam frames using OpenCV.
2. Detect a face using the pretrained Haar Cascade classifier.
3. Extract 68 facial landmarks with the LBF model.
4. Calculate EAR using the six landmarks around each eye.
5. Monitor how long the eyes remain closed using a time-based state machine.
6. Update the JavaFX dashboard and trigger warnings when the configured duration is exceeded.

A background worker will process frames independently of the JavaFX application thread. The detector will report unavailable tracking rather than infer fatigue or alertness when the face or eye landmarks cannot be measured reliably.

## Getting started (planned)

Prerequisites: JDK 25, Git, Maven (or the project Maven Wrapper once added), a webcam and camera permission. IntelliJ IDEA is the recommended IDE.

Clone the repository:

```bash
git clone https://github.com/jaskaranbhogal/DriverAlert.git
cd DriverAlert
```

Once the initial setup stage is implemented, the intended commands are:

```bash
./scripts/download-models.sh
./mvnw clean test
./mvnw javafx:run
```

These commands are not yet runnable until the corresponding files are added. On macOS, allow camera access under System Settings → Privacy & Security → Camera if prompted.

## Documentation

- [Implementation plan](docs/Implementation%20plan.md) — complete technical blueprint, model sources, repository layout, architecture, algorithms, concurrency, UI design, implementation stages, team responsibilities and testing strategy. Developers and coding agents should read this before implementing features.

## Contributors

- Jaskaran Bhogal
- Dev Mondal

## Limitations and privacy

DriverAlert is an educational research prototype, not a validated medical or automotive safety system. It cannot establish that a person is safe to drive. All demonstrations and tests must be performed while stationary. Webcam processing is intended to remain local, with no footage saved by default. Model redistribution and third-party licenses must be verified before bundling weights or other assets.

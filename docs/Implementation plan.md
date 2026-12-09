# Implementation Plan

**Project:** DriverAlert — Real-Time Driver Drowsiness Detection Using Java and OpenCV  
**Course:** CSC311 – Advanced Programming  
**Contributors:** Jaskaran Bhogal and Dev Mondal  
**Status** · Stages 8–10 add optional session history, evaluation and Apple Silicon packaging. [History](stages/stage-8.md) · [Research](stages/stage-9.md) · [Release preparation](stages/stage-10.md). Earlier implementation details are in [Stage 7](stages/stage-7.md), [Stage 6](stages/stage-6.md), [Stage 5](stages/stage-5.md), and [Stage 4](stages/stage-4.md).

## 1. Objective and scope

DriverAlert is a local Java desktop research prototype that processes webcam frames, detects facial landmarks, estimates eye openness using the Eye Aspect Ratio (EAR), and produces visual and audible warnings for sustained eye closure. It distinguishes brief blinks from prolonged closure and reports when reliable tracking is unavailable.

The application must work offline after dependencies and pretrained models have been downloaded. No database, backend, cloud service, API key, Python runtime, custom model training, GPU, or vehicle integration is required. All testing must be done while stationary. The application detects observable signs associated with drowsiness; it is not a validated fatigue diagnosis or automotive safety system, and a normal monitoring state does not establish that someone is safe to drive.

### Requirements and priorities

| Priority | Features |
| --- | --- |
| P0 – core | Webcam capture, face detection, 68-point landmarks, EAR, time-based eye closure detection, tracking-loss handling, JavaFX preview, status and audio warning, background processing, automated tests |
| P1 – reliability and usability | Personalized calibration, blink counter, EAR history chart, FPS counter, settings, video file fallback, clear startup and camera errors |
| P2 – optional | Approximate rolling eye-closure percentage, yawning and head pose experiments, CSV export |

Finish P0 before P1; do not add P2 features at the expense of reliable core functionality. Video fallback should be prioritized once live monitoring works.

## 2. Technology stack

| Technology | Role |
| --- | --- |
| Java / JDK 25 | Primary language; records, enums, interfaces, concurrency |
| JavaFX 25, FXML and CSS | Desktop UI and charts |
| JavaCV / Bytedeco 1.5.12 | Java bindings and packaged native libraries |
| OpenCV 4.11 (via JavaCV) | Webcam/video capture, preprocessing, face and landmark inference |
| Haar Cascade | Pretrained frontal face detection |
| LBF Facemark | Pretrained 68-point landmark fitting |
| EAR | Geometric eye-openness measurement |
| ExecutorService, AtomicReference, AnimationTimer | Background processing and UI handoff |
| Java Sound API | Local WAV warning |
| Maven and Maven Wrapper | Dependency management and reproducible builds |
| JUnit Jupiter 5.13.4 | Automated tests |
| GitHub Actions | Compile and test on pushes and PRs |
| IntelliJ IDEA | Development and debugging |

Versions are initial pinned choices, not requirements to use the latest release. Verify JDK/native compatibility on both developers' machines first. Prefer a non-modular project initially to simplify JavaFX and native dependency integration. Use the Bytedeco `org.bytedeco.opencv` API consistently; do not mix it with the separate `org.opencv` Java bindings.

### Maven setup

Create a POM using compiler release 25, JavaFX 25 and JavaCV 1.5.12. Include:

- `org.bytedeco:javacv-platform:1.5.12`
- `org.openjfx:javafx-controls:25`
- `org.openjfx:javafx-fxml:25`
- `org.junit.jupiter:junit-jupiter:5.13.4` (test scope)

Configure compatible Maven compiler and Surefire plugins and the JavaFX Maven plugin with `com.driveralert.Launcher` as main class. Add the Maven Wrapper. The platform package can be a large initial download; optimize native platform selection only after both developers can run the app.

## 3. Pretrained models

The baseline Haar and LBF models are publicly downloadable. Stages 11 and 12 add a local YuNet/Face Mesh provider and YOLOX-Nano, with pinned installation and checksum verification. [Modern vision](stages/stage-11.md) · [Distraction analysis](stages/stage-12.md)

| Model | File | Purpose |
| --- | --- | --- |
| Haar Cascade frontal face classifier | `haarcascade_frontalface_alt2.xml` | Locate a frontal face and return its bounding rectangle |
| Local Binary Features (LBF) Facemark | `lbfmodel.yaml` | Fit 68 facial landmarks within a detected face |

Sources:

- Haar Cascade: https://github.com/opencv/opencv/blob/4.x/data/haarcascades/haarcascade_frontalface_alt2.xml
- LBF: https://github.com/kurnianggoro/GSOC2017/blob/master/data/lbfmodel.yaml
- JavaCV webcam example: https://github.com/bytedeco/javacv/blob/master/samples/LBFFacemarkExampleWithVideo.java
- OpenCV facemark tutorial: https://docs.opencv.org/4.x/d7/dec/tutorial_facemark_usage.html

The cascade uses learned Haar-like features and a cascade of classifiers to locate the face. The LBF model estimates facial landmark coordinates using learned local features and regression. Neither model classifies drowsiness; the application's own Java logic interprets the eye coordinates.

Use zero-based indices 36–41 and 42–47 for the two eyes. Mouth indices 48–67 may be used for future yawning experiments.

### Model management

- Store downloaded models in `models/`; keep a tracked README with sources, expected filenames, and setup instructions.
- Provide a repeatable `scripts/download-models.sh` using HTTPS, fail on download errors, and verify that downloads are real model files rather than GitHub HTML pages. Pin upstream revisions and record SHA-256 checksums once obtained and verified.
- Ignore downloaded model files in Git until their redistribution rights are confirmed, especially the LBF weights. Document upstream licensing/attribution in `THIRD_PARTY_NOTICES.md`; do not assume a repository license necessarily covers model weights or training data.
- Load models once per monitoring service lifecycle, not per frame. Validate the cascade and LBF initialization; report a clear error if either file is missing or invalid.
- Stage 1 is successful only after real landmarks are displayed on both developers' machines. Native library compatibility and accuracy are not yet verified.

## 4. System design

```mermaid
flowchart TD
    A[Webcam source] --> C[Frame acquisition]
    B[Recorded video source] --> C
    C --> D[Grayscale and face detection]
    D --> E[LBF facial landmark fitting]
    E --> F[Validate landmarks and calculate EAR]
    F --> G[Calibration and time-based state machine]
    G --> H[Immutable monitoring snapshot]
    G --> I[Alert service]
    H --> J[JavaFX dashboard]
    I --> K[Audible warning]
    D -->|No reliable single face| L[Tracking lost]
    E -->|Invalid landmarks| L
    L --> G
```

| Layer | Responsibilities |
| --- | --- |
| Capture | Open, read and close webcam or video; provide timestamps |
| Vision | Preprocess frames, detect face, extract landmarks, annotate preview |
| Detection | Pure Java EAR, calibration, blink tracking, closure timer and state machine |
| Orchestration | Monitoring lifecycle, background worker, result publishing, error handling |
| Presentation | JavaFX controls, preview, statistics, charts, status and settings |
| Alerts | Play/stop local audio and handle warning transitions |

Keep detection logic independent of JavaFX, the camera and OpenCV native objects so that it is deterministic and testable. No facial identification or recognition of personal identity is needed.

## 5. Proposed repository structure

This is the target layout; create files incrementally as stages are implemented.

```text
DriverAlert/
├── .github/workflows/ci.yml
├── .mvn/
├── mvnw
├── mvnw.cmd
├── pom.xml
├── README.md
├── .gitignore
├── THIRD_PARTY_NOTICES.md
├── models/README.md
├── scripts/download-models.sh
├── docs/
│   ├── Implementation plan.md
│   ├── architecture.md
│   ├── algorithms.md
│   ├── setup.md
│   ├── testing.md
│   └── references.md
├── demo/README.md
└── src/
    ├── main/
    │   ├── java/com/driveralert/
    │   │   ├── Launcher.java
    │   │   ├── DriverAlertApp.java
    │   │   ├── controller/
    │   │   │   ├── DashboardController.java
    │   │   │   └── SettingsController.java
    │   │   ├── capture/
    │   │   │   ├── FrameSource.java
    │   │   │   ├── WebcamSource.java
    │   │   │   └── VideoFileSource.java
    │   │   ├── vision/
    │   │   │   ├── FaceDetector.java
    │   │   │   ├── LandmarkDetector.java
    │   │   │   └── FrameAnnotator.java
    │   │   ├── detection/
    │   │   │   ├── EyeAspectRatio.java
    │   │   │   ├── DrowsinessDetector.java
    │   │   │   ├── BlinkTracker.java
    │   │   │   └── CalibrationService.java
    │   │   ├── service/
    │   │   │   ├── MonitoringService.java
    │   │   │   ├── AlertService.java
    │   │   │   └── SessionService.java
    │   │   ├── model/
    │   │   │   ├── Point2D.java
    │   │   │   ├── EyeMetrics.java
    │   │   │   ├── MonitoringResult.java
    │   │   │   ├── MonitoringSettings.java
    │   │   │   └── DriverStatus.java
    │   │   └── util/
    │   │       ├── ModelLoader.java
    │   │       └── ImageConverter.java
    │   └── resources/
    │       ├── fxml/dashboard.fxml
    │       ├── fxml/settings.fxml
    │       ├── css/styles.css
    │       └── audio/alarm.wav
    └── test/java/com/driveralert/
        ├── detection/EyeAspectRatioTest.java
        ├── detection/DrowsinessDetectorTest.java
        ├── detection/BlinkTrackerTest.java
        └── detection/CalibrationServiceTest.java
```

## 6. Code flow and component contracts

1. Launch JavaFX and show an idle dashboard. Validate configuration and initialize models off the UI thread.
2. On Start, open the selected source on a single worker. Request 640 × 480 at 20–30 FPS; measure actual processing rate rather than assuming camera settings are honored.
3. Read each frame and timestamp it. Convert to grayscale for face detection; optionally equalize the histogram. Use the original frame or the format expected by the LBF API for landmark fitting.
4. Detect exactly one usable frontal face. If zero or multiple faces are detected, or landmark fitting fails, mark tracking unavailable. Validate count (68), finite coordinates and sensible eye widths.
5. Extract both six-point eye arrays, calculate EAR independently, and average the valid values. Invalid measurements produce unknown tracking, not closed eyes.
6. Apply calibrated or default thresholds, hysteresis, blink duration and sustained closure timing. Publish status and metrics.
7. Annotate the preview with face rectangle, eye landmarks and status. Send a safely copied preview and immutable result to JavaFX.
8. Trigger the audio warning on entry into the warning state, not once per frame. Stop it when eyes reopen, tracking is lost, monitoring stops or an error occurs.
9. On Stop, end-of-file, application exit or camera error, release capture and native objects, stop audio and cleanly terminate the worker. Prevent concurrent start sessions and stale results from previous sessions.

### Capture and vision

`FrameSource` abstracts webcam and video-file inputs. Define open/read/close operations and a frame timestamp contract. Webcam uses Bytedeco OpenCV `VideoCapture(0)`; file playback uses the file path and media timestamps. Camera or file sources must be owned by the worker and released by the same lifecycle.

`FaceDetector` wraps `CascadeClassifier.detectMultiScale`. `LandmarkDetector` wraps `FacemarkLBF.create()`, `loadModel(...)` and `fit(...)`; use the JavaCV example to verify the actual vector and matrix types. `FrameAnnotator` draws overlays without changing the frame used for inference. `ImageConverter` copies pixels out of native storage for UI rendering.

### EAR algorithm

For six ordered eye landmarks P1 through P6:

```text
EAR = (distance(P2,P6) + distance(P3,P5)) / (2 * distance(P1,P4))
averageEAR = (leftEAR + rightEAR) / 2
```

Distances are Euclidean. Vertical distances decrease when the eye closes while horizontal width remains comparatively stable.

```java
public record Point2D(double x, double y) {
    public double distanceTo(Point2D other) {
        return Math.hypot(x - other.x(), y - other.y());
    }
}
```

```java
public final class EyeAspectRatio {
    private EyeAspectRatio() {}

    public static double calculate(Point2D[] eye) {
        if (eye == null || eye.length != 6) return Double.NaN;
        for (Point2D p : eye) {
            if (p == null || !Double.isFinite(p.x())
                          || !Double.isFinite(p.y())) return Double.NaN;
        }
        double horizontal = eye[0].distanceTo(eye[3]);
        if (horizontal < 1e-6) return Double.NaN;
        double vertical1 = eye[1].distanceTo(eye[5]);
        double vertical2 = eye[2].distanceTo(eye[4]);
        return (vertical1 + vertical2) / (2.0 * horizontal);
    }
}
```

Validate both eyes before averaging. Do not use NaN as an ordinary closure measurement.

### Proposed data contracts

```java
public enum DriverStatus {
    IDLE, CALIBRATING, MONITORING, EYES_CLOSED,
    CAUTION, DROWSINESS_WARNING, TRACKING_LOST, ERROR
}

public record EyeMetrics(
    double leftEAR, double rightEAR, double averageEAR,
    boolean trackingValid, long timestampNanos
) {}

public record MonitoringResult(
    DriverStatus status, EyeMetrics eyeMetrics,
    long eyeClosureMillis, int blinkCount,
    int warningCount, double framesPerSecond
) {}
```

`MonitoringSettings` contains validated closure/reopen thresholds, caution/warning duration, audio settings, source selection and overlay preferences. Share the immutable contracts before starting parallel work; do not expose mutable native matrices or arrays to the UI. A record containing a pixel array is not automatically immutable: defensively copy or transfer ownership and never mutate a published buffer.

## 7. Detection state machine

Initial engineering defaults (not medically validated):

| Parameter | Value |
| --- | --- |
| Close threshold | EAR below 0.20 |
| Reopen threshold | EAR at or above 0.23 |
| Minimum normal blink | 60 ms |
| Maximum normal blink | 500 ms |
| Caution | 1,000 ms of continuous observed closure |
| Warning | 2,000 ms of continuous observed closure |
| Calibration duration | 3–5 seconds |
| Maximum gap between valid observations | Initially 250 ms; tune to measured FPS |

Hysteresis means that an eye already marked closed remains closed until the higher reopening threshold is reached. This prevents flicker around a single threshold.

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> CALIBRATING: Start with calibration
    IDLE --> MONITORING: Start with defaults
    CALIBRATING --> MONITORING: Valid baseline
    MONITORING --> EYES_CLOSED: EAR below close threshold
    EYES_CLOSED --> CAUTION: Closure >= 1s
    CAUTION --> DROWSINESS_WARNING: Closure >= 2s
    EYES_CLOSED --> MONITORING: Reopen
    CAUTION --> MONITORING: Reopen
    DROWSINESS_WARNING --> MONITORING: Reopen
    MONITORING --> TRACKING_LOST: Invalid observation
    EYES_CLOSED --> TRACKING_LOST: Invalid observation
    CAUTION --> TRACKING_LOST: Invalid observation
    DROWSINESS_WARNING --> TRACKING_LOST: Invalid observation
    TRACKING_LOST --> MONITORING: Valid open eyes
    TRACKING_LOST --> EYES_CLOSED: Valid closed eyes, fresh timer
```

All active states can transition to IDLE on Stop and ERROR on unrecoverable failures. Calibration must not use invalid samples.

### Timing and warning behavior

- Use monotonic `System.nanoTime()` for live observations. For recorded video, use validated media timestamps; if unavailable, derive from frame index and verified FPS. Reset state on seek, rewind or non-monotonic timestamps.
- Start the closure timer when a valid closed-eye sample arrives. Compute elapsed duration from timestamps rather than frame counts. Evaluate warning before caution so a delayed but valid observation can select the correct state.
- Count a blink on reopening only when its continuous duration is within the normal blink bounds; do not count prolonged closures as blinks.
- Count one warning event per closure when the warning threshold is first crossed, regardless of the number of subsequent closed-eye frames.
- Reset closure timing and invalidate blink candidates on tracking loss or excessive sample gaps. If a valid closed observation arrives after a gap, start a new interval; never credit unseen time as eye closure.
- Use a watchdog for stale UI snapshots if capture stalls; do not continue displaying an apparently current normal state when no frames arrive.
- Treat no face, multiple faces, invalid landmarks and unreliable observations as TRACKING_LOST. Do not imply alertness when tracking is unavailable.

### Calibration

Collect a 3–5 second baseline of naturally open eyes with a single face in view. Use the median of valid samples, excluding obvious blinks/outliers. Require a minimum sample count and reasonable range; restart or fall back to explicitly labeled defaults if calibration is unreliable. Initial personalized thresholds can be 70% (close) and 80% (reopen) of baseline EAR; enforce ordering and validate with actual measurements. A manual sensitivity control is optional.

Example: baseline EAR 0.32 gives close threshold 0.224 and reopen threshold 0.256. These multipliers are experimental, not clinically established.

### Stage 5 fatigue indicators

Calculate rolling closed-eye time over valid eye time with interval trimming and independent coverage. Derive MAR from the inner-mouth LBF points and confirm sustained potential yawns through separate hysteresis. Extend the existing blink tracker with duration aggregates and extended closures. Compute event rates on the monitoring worker and publish the results for the dashboard and summary. [Stage 5 algorithms](stages/stage-5.md)

### Stage 6 head pose

Reuse the existing six selected facial landmarks for a generic 3D pose solve. Derive relative angles from a robust session-neutral webcam baseline. Track sustained head orientation and completed downward-and-return motion independently on the monitoring worker. Publish quality, orientation, and session aggregates alongside EAR and MAR. [Stage 6 geometry, timing and limitations](stages/stage-6.md)

### Stage 7 combined assessment

The worker consumes existing eye, mouth and pose measurements, counts only recent events, and publishes bounded contributions and coverage. A complete score requires every enabled channel. Partial coverage produces an explicit score range. Direct EAR warnings retain priority and combined audio starts disabled. [Stage 7 formulas and controls](stages/stage-7.md)

### Stages 11 and 12 advanced vision

Select the face pipeline at session start. Schedule object work at a configurable source-time cadence on the same worker. Route gaze, head orientation and phone observations into the independent distraction engine. Save only analytical measurements, states and events under schema 2. [Implementation and evaluation](stages/stage-12.md)

## 8. Concurrency and resource management

Use a single-thread ExecutorService for the capture, vision and detector pipeline. The JavaFX Application Thread handles controls and rendering only. Publish the latest snapshot via AtomicReference and consume it with AnimationTimer; avoid queueing Platform.runLater for every frame. Throttle chart updates and bound history (e.g., a 30-second chart) to avoid unbounded memory growth.

The worker owns native OpenCV objects. Reuse buffers where safe and release or close native matrices, vectors, classifiers and capture resources according to their Bytedeco lifecycle; use try/finally for cleanup. Do not share mutable Mat instances across threads. Audio should not block frame processing. Make start/stop idempotent, prevent overlapping workers and ensure stale snapshots cannot overwrite a new session. On shutdown request cancellation, close resources safely and terminate the executor without indefinitely blocking JavaFX.

## 9. UI design

A professional, responsive JavaFX dashboard with dark neutral surfaces, clear typography, and accessible status text alongside color indicators. Use one main screen first; avoid unnecessary navigation until monitoring works.

| Area | Content |
| --- | --- |
| Header | DriverAlert title, camera/source state, start and stop controls |
| Video preview | Live frames, face box, eye landmark overlay, optional overlay toggle |
| Metrics | Left/right/average EAR, blink count, closure duration, FPS |
| Status | Monitoring, eyes closed, caution, warning, tracking lost, error |
| Analytics chart | Select EAR, MAR, or rolling closure, with thresholds for EAR and MAR and gaps for missing data |
| Controls | Calibrate, adjust sensitivity, mute audio, select webcam/video input |
| Completed session summary | Duration, eye and mouth coverage, blink and closure durations, potential yawns, and established warning statistics |

Calibration and settings can be dialogs/panels rather than separate screens. Display missing values as unavailable. Show an explicit recording/file-source label when replaying footage. Audio can use an appropriately licensed bundled WAV or an original generated tone. Do not store webcam frames by default; only save consented test footage outside the repository.

## 10. Development workflow and team responsibilities

| Jaskaran Bhogal | Dev Mondal |
| --- | --- |
| Maven and OpenCV setup | JavaFX dashboard, FXML and CSS |
| Webcam/video capture | Metrics and chart |
| Face and landmark detection | Audio warning service |
| EAR and detection state machine | Calibration UI and settings |
| Worker and result publishing | UI integration and lifecycle controls |
| Algorithm unit tests | UI and local integration testing |

Shared: setup verification, API contract agreement, code review, integration, accuracy testing and documentation. Work can be reassigned as needed.

Create short-lived feature branches from main:

- `chore/project-setup`
- `feature/computer-vision`
- `feature/drowsiness-algorithm`
- `feature/dashboard`
- `feature/audio-alerts`
- `feature/calibration`
- `feature/video-playback`
- `test/detection-validation`

Merge the setup first, then agree on monitoring contracts so the dashboard can use simulated data while computer vision is implemented. Open small PRs, run tests, review teammate changes and resolve conflicts early. Do not commit build output, IDE caches, model weights of unconfirmed license, personal footage or secrets.

GitHub Actions should use JDK 25, cache Maven, and execute `./mvnw -B clean verify` for pushes to feature branches and PRs targeting main. Headless unit tests must not need a webcam, model weights, JavaFX UI initialization or audio hardware. Native/model integration and camera tests are separate local checks. No deployment pipeline is required.

## 11. Setup and implementation stages

Planned commands after scaffolding is created:

```bash
git clone https://github.com/jaskaranbhogal/DriverAlert.git
cd DriverAlert
./scripts/download-models.sh
./mvnw clean test
./mvnw javafx:run
```

On macOS, grant camera access to the IDE or launching terminal under System Settings → Privacy & Security → Camera when prompted. If camera 0 fails, check permissions, whether another app owns the camera, and native architecture compatibility. Provide a helpful failure message and video-file fallback. Windows users can use `mvnw.cmd`; the initial download script targets macOS/Linux.

| Stage | Work | Acceptance gate |
| --- | --- | --- |
| 1 – Setup and proof of concept (Dec 3) | Scaffold Maven/JavaFX, model download, webcam smoke test, face and landmark example | Both developers can open webcam and see 68 landmarks; document native issues |
| 2 – Detection and dashboard (Dec 4) | Implement EAR, timestamp-driven state machine and blink tests; develop dashboard with mock snapshots | Deterministic algorithm tests pass; dashboard renders representative states |
| 3 – Integration (Dec 5) | Connect worker, preview, metrics, start/stop and alerts | Live monitoring, brief blink without alarm, prolonged closure alarm, reopen clears, tracking loss visible |
| 4 – Reliability (Dec 6) | Calibration, settings, bounded chart, recorded video fallback, session summaries, lifecycle and resource tests | Repeatable start/stop, stable thresholds, fallback video, and completed summaries |
| 5 – Evaluation (Dec 7) | Controlled experiments, performance checks, error fixes and documentation | Actual evaluation results recorded, limitations documented |
| 6 – Stabilization (Dec 8) | Review and merge completed PRs, run clean clone smoke tests, freeze release | Reproducible demo-ready build tagged v1.0-demo |

Schedule is provisional. Resolve the model integration risk first, and reduce optional features if it takes longer than expected.

## 12. Testing and validation

### Automated tests (pure Java unless marked integration)

| Test | Expected result |
| --- | --- |
| Known open and closed landmark sets | Correct numeric EAR and lower EAR for closed eye |
| Null/incorrect count, non-finite points, zero width | Invalid result, no drowsiness classification |
| 60–500 ms blink followed by reopen | Exactly one blink; no warning |
| Closure shorter than normal blink minimum | No blink or warning |
| Exactly 1,000 ms and 2,000 ms closure | Caution and warning at defined boundaries |
| Eye reopening after caution or warning | Return to monitoring; clear warning |
| Continuous warning frames | One warning event |
| EAR between close/reopen thresholds | Preserve current eye state |
| Missing/invalid observation or long frame gap | Tracking invalidated, no accumulated unobserved duration |
| Reacquire closed eyes | New closure timer |
| Non-monotonic source timestamps | Reset detection safely |
| Calibration with insufficient samples | Reject baseline or use explicitly marked defaults |
| Stop/reset then start again | Fresh timers, counts and status |

Supply explicit timestamps or a controllable clock to unit tests instead of sleeping. Test invalid settings and boundaries too.

### Manual / integration testing

Test normal blinking, 1-second closure, 2–3 second closure, repeated rapid blinks, glasses, low lighting, head movement, looking away, leaving frame, multiple faces, denied camera permission, missing models, corrupt video, repeated start/stop and offline operation. Verify webcam and native dependencies on both computers. Verify chart does not grow indefinitely and audio is triggered only once per warning episode. Test responsiveness and measure FPS during monitoring. Perform all eye closure experiments while seated and stationary.

### Accuracy and performance evaluation

Record short consented stationary test sessions or use appropriately licensed clips. Manually label closure intervals and tracking availability independently from algorithm output. Separate calibration/tuning from evaluation sessions where possible. Define event matching tolerance and report sample counts, conditions, and actual results:

- Event precision = true warning events / all generated warning events.
- Event recall = detected labeled warning events / all labeled warning events.
- False alarms per session or minute.
- Detection latency relative to labeled closure start and the configured warning threshold.
- Frame-level accuracy only if frame-level labels are available; report tracking coverage separately.
- Average processing FPS, and optionally processing latency distribution.

Report unavailable metrics where denominators are zero. Do not invent results or claim a clinical or driving-safety validation from this small experiment.

## 13. Research and technical references

- Tereza Soukupová and Jan Čech, *Real-Time Eye Blink Detection Using Facial Landmarks* (2016): https://vision.fe.uni-lj.si/cvww2016/proceedings/papers/05.pdf
- OpenCV documentation: https://docs.opencv.org/4.x/
- JavaCV source and samples: https://github.com/bytedeco/javacv
- JavaFX documentation: https://openjfx.io/openjfx-docs/
- Model sources and license details: see Section 3; confirm exact versions and licensing during setup.

## 14. Instructions for coding agents

- Treat this file as the agreed initial design, not evidence that a feature is implemented. Inspect the actual branch, files and tests before making changes.
- Use the repository name DriverAlert and the package namespace `com.driveralert`. Keep Java as the implementation language.
- Implement in stages and keep the build working. Do not introduce a backend, database, paid API or training pipeline without explicit team approval.
- Preserve module boundaries and monitoring result contracts; communicate changes to both developers.
- Prioritize real webcam/landmark proof of concept, then pure detection tests, then UI integration. Do not substitute mock detections for the real pipeline in the finished app.
- Clearly distinguish simulated data, recorded video, and live results. Avoid reporting unsupported accuracy claims or labeling the user as safe to drive.
- Never check in sensitive footage, credentials, or unverified model redistribution material.
- After each stage, run relevant tests, summarize actual results, and update README/setup documentation and this plan if a significant technical decision changes.

# DriverAlert architecture

```mermaid
flowchart LR
    Camera["Webcam or recorded video"] --> Provider["Worker-owned provider selection"]
    Provider --> Modern["Letterboxed YuNet + rotated Face Mesh crop"]
    Provider --> Legacy["Haar + LBF"]
    Modern --> Feedback["Reliable mesh anchors guide the next crop"]
    Feedback --> Modern
    Modern --> Measurements["Independent EAR, mouth, pose and iris measurements"]
    Legacy --> Measurements
    Measurements --> Wizard["Guided calibration"]
    Wizard --> Profiles["Local provider profiles"]
    Profiles --> Analysis
    Measurements --> Analysis["Timestamped observations and mouth event classification"]
    Analysis --> Snapshot["Immutable live snapshot"]
    Analysis --> Analytics["Statistics and bounded timeline"]
    Snapshot --> JavaFX["JavaFX dashboard and alert coordinator"]
    Analytics --> History["Optional local history and exports"]
    Replay["Synthetic post-vision fixture"] --> Analysis
    Research["Recorded evaluation and benchmarks"] --> Camera
```

## Runtime boundaries

| Area | Entry points and responsibilities |
| --- | --- |
| Capture and vision | `FrameSource` exposes native BGR frames and reliable source timestamps. `VideoFileSource` paces local playback by default. `MonitoringService` verifies models and owns capture, provider selection, crop tracking, feature validity, pose geometry, sampled phone inference and preview conversion. |
| Temporal analysis | `ObservationPipeline` runs `SessionAnalysis`, `PoseAnalysis`, `FatigueAssessmentEngine`, statistics and analytics. Settings enter through synchronized controls and apply at the next observation. The worker owns detector state and copies the BGRA preview before publication. |
| Calibration | `CalibrationWizard` sequences the existing collectors. `MonitoringService` matches profiles to the actual provider and model version, and gates analysis while the dialog is active. `CalibrationStore` validates the separate versioned file and publishes atomic replacements from a dedicated writer. |
| Presentation and alerts | `DashboardController` polls one immutable snapshot and applies the watchdog when a camera stalls. Tabs reuse the same instance. `AlertCoordinator` gives direct EAR warnings priority and the Java Sound service owns playback. |
| History | `SessionTimeline` observes all published worker frames before dashboard polling. `SessionRecord` snapshots the bounded collections at stop, EOF or failure. Existing summary callers see only completed sessions. `SessionHistoryService` serializes preference, repository and export operations on a dedicated worker. |
| Reporting | `SessionExports` uses the same typed session record for structured JSON, CSV and local HTML. `SessionComparisonService` identifies incompatible configuration changes and calculates rates with a documented session-time denominator. |
| Evaluation | `EvaluationRunner` operates on recorded inputs through `MonitoringService`. `ObservationReplay` injects synthetic inputs after geometric measurement through the same analysis component. Both use the production event timeline. |

## Threading and persistence

The capture worker releases native handles through try-with-resources before marking a session idle. JavaFX asks for camera shutdown without waiting on a native call. The background history executor finishes accepted writes during app shutdown, with a bounded wait for the monitoring worker to enqueue a final opt-in save. Time and statistics exclude invalid or excessively separated observations using existing detector continuity rules. Source-relative charts use explicit gaps and markers for lost continuity.

JSON is validated at the storage boundary. A complete file is staged in the destination directory before publication. Data records may contain dates, calibration settings and status transitions, so review exports before sharing. History currently opens the saved local catalog together. Per-session sample and event limits constrain worker memory. A very large saved catalog can take longer to load and consumes more heap. Corrupt or unsupported files are skipped with a visible count.

The primary resource review found one redundant native BGR preview buffer and full-frame copy. It was removed while retaining immutable BGRA snapshots. Tracking and reacquisition run on the capture worker. Alerts and history consume the same immutable observations as the dashboard. [Stage 13 tracking](stages/stage-13.md) [Measured cost](benchmark-results.md) · [Snapshot semantics](monitoring-contract.md)

Calibration consumes measurements before event classification. The worker still acquires frames and publishes previews while analyzers receive unavailable observations. Entering calibration interrupts open episodes, and resumed frames start new episodes. Profile reads are bounded and match baselines to the actual webcam provider after initialization. The calibration writer serializes updates separately from history and capture. Session records keep their existing schema. [Calibration workflow and storage](stages/stage-16.md)

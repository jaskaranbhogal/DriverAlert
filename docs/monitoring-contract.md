# Monitoring contract for the dashboard

## Service and snapshots

Use `MonitoringService(Path modelDirectory)` for defaults or `MonitoringService(Path, MonitoringSettings)` for custom settings. Constructor arguments are non-null. Stage 4 applies immutable detection profiles between observations and publishes the current profile in each snapshot. Share the service instance between controls and the snapshot consumer.

| API | Behavior |
| --- | --- |
| `start()` | Requests a fresh session. Returns `true` when accepted. Returns `false` during an active session, including cleanup, or after service shutdown. |
| `stop()` | Requests cancellation and immediately publishes `STOPPING` with cleared statistics. Safe when idle. |
| `latest()` | Returns the most recent immutable, non-null `Snapshot`. Poll it from the dashboard's JavaFX `AnimationTimer`. Intermediate snapshots may be skipped. |
| `setLandmarkOverlay(boolean)` | Controls landmark drawing for subsequent frames. EAR and face detection continue with the overlay hidden. |
| `close()` | Requests shutdown, rejects future starts, and gives the worker a bounded cleanup window. |

| `Snapshot` accessor | Type and meaning |
| --- | --- |
| `state()` | `MonitoringService.State`. `IDLE` is disconnected, `STARTING` is initialization, `RUNNING` is streaming, `STOPPING` is cleanup, `COMPLETED` marks media EOF, and `FAILED` is a terminal session error. |
| `tracking()` | Non-null descriptive face/landmark tracking string. Use `detectionAt(now).status()` for detection and alert logic. |
| `landmarks()` | Number of fitted landmarks for the frame, usually 0 or 68. |
| `fps()` | Measured processing frames per second. Zero before the first rate sample or while inactive. |
| `error()` | Non-null error text. Empty string when there is no current error. |
| `preview()` | Nullable preview. Its dimensions are in pixels. `pixels()` gives a read-only BGRA buffer, four bytes per pixel with opaque alpha. |
| `timestampNanos()` | Monotonic wall-clock receive timestamp for a frame, or publication timestamp for a lifecycle snapshot. Compare only with timestamps on the same clock. Values can be negative. |
| `isStale(long now)` | Camera/UI watchdog. True after 3 seconds in `RUNNING` or `STOPPING`, or 20 seconds in `STARTING`. |
| `detection()` | Non-null detection result as published for that snapshot. |
| `isDetectionStale(long now)` | True for a running snapshot older than the configured maximum observation gap. |
| `detectionAt(long now)` | Effective result for UI and alert consumers. For expired running snapshots, returns `TRACKING_LOST` with unavailable EAR and zero current closure while preserving the original timestamp, published FPS, settings, and session totals. |

The Stage 1 seven-argument `Snapshot` constructor is still available for callers and fixtures. It supplies an unavailable detection result with default settings. Use the eight-argument constructor to supply explicit detection data.

```java
var snapshot = monitoring.latest();
long now = System.nanoTime();
var detection = snapshot.detectionAt(now);
var eyes = detection.eyeMetrics();
String average = eyes.trackingValid()
        ? String.format(java.util.Locale.ROOT, "%.3f", eyes.averageEAR())
        : "—";
```

Use the camera state for Start/Stop controls and `isStale(now)` to hide an expired preview. Use `detectionAt(now)` for EAR, closure, and warning display. Compute the effective status even when the snapshot reference is unchanged so a blocked stream clears a displayed warning. Plot missing EAR as a gap.

## Detection data

`MonitoringResult` is a record. `status()`, `eyeMetrics()`, and `settings()` are non-null. `eyeClosureMillis()` is the current observed episode in whole milliseconds and zero outside active closure. `blinkCount()` and `warningCount()` are the completed session event totals. A warning event is counted when a closure reaches the warning state. `framesPerSecond()` matches the measurement in the published snapshot.

`EyeMetrics` is a record with `leftEAR()`, `rightEAR()`, `averageEAR()`, `trackingValid()`, and `timestampNanos()`. The average is computed from the two dimensionless ratios. Left and right refer to the subject. All three ratios are finite and nonnegative when valid, or `Double.NaN` when unavailable. Use `trackingValid()` before displaying or plotting EAR. The timestamp is webcam observation time or normalized video presentation time, even when measurements are unavailable. For lifecycle snapshots it identifies when the snapshot was made.

| `DriverStatus` | Meaning |
| --- | --- |
| `IDLE` | Capture is idle, starting, or stopping. Session counters and closure are zero. |
| `CALIBRATING` | Collecting a webcam baseline. No active closure or warning; completed events are retained. |
| `MONITORING` | Valid tracking with eyes classified open. |
| `EYES_CLOSED` | Valid tracking with closed eyes and closure below caution duration. |
| `CAUTION` | Observed closure at or above caution duration and below warning duration. |
| `DROWSINESS_WARNING` | Observed closure at or above warning duration. |
| `TRACKING_LOST` | No usable current tracking, including invalid timestamps, observation gaps, or expired frames. |
| `ERROR` | Monitoring failed. Use `Snapshot.error()` for the reason. |

`MonitoringSettings.defaults()` returns the prototype settings. The settings record exposes `closureThreshold()`, `reopeningThreshold()`, `minimumBlinkMillis()`, `maximumBlinkMillis()`, `cautionMillis()`, `warningMillis()`, and `maximumObservationGapMillis()`. Thresholds are positive finite ratios. Durations must be positive and fit in nanoseconds, with minimum blink ≤ maximum blink < caution < warning. See [Algorithms](algorithms.md) for the values.

For a future alert consumer, enter the audible warning on transition to effective `DROWSINESS_WARNING`. Stop it as soon as effective status leaves that state. `warningCount()` increments once per closure and may jump between polls since snapshots are coalesced. A fresh session resets both counters, including after a failure. Tests or mock dashboards can construct immutable results with the public records and use `MonitoringResult.withoutObservation(...)` to create idle, error, or tracking-unavailable fixtures.

## Source, calibration, and completed sessions

`selectSource(InputSource)` accepts a webcam or a local video path while the worker is idle. Stop and wait for cleanup before switching. Video EOF publishes `COMPLETED` after release. `configure(DetectionProfile)` updates effective thresholds and durations between observations. `calibrate()` starts an attempt during webcam monitoring and `cancelCalibration()` cancels an active attempt. The worker resets pending episodes at these boundaries while retaining completed counts.

`Snapshot.source()` identifies webcam versus video, `profile()` conveys the threshold mode and base values, and `calibration()` carries progress and the most recent attempt outcome in the current session. Treat `timestampNanos()` as a wall-clock value. For media charts use the observation timestamp in `EyeMetrics`. Do not compare media timestamps directly to `System.nanoTime()`.

## Advanced vision and distraction

Vision and distraction configuration is accepted while monitoring is stopped. `Snapshot.visionAt(now)` exposes the provider, artifact identifiers, installation state, quality and independent timing. `distractionAt(now)` clears active measurements and warnings on stoppage or watchdog expiry. Session schema 2 stores optional advanced analytics and sampled scores. The reader migrates schema 1 with unavailable advanced fields. [Stage 11](stages/stage-11.md) · [Stage 12](stages/stage-12.md)

## Stage 7 combined assessment

`Snapshot.assessmentAt(now)` provides the effective `FatigueAssessment`. It clears the full score, contributions and active notification after the source watchdog expires. `score()` is an `OptionalDouble`. `observedPoints()`, `availableWeight()` and `possibleMaximum()` describe partial evidence. `evidence()` contains structured measurements, coverage, reason for unavailability and bounded points per indicator. `segment()` changes across scoring continuity breaks. `configureAssessment(settings)` atomically updates assessment settings at the worker boundary. `SessionSummary.assessment()` holds the last completed aggregate. Use `AlertCoordinator.signal` with the effective direct EAR status and effective assessment for precedence. [Stage 7 contract details](stages/stage-7.md)

## Stage 6 head pose metrics

`Snapshot.poseAt(now)` returns effective head pose data with stale observations and axes cleared. `pose()` holds the raw immutable published reading including `estimate()`, optional smoothed `relative()` angles, `orientation()`, confirmation state, count and last nod, and `calibration()`. Pose chart samples use the observation timestamp already exposed through `EyeMetrics`. `segment()` marks continuity breaks. Head pose settings are submitted through `configurePose`, independently of fatigue and EAR settings. `calibratePose()` is accepted during live webcam capture. `cancelPoseCalibration()`, `resetPoseNeutral()`, and `resetPose()` control the attempt or baseline. `SessionSummary.pose()` provides session aggregates after normal completion. [Stage 6 timing and calibration](stages/stage-6.md)

## Stage 5 fatigue metrics

`MonitoringResult.fatigue()` publishes immutable `FatigueMetrics`, including active fatigue settings, independent `MouthMetrics`, eye event durations and counts, rolling eye-closure percentage, blink and yawn rates per valid minute, and eye and mouth coverage fractions. Unavailable ratios and rates are NaN. Unavailable event durations use `OptionalLong.empty()`. The `eyeSegment()` and `mouthSegment()` values change across breaks in fatigue chart continuity. JavaFX should read effective results from `detectionAt(now)`. Staleness clears current mouth measurements and rolling readouts and retains historical event totals and durations.

`configure(profile, fatigueSettings)` submits both settings records atomically for the next worker observation. `setMouthOverlay(boolean)` toggles inner-mouth points independently of the other landmark overlay. `SessionSummary.fatigue()` adds session-wide indicators and independent coverage. [Duration and coverage semantics](stages/stage-5.md)

`completedSummary()` is nullable before the first completed session, and replaces the previous summary only after Stop or normal EOF. Durations with unavailable measurements use `OptionalLong.empty()`, and unavailable coverage and FPS use NaN. See [summary semantics](stages/stage-4.md#summary-semantics).

## Stage 8 persisted analytics

`completedRecord()` adds the most recent normal stop or EOF with immutable configuration, events and chart samples. `latestRecord()` can also describe a failed attempt. The completion listener runs on the worker after source release and queues optional I/O. Use `whenIdle()` to wait asynchronously for worker cleanup and this enqueue point. Session files omit capture paths and media. [Stage 8 data and timing](stages/stage-8.md)

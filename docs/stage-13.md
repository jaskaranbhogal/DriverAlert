# Stage 13 · Advanced facial tracking and yawn recognition

## What changed

Auto vision verifies the pinned YuNet and Face Mesh V2 files before opening ONNX Runtime. If modern initialization fails, it opens Haar/LBF and identifies the fallback in the dashboard. Webcam and video use the same provider selection. The native playback benchmark verified an active modern provider. The physical webcam check remains pending.

| Stage | Previous behavior | Stage 13 |
| --- | --- | --- |
| YuNet and reacquisition | Every frame was resized directly to 320 × 320. The resulting distortion was especially relevant to rectangular capture. One detector miss also discarded the mesh opportunity. | Letterbox to 320 × 320 with a uniform scale. Acquire from YuNet and reuse the last reliable fit to guide subsequent mesh crops. |
| Face Mesh crop | A box was expanded and clipped to the frame. Edge clipping could distort the crop or make it fail the crop aspect-ratio check. Detector jitter moved the crop directly. | Sample an expanded, rotated square with border padding and invert the same affine transform to return coordinates to source pixels. |
| Feature availability | The 68-slot adapter returned no landmarks if the outer eye span failed. Mouth, pose and eyes could all disappear together. | Keep the adapter for compatibility. Validate the face, eyes, native lip geometry, pose and iris separately. Pose uses facial anchors outside the eyelids and mouth. |
| Mouth and yawns | The modern path measured three pairs through the LBF adapter. Every opening held above the close threshold for the minimum duration could count at closure. | Measure the native inner rails in mouth-local coordinates. Require a sufficient peak, verified wide duration and a reliable closing transition. |

Haar/LBF keeps its frontal detector and legacy inner-mouth ratio. It shares the timestamped mouth classifier, optional calibration and dashboard. It reports geometry validity because LBF exposes no calibrated landmark confidence.

## Tracking and feature validity

1. YuNet centers a square letterbox around the frame and removes the scale and offset from each returned box. A single usable box seeds a crop with side length 1.55 times the larger face dimension. YuNet eye anchors provide the initial roll estimate.
2. The crop follows the current mesh fit. Forehead, chin, nose and the available side anchors estimate center, size and roll. A time-aware filter updates the next crop and smooths the displayed box. Face Mesh runs on each frame with an eligible single-face crop. Detector refresh is due after 300 ms of stable tracking or 100 ms when landmark presence drops or position, scale or roll changes quickly.
3. The YuNet confidence floor remains .72 and the Face Mesh presence floor remains .70. A failing fit prompts detection on the next frame. When the detector has found a compatible box in the same frame, the worker can retry the mesh once using that box. A recently successful crop can guide recovery for at most 180 ms. Missing features immediately publish as unavailable. A timestamp discontinuity, size change or new source resets the crop and the measurement filters.
4. A detector pass with multiple faces discards the previous region and blocks all facial observations on that frame. The next frame requires detection again. An entrant between scheduled scans may take up to the next refresh to be detected. A large discontinuity between accepted boxes also invalidates the current facial observation.
5. EAR retains the six-point formula per eye. Each eye needs a usable contour and full span. The modern path rejects a severely foreshortened eye relative to the other. Eye closure still requires bilateral evidence. Iris offsets require two geometrically plausible open eyes and consistent left/right offsets. The gaze calibration, phone sampling and distraction logic remain in the existing analysis pipeline.
6. Modern pose uses PnP with the nose tip, chin, temples and cheek anchors at indices 1, 152, 127, 356, 50 and 280. The normalized reprojection check still governs published pose. Legacy PnP keeps its original correspondences. Modern reference coordinates come from the 468-vertex MediaPipe canonical model in millimeters, with the nose as the origin and axes oriented to the camera convention. The installed landmark model adds ten iris points after the original topology. [MediaPipe canonical mesh, v0.10.18](https://raw.githubusercontent.com/google-ai-edge/mediapipe/v0.10.18/mediapipe/modules/face_geometry/data/canonical_face_model.obj)

Native crops, tensor buffers, OpenCV model handles and drawing primitives belong to the capture worker. The worker closes them when the source stops, reaches EOF or fails. Facial inference remains local. JavaFX renders snapshots and sends control changes to the worker.

## Native mouth geometry

The installed Face Mesh model, SHA-256 `f38c3321ceffbc9e95103480ad38cc3f52e7e1bde2bcee7cd9355d0b9138ac0c`, reports an `input_12` float tensor with shape `[N, 256, 256, 3]`, `Identity` with 1,434 coordinate values (478 triplets), and `Identity_1` with one presence logit. The native contours use this topology. [MediaPipe lip and iris indices](https://github.com/google-ai-edge/mediapipe/blob/master/mediapipe/python/solutions/face_mesh_connections.py)

- Inner corners are 78 and 308. The five upper/lower pairs are 81/178, 82/87, 13/14, 312/317 and 311/402. The preview joins the full upper and lower inner rails.
- Let `u = (right − left) / width` and let `v = (−u.y, u.x)` point down across the mouth. Each opening ratio is `dot(lower − upper, v) / width`. Native MAR is the median of the available ratios. The central pair and at least two other pairs must be present.
- Width relative to face height, downward orientation, pair order, crossing, tangential shear and agreement among pairs guard against bad geometry. Mouth confidence is mesh presence multiplied by the share of usable pairs. Modern mouth observations require at least .70 by that measure. The score is a diagnostic heuristic. [Model setup](../models/README.md)
- The local axis removes image-plane roll and dividing by mouth width removes uniform scale. Foreshortening at strong yaw or pitch can still change the ratio. The calculation uses projected geometry because the model's relative depth lacks camera calibration.
- Responsive time-based filters smooth EAR, MAR and lip overlays. Ratio filters reset on invalid samples, clock discontinuities or long gaps. Each new worker session starts with fresh state. The eye filter has a shorter time constant than the mouth filter.

## Mouth calibration and settings

In **Camera settings → Mouth calibration**, start a live stationary webcam session and select **Start mouth calibration**. Follow the resting, comfortable-opening and wide-opening prompts and select **Capture sample** at each pose. Each stage needs at least eight reliable frames spanning 750 ms. A missing sample or timing discontinuity clears that stage's partial capture. A subject change cancels the guide.

The method estimates the resting 85th percentile, normal-opening 15th and 85th percentiles, and wide-opening 15th percentile. The closed threshold sits 30% of the way from the resting high quantile to the normal low quantile. The open threshold sits 65% of the way across that gap. The wide threshold is halfway between normal high and wide low. Overlapping captures leave any previous profile available.

**Use calibrated mouth thresholds** selects the in-memory profile for the active provider, with manual values as the fallback. Clearing it uses the manual thresholds. The **Experimental fatigue settings** panel sets manual close, open and wide thresholds for the selected provider. The default ratios are .35, .45 and .475. The existing minimum yawn duration setting defaults to 1,500 ms, and rolling window and coverage controls still apply. Video playback uses manual thresholds. The personalized profiles last for the application run. The previous eye/pose calibration controls remain available independently. Session history records the effective fatigue thresholds and migrates older histories by deriving the previously absent wide threshold from their open and close values.

## Mouth event states

| State | Rule |
| --- | --- |
| Unavailable | Current timing, geometry or confidence is insufficient. Publish no MAR or duration. |
| Closed | The sample is below the close threshold or an opening has yet to cross the open threshold. |
| Open | The opening crossed the open threshold and continues above the close threshold. |
| Possible yawn | The episode has a wide peak and has accumulated wide-to-wide intervals for at least a third of the configured minimum. |
| Sustained wide opening | The episode meets the opening duration, and verified wide-to-wide intervals cover at least half of both the configured minimum and the observed episode. |

On reliable closure, a qualifying episode increments the completed candidate count once and feeds the existing fatigue timeline. Reliable opening and closing samples bound the final interval. Missing time never increases opening or wide duration. A missing segment up to 160 ms can retain the candidate, provided the mouth is still open when tracking returns. Unreliable clocks, larger gaps and detector-confirmed ambiguity break continuity. An episode ending while the face is unavailable or the recording ends is left uncounted. This is a geometric yawn candidate classifier. Prolonged speaking, laughing or an intentionally held opening can resemble a yawn.

## Dashboard

The live fatigue panel shows filtered MAR, mouth confidence, opening status and duration, and completed yawn candidates. Tracking shows current face presence and pose limitations. The existing head orientation and vision provider displays remain in their original locations. **Lip contours** enables upper and lower rails in the preview. While stopped, enable **Facial tracking diagnostics** under **Vision and distraction…** for the rotated crop outline and a readout on the research page with detector score, mesh presence, raw and filtered MAR, active thresholds, per-feature availability and rejection reasons. YuNet score is shown for the frames on which it actually runs.

## Evaluation

See [the recording protocol and reproduction commands](evaluation.md#stage-13-facial-tracking). Both native runs used the same 330-frame, 640 × 480, 30 FPS encoded clip on an Apple M2 with Java 25.0.4.1 and the pinned models. The clip animates a single public-domain portrait with roll, position and scale changes, lower illumination, occlusion, absence, and a second copy of the portrait. It can measure image-plane changes and tracking recovery. Actual yaw, pitch, expression and speech require recordings. Processing FPS excludes media decode and playback pacing. YOLOX was disabled for the face-only comparison.

| Native fixture | Main `2a20fde` | Stage 13 |
| --- | ---: | ---: |
| Face and mouth coverage, all 330 frames | 252/330 | 254/330 |
| Face and mouth coverage, 254 frames labeled single-face visible | 252/254 | 254/254 |
| Face and mouth coverage during roll | 58/60 | 60/60 |
| Accepted observations during absence / full occlusion / duplicate face | 0/30 · 0/6 · 0/40 | 0/30 · 0/6 · 0/40 |
| Reacquisition at the three labeled returns | 0/0/0 ms | 0/0/0 ms |
| YuNet calls | 330 | 118 |
| Processing throughput | 77.0 FPS | 131.9 FPS |
| Face inference p95 (YuNet plus mesh where run) | 14.69 ms | 12.87 ms |

A separate run with Haar/LBF explicitly selected opened the legacy provider and processed all 330 frames. It measured face and mouth on 217 frames, including 23 of the 60 roll frames.

A separate variable-rate synthetic mouth trace supplied identical ratios to both classifiers. This isolates temporal classification. The trace contains three simulated positive events and other openings, including speech-like oscillation.

| Minimum | Main TP/FP/FN | Stage 13 TP/FP/FN | Stage 13 precision / recall |
| --- | ---: | ---: | ---: |
| 1,500 ms | 1 / 1 / 2 | 2 / 0 / 1 | 100% / 67% |
| 1,000 ms | 3 / 1 / 0 | 3 / 0 / 0 | 100% / 100% |
| 750 ms | 3 / 2 / 0 | 3 / 1 / 0 | 75% / 100% |

On these traces, labeled mouth state accuracy was 100% in both versions, and the one speech-like false positive at each minimum disappeared. The 750 ms Stage 13 run counted an intentionally held opening. The 1,000 ms result warrants testing on consented recordings. The application keeps 1,500 ms until there is evidence for a default change.

The pinned models were retained. These fixtures demonstrate improvement on the measured roll and timing cases. Available model outputs lack per-landmark visibility. Partial occlusion and profile views can still produce plausible but inaccurate contours. Physical evaluation remains open for coverage across yaw and pitch, glasses and lighting, expression changes, real speech, smiles and laughter, yawn precision and recall, reacquisition latency and actual paced webcam FPS.

## Automated verification

`./mvnw clean compile`, `./mvnw clean test` and `./mvnw -B clean verify` passed on Java 25. Both test runs passed 229 tests. The JavaFX recorded-playback smoke test passed at both window sizes, including pinned previews, settings, chart selection, history, replay, stop and source switching. Unit and integration coverage includes rotated transforms, adaptive detector timing, ambiguity and reacquisition, native mouth mapping and scale/roll invariance, invalid geometry, independent EAR/pose/mouth validity, calibration, variable-rate smoothing and event timing, bounded interruptions, long gaps and schema migration.

## Changed files

| Area | Files |
| --- | --- |
| Face vision and preview | `ModernVisionProvider`, `LegacyVisionProvider`, `VisionProvider`, `FaceTrack`, `FaceRegion`, `FaceMeshGeometry`, `MeshMouth`, `HeadPoseEstimator`, `FrameAnnotator` |
| Observation and calibration | `MonitoringService`, `ObservationPipeline`, `SessionAnalysis`, `FatigueAnalysis`, `DrowsinessDetector`, `YawnDetector`, `MouthCalibration`, `TimedSmoother` |
| Settings and history | `EyeMetrics`, `FatigueSettings`, `MouthMetrics`, `VisionSettings`, `VisionStatus`, `SessionRecord`, `SessionSerializer` |
| Dashboard | `DashboardController`, `VisionSettingsDialog`, `dashboard.fxml` |
| Evaluation | `EvaluationRunner`, `SyntheticVideo`, `TrackingEvaluation`, `MouthTraceEvaluation`, `portrait-motion.json` |
| Regression tests | `EyeAspectRatioTest`, `YawnDetectorTest`, `MouthCalibrationTest`, `FatigueIntegrationTest`, `JsonSessionRepositoryTest`, `AdvancedVisionTest`, `FaceTrackTest`, `MeshMouthTest`, `HeadPoseEstimatorTest` |
| Documentation | `README.md`, `docs/architecture.md`, `docs/evaluation.md`, `docs/testing.md`, `docs/stage-13.md`, `models/README.md`, `evaluation-data/README.md` |

# Stage 4 reliability and video

## Run and use

With JDK 25 installed, run from the repository root.

```sh
./scripts/download-models.sh
./mvnw -B clean verify
./mvnw javafx:run
```

- **Webcam** uses the default camera. Grant the launching app Camera access if macOS asks, then click **Start** again.
- **Open video** selects a local recording. Click **Play video**, then use **Replay** after natural completion or choose **Webcam**. Stop and wait for cleanup before changing sources.
- **Calibrate** is available during a webcam session. While seated and stationary, face the camera in even light and keep your eyes naturally open for about five seconds. The dashboard shows progress, measurements collected, the outcome, and the successful baseline with effective thresholds. Cancel discards the attempt. Retry or choose Default in Settings after a failure.
- **Settings** provides Default, Automatic (calibrated), and Manual thresholds. Automatic uses the most recent successful calibration for the current window. Manual accepts base EAR values. Sensitivity adjusts both thresholds with the same scale. Apply also sets caution and warning durations in milliseconds. Reset detection defaults clears calibration and restores the original thresholds, zero sensitivity, and default durations. The existing landmark, graph, audio, and volume controls retain their choices.
- A summary opens on Stop or video completion. **Last summary** reopens it. The most recent completed summary stays in memory until another session completes or the application closes.

## Calibration and settings

A worker-owned calibration attempt samples at most once every 25 ms over a five-second monotonic wall-clock window. An invalid fit is rejected. Candidate ratios must be finite, between 0.10 and 0.80 on average, and reasonably symmetric, with the smaller eye EAR at least 55% of the larger. A median pass rejects ratios outside 75–125% of the preliminary median. This removes many blink and pose outliers. The median of the remaining samples becomes the baseline if at least 20 remain and accepted adjacent observations cover at least three seconds, subject to the same maximum observation gap as detection. The collecting count is provisional until filtering finishes.

The base closing threshold is baseline × 0.70 and reopening is baseline × 0.80. A baseline of 0.32 yields 0.224 and 0.256 at zero sensitivity. A sensitivity change of +10% multiplies both values by 1.10. Thresholds must stay finite, positive, ordered, and at most 1.0 after scaling. The original defaults are 0.20 and 0.23. The settings record enforces positive and ordered time ranges, including maximum blink shorter than caution and caution shorter than warning. These are experimental settings for an educational prototype.

The controller submits immutable profile and calibration commands. The single monitoring worker applies them at an observation boundary, after native inference. Applying a different profile or entering or leaving calibration clears incomplete closure and blink candidates while preserving completed events. A failed or canceled calibration retains the previous profile. While collecting, the worker publishes `CALIBRATING` and the dashboard clears audio. The graph resets its current trace when the effective closure threshold changes so old observations are never drawn against a new threshold.

## Capture and clocks

```text
WebcamSource or VideoFileSource
  → BGR frame and source timestamp
  → shared Haar + LBF + EAR pipeline
  → calibration or drowsiness detector
  → session statistics and latest immutable snapshot
  → JavaFX dashboard and Java Sound worker
```

Video uses JavaCV's packaged FFmpeg decoder and returns BGR frames to the existing OpenCV vision pipeline. The file chooser accepts MP4, MOV, MKV, AVI, WebM, and other local files the packaged decoder supports. Clip audio is ignored. The original alert sound still follows the detection state. Input files and webcam frames stay local. The decoder restricts input to the local file protocol.

The capture result carries a source observation timestamp and a separate monotonic wall-clock receive timestamp. Webcam uses the capture clock for both. Video normalizes decoded presentation timestamps to a timeline starting at zero. Blink and closure use that media timeline. The watchdog, UI session time, and cleanup use wall time. Playback waits on the worker for the remaining media interval after accounting for time spent processing, with individual pauses capped at one second. Playback can fall behind if inference is slow.

Missing, duplicate, or backwards PTS mark the affected observations unreliable. A finite nominal rate of 1–240 fps permits display pacing while timestamps recover. Estimated frames break detector continuity and are excluded from valid timed coverage. If timing and a nominal rate are absent, the session fails with a timing error. An empty or unsupported clip fails visibly, and a declared frame count can detect early decoder termination. Some formats supply no frame count, so an early EOF can be indistinguishable from an ordinary ending.

## Summary semantics

| Field | Meaning |
| --- | --- |
| Session time | Wall-clock time from accepted Start to Stop or cleanup at normal EOF, including setup and pacing. |
| Media analyzed | First-to-last decoded observation span. The last frame has no assumed trailing duration. Estimated timing is labeled. |
| Blinks, cautions, warnings | Session totals. A caution counts on entry to caution and a warning on entry to warning. A closure that jumps directly to warning counts only a warning. |
| Longest closure | Largest duration supported by observed closed samples. A valid open-only session can report zero. |
| Average FPS | Frame intervals divided by elapsed wall time between the first and last processed frames, including playback pacing. |
| Valid and unavailable tracking | Valid time is credited only between adjacent, reliable, valid measurements within the maximum gap. Other time in the measured span is unavailable. Webcam uses session wall time as the denominator. Video uses the decoded media span. |
| Coverage | Valid tracking time divided by the corresponding duration. A missing denominator or unreliable video timeline without a usable interval shows a dash. |
| Source and settings | Source type and final applied threshold mode and values. The summary indicates changes to the effective detection settings during the session. |

## Verification and limitations

The Stage 3 baseline ran 88 passing tests. Stage 4 ran 107 tests with no failures, errors, or skips. Stage 4 checks include real MP4 decoding and reopening from a generated file, deterministic media timing, valid-coverage and session counters, calibration filtering, cancellation and retry, configurable thresholds, EOF and source switching, and alarm clearing with fake audio playback. On Apple Silicon, a JavaFX check played a generated 52-frame MP4 through the full pipeline. The preview showed valid EAR and tracking loss, and the EOF summary reported a 2.55-second decoded span. Replay, Stop, input switching, and settings validation also passed. See [Testing](../testing.md) for the manual procedure.

The webcam smoke check acquired 640 × 480 frames, exercised calibration cancellation and retry, and verified Stop, the summary, and camera reopening. The live retry collected 10 accepted samples and correctly failed the minimum. Successful live calibration and physical speaker output remain acceptance checks.

Calibration quality depends on lighting, position, landmark precision, and enough processed observations. Some blinks may be too brief to sample. A headset or speaker and a stationary person in frame are needed to accept live calibration, eye behavior, and audible alert output.

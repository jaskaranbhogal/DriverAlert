# Stage 5 · Advanced fatigue indicators

DriverAlert adds rolling eye closure, mouth tracking, potential yawns, and blink analytics to the Stage 4 research prototype. Webcam and recorded video use the same analysis. The indicators are experimental. They cannot establish whether anyone is safe to drive. Perform physical demonstrations while seated and stationary.

## Observation timing and coverage

The worker uses monotonic capture timestamps for webcam input and normalized presentation timestamps for recordings. Wall-clock receive time is used for the dashboard watchdog. Two adjacent valid observations establish an interval only when their timestamps are strictly increasing and within the configured maximum gap (250 ms by default). An interval takes its classification from its left endpoint. Missing faces, invalid geometry, estimated media timestamps, calibration, and excessive gaps contribute no valid time. Eye and mouth validity are tracked independently.

Rolling eye closure is an EAR-based PERCLOS approximation. It divides the valid duration classified as closed by the total valid eye duration and multiplies by 100. It uses the existing EAR hysteresis and effective calibrated or manual thresholds. Intervals are clipped at the rolling window boundary. Coverage divides valid duration by elapsed source time since the window started, capped at the configured window length. Unreliable time can reduce coverage without being classified as open or closed.

The experimental defaults are a 60-second window, 10 seconds of valid observations, and 70% coverage. Coverage can appear before the metrics become available. Blink and potential yawn frequencies divide qualifying events in the window by the corresponding valid eye or mouth minutes. Event timestamps are the reopening time for a blink and the confirmation time for a potential yawn. The same minimum time and coverage apply to each channel independently. Reported rates can vary sharply in short samples.

The worker coalesces adjacent intervals with equivalent states between event boundaries. Each channel retains at most 16,384 intervals. If that limit is reached, old intervals are dropped conservatively from rolling coverage and rates. Session totals are accumulated separately in constant space. Effective EAR threshold changes, gap changes and calibration reset rolling eye history. Rolling setting changes reset both windows. Mouth setting changes reset the mouth window and its pending episode. Completed event counts and summary totals survive configuration changes within the current session.

## Mouth measurement and potential yawns

The worker measures the inner mouth from the existing LBF fit using zero-based indices 60–67. With Euclidean distance `d`, DriverAlert uses this ratio.

```text
MAR = (d(61, 67) + d(62, 66) + d(63, 65)) / (3 × d(60, 64))
```

A missing mouth point, a non-finite coordinate or distance, width below 1e-6 coordinate units, or a ratio above 2 makes MAR unavailable. The upper limit is an experimental geometry filter. A failed eye contour can coexist with a usable mouth contour, and vice versa.

| Mouth observation | Behavior |
| --- | --- |
| Unavailable | Breaks observation continuity and clears current opening and yawn status. |
| Normal | A sample at or above the opening threshold starts an opening. A sample at or below the closing threshold rearms confirmation. |
| Mouth open | Hysteresis retains an active opening until the closing threshold. The detector measures elapsed reliable time since opening began. |
| Possible yawn | One event is confirmed on a reliably observed open sample at or beyond the minimum duration. A reliably observed closure is required before another confirmation, including after loss of tracking. |

Defaults are MAR 0.45 for opening, 0.35 for closure, and 1,500 ms for confirmation. These thresholds need experimental evaluation. A reliable closing sample completes an opening and supplies the completed duration. Interrupted openings can contribute their observed portion to the longest duration. Confirmed counts survive interruption. Talking, laughing, pose, facial hair, and landmark errors can produce or hide similar geometry.

## Blink and closure statistics

The existing blink tracker still requires an observed open eye state before the closure and a reliably observed reopening after 60–500 ms inclusive by default. It accumulates the average and longest completed blink. An extended closure is counted once when observed duration exceeds the maximum blink duration, including at reliable reopening. Confirmed extended closures survive interruption. The average completed closure includes all reliably reopened closure episodes, including ordinary blinks and shorter closures. The longest reliably observed closure includes the observed part of an interrupted closure. Driver warning statuses, warning durations and audio still follow the existing EAR detector.

## Pipeline and dashboard

```text
Webcam or video → Haar face detection → one 68-point LBF fit
                → eye and inner-mouth measurements
                → EAR classification, blink events, MAR and potential yawns
                → rolling metrics and session totals → immutable snapshot → JavaFX
```

The dashboard shows current MAR, mouth status and opening duration, session potential yawns and average blink duration, rolling eye closure, blink rate, yawn rate, and tracking coverage. Missing current observations display a dash. Rolling metrics display a dash during warm-up or when coverage is insufficient. The chart selector switches among EAR, MAR and rolling eye closure. All traces display up to 45 seconds of timestamped history. The active thresholds appear on the EAR and MAR traces. The worker marks fatigue-chart continuity so JavaFX can show gaps even when polling skips an invalid observation.

In **Settings**, **Mouth points** toggles the inner-mouth overlay, and **Show analytics chart** controls chart visibility. Expand **Experimental fatigue settings** to edit the MAR thresholds, minimum yawn time, rolling window, valid time and coverage. **Apply** validates the values together with the EAR settings. **Reset detection defaults** restores the EAR and fatigue defaults. Settings remain in memory.

**Last summary** shows the most recent completed session after Stop or video EOF. It retains the Stage 4 totals and adds potential yawns, longest mouth opening, average and longest blink, extended closures, average completed and longest reliably observed eye closure, session-wide eye closure, and independent eye and mouth coverage. Session-wide closure uses all reliable classified eye time. The coverage denominator is webcam session wall time or the analyzed video span. The original Stage 4 tracking coverage remains visible and can include eye geometry during calibration. Sessions remain in memory until replaced by the next completed session.

## Verification and limitations

The fetched Stage 4 baseline passed 107 tests. Stage 5 passed all 135 tests with zero failures, errors, or skips. `./mvnw clean compile`, `./mvnw clean test`, and `./mvnw -B clean verify` succeeded with JDK 25. Tests use synthetic timestamps and geometry for interval trimming, calibration and settings changes, one-event-per-episode behavior, stale snapshots, and completed statistics. The existing native decoder test reopens a generated MP4 and checks EOF.

On Apple Silicon macOS, a JavaFX smoke test opened the app at its compact size, checked settings validation and MAR chart threshold selection, and presented synthetic current and stale mouth readings. The app played a generated no-face MP4 through the native pipeline, showed the preview, opened the EOF summary with a 2.96-second analyzed span and zero eye and mouth coverage, replayed the clip, and switched sources. A separate physical webcam smoke test acquired a 640 × 480 preview and verified Stop, native release, and the completed summary. The webcam frames were kept in memory. [Stage 5 acceptance checklist](testing.md#stage-5-acceptance)

An EAR approximation estimates binary eye state over sampled intervals. It does not measure eyelid occlusion directly. Sparse frames can miss short blinks or break continuity. Lighting, glare, pose, and fit quality can lower tracking coverage. Physical webcam calibration, live yawn accuracy, and speaker acceptance require stationary human testing. No performance benchmark or accuracy study was conducted.

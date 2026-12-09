# Stage 7 · Combined fatigue assessment

DriverAlert combines evidence from the existing eye, mouth, and pose trackers into an experimental score from 0 to 100. This implements an original Java scoring heuristic on top of the existing Haar/LBF pretrained vision pipeline. The score summarizes observed indicators and is neither a probability nor a validated assessment of fatigue or driving fitness. Demonstrate the prototype only while stationary.

## Pipeline and evidence window

The monitoring worker runs the existing Haar face detector and one LBF fit per usable frame. EAR classification, blink tracking, Stage 5 rolling statistics and potential yawns, and Stage 6 pose and potential nod detection run as before. The combined engine consumes their results before the worker publishes the immutable dashboard snapshot. It has no dependency on JavaFX or native OpenCV. Left and right head turns, up/down orientation, and tilt remain independent orientation observations. Only completed potential nod events can add pose-related fatigue points.

The assessment window defaults to 60 seconds. Adjacent reliable source timestamps within the active observation gap (250 ms by default) can contribute valid time. Webcam analysis uses monotonic capture time and recorded analysis uses media presentation time. Intervals use the older observation's eye classification and clip at the rolling boundary. Coverage divides valid time by the elapsed window, capped at the selected window length. Invalid, duplicate, reversed, estimated or excessively separated timestamps supply no duration. Event counts enter once at their original confirmation or completion timestamp and expire individually. Cumulative detector counters only identify newly confirmed events. The window caps storage at 16,384 records, coalesces matching intervals without an event at their boundary, and conservatively drops the oldest evidence if it reaches the limit.

At the defaults, each rolling channel requires at least 10 seconds of valid observations and 70% coverage. Eye-closure, blink and mouth scoring also require the corresponding Stage 5 rolling readings to pass their own coverage checks. Pose uses independently validated Stage 6 observations. Each channel requires usable current tracking, even if the window still contains prior evidence. Changes to assessment or upstream classification settings and entry into or exit from either calibration start a fresh assessment window. Missing observations and interruptions break assessment transition timing. Stop and replay start fresh live counters, and completed statistics remain available separately.

## Exact scoring

Let `clamp(x)` limit a normalized value to [0, 1]. Multiply each normalized result by its configured maximum. After weighting, add the available points without redistributing any disabled or unavailable points.

| Indicator | Maximum | Normalized evidence |
| --- | ---: | --- |
| Sustained eye closure | 35 | Let `C` be current closure in ms, `B` the maximum normal blink, `A` the caution duration, and `W` the warning duration. Below caution, use `clamp(0.5 × (C − B) / (A − B))`. At caution or later, use `clamp(0.5 + 0.5 × (C − A) / (W − A))`. The active EAR thresholds and hysteresis determine the closure. |
| Rolling eye closure | 30 | Use `clamp(P / 40)`, where `P` is the percentage of valid eye time classified closed in the configured assessment window. Subtract the current closure duration from closed time, to a minimum of zero, when the active closure exceeds the maximum normal blink. The Stage 5 chart still shows its original rolling closure metric. |
| Potential yawning | 15 | Use `clamp(min(Y, YPM) / 3)`, where `Y` is confirmed potential yawns in the window and `YPM` is that count per valid mouth minute. |
| Extended blink behavior | 10 | Use `clamp(max(E / 3, clamp((M − B/2) / (B/2)) × clamp(R / 30)))`. `E` is recent confirmed extended closures excluding an active extended closure already scored above, `M` is the mean duration of recent completed blinks, and `R` is the completed blink rate per valid eye minute. With no completed blinks the duration-rate term is zero once tracking coverage is sufficient. |
| Potential head nods | 10 | Use `clamp(min(N, NPM) / 3)`, where `N` is completed potential nods in the window and `NPM` is that count per valid pose minute. |

The count and rate limits mean one isolated yawn or nod cannot reach the maximum contribution, even in a short window. Active long closure contributes through its current duration and is removed from the overlapping rolling closed time and extended event count. Older closures can still affect both eye channels. The windows, weights and normalization constants are experimental engineering choices.

With 60 valid seconds and default timing, a current 1.2-second closure contributes 21 points. Adjusted rolling closure of 16% contributes 12. Two potential yawns contribute 10. One prior extended closure, a recently completed blink mean of 300 ms and rate of 24/min contribute 3.33. One potential nod contributes 3.33. The full score is 49.67 (Elevated once the state transition completes).

If pose is unavailable for that same observation, the available weight is 90 and the observed subtotal is 46.33. The range is 46.33–56.33 and the full score is unavailable. A zero-weight indicator is disabled and cannot block a full score.

## Assessment states and alerts

The default bands start at 25 (Elevated), 50 (High), and 75 (Critical). Scores below 25 indicate low observed indicators. Escalation requires the target band to persist for 1 second, and recovery requires 3 seconds using a 5-point margin below the current threshold. The state remains at its prior band during a pending transition. Initial escalation displays Collecting data while the first complete score stabilizes. Warm-up, calibration and insufficient tracking have explicit states. Stale snapshots clear the current score, coverage, and combined notification until fresh observations arrive.

The independent EAR caution and warning remain visible during warm-up, calibration of pose, or missing combined evidence. A direct EAR warning takes priority over combined audio. Elevated is visual only. Confirmed High and Critical can initiate one combined notification per eligible episode while the current score also meets the notification band, with a default 30-second source-time cooldown. High can be disabled to notify at Critical only. Combined audio is off by default. When enabled, a combined episode plays one tone sequence through the same playback clip that loops for a direct EAR warning. Direct warnings preempt the combined sequence. Mute, zero volume, Stop, shutdown and invalid combined evidence clear the relevant audio request. Orientation has its own visual indicators.

## Dashboard and completed sessions

Expand **Fatigue assessment** for the score gauge, available indicator weight, partial range, contribution bars and supporting measurements. The panel title shows the current assessment. Choose **Fatigue score** in the chart selector to see the 45-second score history. The chart marks unavailable scores as gaps, preserves breaks flagged by the worker, and clears the trace when the scoring configuration changes. The separate **Head pose** panel retains orientation status, sustained timing, tracking quality, and shows sustained head turns and reliable non-neutral time.

**Settings → Assessment settings…** edits the five weights, evidence window, minimum valid time and coverage, score bands, recovery margin, transition delays, cooldown and combined notifications. The five weights must add to 100. Reset defaults restores the experimental assessment settings. Updates take effect atomically on the next worker observation.

**Last summary** records the time-weighted mean score, maximum observed full score, time spent in each assessment level, insufficient-evidence duration, coverage, dominant contributions, and separate combined and direct EAR notification counts. The mean and dominant contributions use the older reading over intervals bounded by two reliable full scores under one configuration. Level time uses reliable adjacent timestamps with the older level, so unavailable scoring time can still be recorded when the source clock is reliable. Coverage divides full-score interval time by webcam session wall time or analyzed media span. The final active scoring configuration is included, with a marker if assessment settings changed during the session.

## Verification and limitations

The merged Stage 6 baseline passed 156 tests. Stage 7 passes 172 tests and adds deterministic coverage for scoring, overlap, event expiry, state transitions, episode cooldown, stale observations, audio precedence and session time-weighting. All three requested Maven commands passed with Java 25.

The macOS JavaFX smoke test verified compact-window settings validation, score-chart selection, and stale score clearing. A generated MP4 with a public portrait followed by blank frames exercised partial evidence, full scores, tracking loss, and EOF summary with a shortened test window. The summary reported 52.7% full assessment coverage for that fixture. A physical webcam smoke test verified 640 × 480 capture, Stop, cleared assessment, and completed summary. [Stationary acceptance checklist](../testing.md#stage-7-acceptance)

Live physiological accuracy, successful live calibration, and physical speaker and combined-alert acceptance remain unverified. No performance benchmark or accuracy study was conducted.

The score depends on landmark quality, camera pose, continuity and the generic 3D face model. Mirror checks can change orientation without being fatigue evidence. Talking can resemble yawning and ordinary movement can resemble nodding. Short video clips may remain in warm-up under default settings. The chosen weights and thresholds need empirical evaluation.

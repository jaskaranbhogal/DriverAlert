# DriverAlert dashboard

DriverAlert presents the input preview and tracking information beside session metrics, fatigue indicators, and a selectable 45-second analytics chart. The driver status panel uses text and color. Green indicates that no prolonged closure was detected, amber calls out caution, red indicates a prolonged closure warning or a monitoring error, and gray covers idle and unavailable tracking. Warnings leave the webcam preview visible while frames are available.

## Dashboard and settings

The header shows the driver and camera states, with Start, Stop, and Settings controls. The preview preserves the webcam image's aspect ratio. The window opens at 1100 × 670 and supports a compact layout down to 850 × 620. `fxml/dashboard.fxml` defines the controls and card layout. `css/styles.css` defines the surface, text, focus, and status treatments, including compact spacing.

Settings take effect during the current session. They are kept in memory for the lifetime of the window.

| Control | Effect |
| --- | --- |
| Show landmarks | Toggles the existing frame overlay. The face box and tracking remain active. |
| Show analytics chart | Hides or shows the selected EAR, MAR or rolling eye-closure chart. Recent history continues to accumulate while the chart is hidden. |
| Mouth points | Toggles the inner-mouth landmarks. Mouth analysis continues with the overlay hidden. |
| Experimental fatigue settings | Edits mouth thresholds, minimum yawn time, window length, valid duration and coverage. Apply validates both the eye and fatigue settings. |
| Audible warnings | Mutes or unmutes the tone. Visual warnings and warning counts still follow detection. |
| Alarm volume | Adjusts gain on compatible Java Sound mixers. Zero is silent. If the opened mixer has fixed volume, the slider is disabled and the mute control remains available. |

![Idle dashboard in the cloud](screenshots/dashboard-idle.png)

![Camera error with settings open at the compact window size](screenshots/dashboard-camera-error.png)

![Warning and chart rendering from synthetic test snapshots](screenshots/dashboard-warning-fixture.png)

The warning image is an isolated UI fixture with synthetic metrics and no video. The idle and camera-error images come from the running application.

## Snapshot integration and chart

`DashboardController` polls one `MonitoringService` with an `AnimationTimer` on the JavaFX Application Thread. It reads `snapshot.detectionAt(now)` and the camera watchdog even when the published snapshot has not changed. An expired detection clears the displayed EAR and closure and stops the alarm. Completed event counts remain visible while the session runs, including during tracking loss. Stopping, completing a clip, or failing clears the active metrics and chart. A completed summary is kept separately. Duration starts when the service accepts Start and uses a monotonic clock. Processing FPS comes from the service's measurement.

`EarHistory` keeps up to 451 timestamped samples from the last 45 seconds, at most one per 100 ms. It ignores repeated timestamps and records segment breaks at observed tracking loss, at staleness, and after capture-time gaps longer than the configured observation limit. EAR retains its original UI-sampled trace. The MAR and rolling-closure charts also honor worker continuity markers when polling skips a brief loss of measurement. `EarChart` redraws a Canvas at up to 10 Hz and on resize. It uses the published closure threshold and omits the connecting stroke across a segment break.

The monitoring worker continues to own webcam capture and OpenCV objects. JavaFX reads immutable snapshots and reuses its writable image buffer when the frame dimensions match. There is no additional camera pipeline or recording.

## Audible warning

`AlertService` uses a single Java Sound clip. On an effective `DROWSINESS_WARNING`, the worker starts looping an original two-note pulse with a pause. Other detection states, mute, zero volume, Stop, and application close clear the playback request. Repeated frames do not restart a playing clip. On a compatible mixer, volume changes apply to the existing clip.

The audio worker coalesces requests and performs device calls off the JavaFX and monitoring threads. It opens the device on the first enabled warning. If opening fails, it releases any partial resources and keeps audio unavailable for that application run. The settings panel reports the limitation when opened. Application close stops the dashboard timer, closes the alert worker and clip, and requests the monitoring service's existing camera cleanup.

The tone is synthesized in Java as 16-bit PCM. No external sound file or third-party audio license is required.

## Stage 3 verification

Run from the repository root with JDK 25:

```bash
./mvnw clean compile
./mvnw clean test
./mvnw -B clean verify
./mvnw -o -B clean verify
```

The offline command uses the cached dependencies. The baseline at `bfc4aa3` passed 60 tests. Stage 3 adds 28 headless tests for state presentation, session resets, EAR history, stale readings, and alarm transitions using fake playback. The final suite passed all 88 tests with zero failures, errors, or skips, including offline verification.

In the cloud, `./mvnw javafx:run` opened the app on a virtual X display. The UI smoke check exercised the inactive screen, minimum-size layout, settings toggles and slider, camera startup failure, restart and stop, and close. An isolated fixture checked metric rendering, the red warning, and stale clearing on a repeated snapshot. The real startup loaded both verified models and reached the expected webcam-open error. No physical camera or actual speaker output was available for acceptance testing.

## Hardware acceptance on macOS

Run these commands on the Mac used for hardware testing:

```bash
./scripts/download-models.sh
./mvnw -B clean verify
./mvnw javafx:run
```

Perform every physical check while seated and stationary. Grant camera access to the terminal or IDE if macOS requests it.

1. Start monitoring. Check aspect ratio, face box, eye landmarks, live EAR and FPS, and a moving graph. Toggle landmarks and the graph and confirm tracking and session totals continue.
2. Blink normally. Check the blink count and confirm that brief closure stays silent. With an observer, test a sustained closure for amber caution, then a red warning with repeated audio and one additional warning event.
3. While warning, mute and unmute, and vary volume on a compatible mixer. Verify that sound stops on reopening, leaving frame, stopping monitoring, and closing the window. The warning should stay visible when sound is muted.
4. Restart monitoring and check that counts, duration, and graph restart. Close the app while monitoring and confirm the camera indicator turns off. [Detection acceptance details](testing.md#webcam-acceptance)

## Stage 4 controls

The source row selects a webcam or a local clip, controls calibration, and opens the latest completed summary. The original settings and dashboard remain available. Detection settings take effect on Apply, can be reset, and share a validation path with calibration. The threshold display shows the effective close and reopen EAR values and the baseline when automatic mode is active. A closure threshold change clears the previous graph trace. Recorded charts use media time. Settings and metrics scroll together in the right column while the full input preview stays in view. The settings panel shows whether detection edits are pending. Higher sensitivity detects subtler eye closure and may increase false alerts. [Stage 4 controls and verification](stage-4.md)

## Stage 5 controls

Use the chart selector to switch between EAR, MAR and rolling eye closure. MAR shows the active opening threshold. The fatigue panel separates current mouth readings, running session totals, and rolling closure and frequency. The independent coverage figures show how much source time was valid for each metric. After Stop or EOF, the summary includes session-wide measurements from the worker. [Stage 5 controls and semantics](stage-5.md)

## Stage 6 controls

Expand **Head pose** for angles, current orientation, fit quality, session counters, and neutral webcam calibration. Select **Head pose** from the analytics dropdown for the three signed angle traces. **Settings → Head pose settings…** configures the experimental thresholds and projected preview axes. **Last summary** adds coverage, sustained orientations and completed potential nods. [Stage 6 controls and semantics](stage-6.md)

## Stage 7 controls

Expand **Fatigue assessment** to see the experimental score, evidence coverage, per-indicator bars, and current explanations. When an enabled channel is unavailable, the gauge is hidden and the panel shows the possible score range. Choose **Fatigue score** from the chart selector. **Settings → Assessment settings…** edits weights, coverage, transition delays and optional combined audio. Existing volume and mute controls apply to both sound types. The driver warning remains in the status banner, and orientation remains in **Head pose**. [Stage 7 dashboard and session semantics](stage-7.md)

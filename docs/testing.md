# Automated and hardware testing

## Automated checks

Run from the repository root with JDK 25.

```bash
./mvnw clean compile
./mvnw clean test
./mvnw -B clean verify
```

The automated suite runs without a webcam, graphical desktop, or downloaded models. The advanced tests cover fallback, model integrity, crop and box mapping, gaze calibration, sustained evidence, stale sampling, alert priorities and schema migration. Use the [native and stationary acceptance procedures](distraction-evaluation.md) for model and hardware checks. EAR tests use known coordinates, and detector tests supply monotonic timestamps directly to cover exact durations, hysteresis, blink counting, warning deduplication, invalid measurements, gaps, and resets. Service tests exercise snapshot delivery, stale detection, missing models, and lifecycle behavior. GitHub Actions runs Maven verify on feature pushes and pull requests to main.

## Webcam acceptance

Stay seated and stationary for every check. Use even lighting and put one face in front of the camera.

1. Run `./scripts/download-models.sh` and `./mvnw javafx:run`. On macOS, allow Camera access for the terminal or IDE under **System Settings → Privacy & Security → Camera** if prompted. Click **Start** again after granting access.
2. Check that the Dashboard preview moves and the live indicators update. Open **Analytics** and check the left, right and average EAR. Check that EAR drops when the eyes close.
3. Blink normally a few times. Confirm that the Analytics blink count increases once on reopening and leave the warning count at zero. Very brief or poorly sampled blinks can be missed.
4. Close both eyes for a little over two seconds. Have an observer watch for **Eyes closed**, **Eye closure caution** around one second, and **Drowsiness warning** around two seconds. Open your eyes and check that the state returns to **Monitoring**, closure duration clears, and warning count has increased by one. A longer closure should leave the counter at one for that episode.
5. Move out of frame and return. Check that **Eye tracking unavailable** clears EAR and current closure, then usable tracking returns. Try leaving the frame partway through a closure and check that reacquisition starts a fresh episode.
6. Click **Stop** and confirm that the preview and session totals clear. Start again and verify that monitoring resumes, the counters start at zero, and the interface stays responsive. Close the window and verify that the camera is released.

Default thresholds can vary in their effectiveness by person and camera conditions. Keep the face in a frontal pose and watch processing FPS in **Analytics → Tracking diagnostics** during validation. A frame gap above 250 ms interrupts the episode. Report whether the state changes were observed on live video, verified from timed test samples, or unavailable because of the camera or tracking conditions.

## Stage 4 acceptance

Run the webcam steps above while seated and stationary. The packaged decoder can also be tested offline using a consented local MP4.

1. Start the webcam and open **Settings → Calibration → Eyes**. Check tracking quality, progress, nominal five-second completion, baseline, and thresholds. At zero sensitivity, compare the thresholds with 70% and 80% of the baseline. Confirm that calibration produces no alert.
2. Cancel a repeat attempt, then try again while facing away until it fails. Check that previous thresholds remain active. Repeat with reliable tracking and check that the baseline can change.
3. Use Settings to apply invalid thresholds and confirm an error. Then apply Manual thresholds, change sensitivity and durations, verify the graph threshold and the next closure episode, and reset detection defaults. Check the existing graph, overlay, and audio controls.
4. After Stop, read the summary and restart. Confirm that active counts restart and the preceding summary remains accessible. Use the hardware checklist to verify actual speaker output and alert clearing. [Dashboard hardware acceptance](dashboard.md#hardware-acceptance-on-macos)
5. Open a local clip, play it through EOF, and confirm preview, recorded-source labeling, summary, and Replay. Try stopping partway through a replay, switching to Webcam, and opening an invalid file. Use a known timed closure clip for media-time checks.
6. Verify cleanup by closing the app while streaming and releasing playback before trying another source. Test the smallest supported dashboard window with Settings and a summary open.

## Stage 5 acceptance

1. Start a stationary webcam session or open a consented, well-lit frontal recording. Toggle **Settings → Show lip contours**. Select **Mouth aspect ratio** and confirm the MAR trace and opening threshold. Select **Rolling eye closure** to inspect the percent scale.
2. Observe the coverage and warm-up. With defaults, verify the rolling metrics appear after 10 valid seconds when coverage reaches 70%. Briefly leave the frame and verify current MAR and opening duration clear, the chart traces break, and coverage falls. Check dark or blank footage for unavailable values and zero event counts.
3. Briefly open the mouth, then hold a wide opening for longer than 1.5 seconds. Verify that a possible yawn appears while opening, and that the count increases once after reliable closure. Repeat with a short occlusion and a long absence, and check that missing time never advances the timer. Verify the EAR warning and audio independently.
4. Exercise short blinks and an extended closure. Check blink rate, average blink duration, and existing warning behavior with an observer. Verify calibration suppresses event generation and restarts the eye window. Confirm invalid MAR thresholds are rejected and valid threshold and coverage changes take effect.
5. Stop the webcam or play the recording through EOF. Open **History → Last summary**, check independent coverages, duration statistics, counts, and the session-wide eye-closure percentage. Start or replay and confirm fresh active totals and retention of the previous completed summary until the next completion.

The deterministic tests cover irregular observation timing, interval clipping, tracking loss, settings and calibration resets, independent landmark geometry, and worker-to-dashboard data. Use the [Stage 5 verification notes](stages/stage-5.md#verification-and-limitations) to distinguish what ran from outstanding hardware tests.

## Stage 6 acceptance

1. Run `./mvnw javafx:run` while seated and stationary. Start the webcam, expand **Analytics → Head pose**, and check the relative angles. Enable diagnostic mode before starting to see fit error. In **Settings → Advanced detection → Head pose settings…**, turn on the axes and select the **Head pose** chart. Confirm the axes stay attached to the nose as the preview resizes.
2. Under **Settings → Calibration → Head pose**, choose **Calibrate** and hold still facing forward. Check progress and that successful calibration moves the three angle readings near zero. Cancel a retry, then try one with unstable tracking. Check that the prior baseline remains active. Reset the neutral pose and independently exercise EAR calibration.
3. Briefly turn left and right, then sustain each turn for more than two seconds where tracking permits. Check the direction labels, recovery, and event counts. Make a small motion and then a pronounced down-and-return nod within 2.5 seconds. Verify only the completed potential nod increases its count. Leave the view during another motion and verify an interrupted movement cannot count.
4. Check that the projected axes, current pose and chart traces clear or break when tracking is lost. Check that a pose-only setting change leaves the EAR warning path usable and that ordinary orientation and nod events are silent.
5. Stop and read the pose analytics in **History → Last summary**. Replay a consented or generated local recording with a face and tracking loss. Verify preview, axes, media-time history, the EOF summary, and fresh active counters on Replay. Close the app while streaming to check cleanup. [Stage 6 verification notes](stages/stage-6.md#verification-and-limitations)

## Stage 7 acceptance

1. Start the webcam while seated and stationary, or select a consented recording. Open **Analytics → Assessment details** and select **Fatigue score** in the chart menu. With defaults, check the warm-up and wait for at least 10 seconds of valid tracking with 70% coverage on every required channel.
2. Compare the contribution bars and supporting measurements to the [worked examples](stages/stage-7.md#exact-scoring). Move out of view and verify the live score clears and the chart trace breaks. Use a recording or synthetic test to check that valid eye evidence can persist when only mouth or pose tracking is unavailable.
3. While stationary and with an observer, check that a prolonged eye closure triggers the established EAR warning during warm-up or partial evidence. For combined notification transitions, use the deterministic tests or a consented recording. If testing combined audio, enable it explicitly, exercise mute and volume, and check that direct EAR audio takes priority.
4. Change weights or window settings, verify invalid weights are rejected, and confirm the score trace restarts after an accepted edit. Check that either calibration suppresses combined scoring. Stop or finish the clip and inspect mean, maximum, coverage, time by state, and the separate warning counts. Replay to check fresh live state. [Stage 7 limitations](stages/stage-7.md#verification-and-limitations)

## Stages 8–10 verification

The final local Maven suite passed 186 tests with zero failures, errors, or skips. Run `./mvnw clean compile`, `./mvnw clean test`, `./mvnw -B clean verify`, and `./mvnw -o -B verify` after dependencies are cached. These exercise existing detection and lifecycle behavior, versioned history validation and restart, atomic failures, timestamped events, retention, missing data, CSV/JSON output and matching and benchmark arithmetic.

The opt-in graphical test covers the compact layout, generated video through EOF, switching tabs while capture continues, explicit saving, timeline and chart selection, replay, Stop and JavaFX shutdown. On a graphical desktop, run

```bash
./scripts/evaluate.sh benchmark-fixture synthetic target/fixtures 20
./scripts/smoke-gui.sh target/fixtures/synthetic-640.mp4 target/gui-smoke
```

The test uses a fresh directory per run and saves application-only screenshots of its synthetic session. GitHub CI runs this check on a virtual display. On the managed Mac, both the Maven and packaged launch attempts hit an unavailable graphical desktop. The packaged Java runtime completed the generated clip in headless mode. [Benchmark results](benchmark-results.md) · [Packaging verification](packaging.md)

### Stationary physical acceptance still pending

| Check | What to observe |
| --- | --- |
| Permission and capture | Grant permission to the appropriate bundle or terminal. Start, stop, restart and close while connected. Confirm the indicator turns off after release. |
| EAR and neutral calibration | Face forward in even light. Verify successful EAR and stable neutral calibration at the supported minimum and at a lower frame rate. Confirm the feedback for an attempt with insufficient samples or valid coverage. |
| Natural behavior | Observe natural blinks, seated closure through caution and warning, a possible yawn, head turns and a controlled potential nod. Verify the output reflects the actual observations. |
| Audio | Confirm a physical speaker plays the direct alert and separately the opt-in combined tone. Verify direct EAR priority, mute, volume and Stop. |
| Low FPS and interruption | Briefly step out of view and recover. Confirm the preview and warning expire appropriately, metrics show gaps and the history captures transitions. |
| Sustained operation | Monitor for a longer stationary session, review host memory and frame time, then release the source and replay the same video. Observe file and device cleanup. |
| Desktop interaction | Verify minimum-size layout on macOS, file chooser cancel/retry, export destination errors, destructive confirmations, keyboard focus and Finder launch. |

## Stages 11–12 verification

`./mvnw clean compile`, `./mvnw clean test`, `./mvnw -B clean verify`, and `./mvnw -o -B verify` passed on Apple Silicon. The suite ran 202 tests with zero failures, errors, or skips. The compact JavaFX smoke passed playback through EOF, explicit save, history, charts, replay, and Stop on a graphical desktop. The packaged macOS app's bundled runtime separately ran both face providers, a positive phone fixture, and the annotation CLI.

See the [provider benchmark](vision-provider-comparison.md) for measured inference times and the [distraction acceptance checks](distraction-evaluation.md) for the generated evaluation and pending physical checks.

## Stage 13 hardware checks

- On a consented, stationary webcam, verify **Vision · YuNet / Face Mesh** with the installed models. Repeat with **Haar/LBF** explicitly selected to check the fallback measurement and profile.
- Turn left/right and look up/down, tilt, move nearer and farther, then repeat with glasses or dimmer indoor light. Cover one eye while keeping the mouth visible and observe bilateral EAR becoming unavailable while usable mouth geometry and pose continue.
- Run resting, normal and wide mouth calibration under **Settings**. Toggle between automatic and manual thresholds, exercise the three captures again after a canceled attempt and confirm eye calibration still works.
- Read aloud, smile, laugh, briefly open the mouth and simulate several wide yawns. Mark the frames independently and report the output using the Stage 13 annotation command. Check short occlusion, face exit and return, two faces, video playback, stop and source change. Compare actual sustained camera FPS with the synthetic processing benchmark. [Stage 13 recording protocol](evaluation.md#stage-13-facial-tracking)

## Stages 16 and 17 acceptance

The guide and persistence tests use synthetic measurements and isolated temporary data directories. The recorded GUI smoke confirms calibration controls stay in the four-section layout and capture is unavailable during playback. Use the [Stage 17 results](stages/stage-17.md) for the recorded and native checks and the following procedure for physical acceptance.

1. Start a stationary webcam under **Auto** with the modern models installed. Open **Calibrate…** on Dashboard. Confirm the preview keeps moving, instructions and progress update, and warning audio stays quiet while capturing the four measurements. Check the final summary and confirm monitoring resumes.
2. Recalibrate separately in Settings. Cover the relevant feature or move out of view until the attempt fails. Retry in even light, then repeat using **Skip** and **Cancel calibration**. Verify previous accepted measurements survive. Repeat canceling immediately before capture and while capturing.
3. Quit and relaunch in the same user data directory. Start the webcam and check that the saved measurements are active. Stop, select **Haar/LBF**, and start again. Confirm modern values do not follow the provider change and gaze shows as unavailable. Save legacy values and verify each provider gets its own profile.
4. Reset one measurement and verify the others remain. Reset all, relaunch, and confirm webcam monitoring uses defaults or explicitly selected manual settings. Use a separate app-data test directory when exercising corrupt-file recovery.
5. With an observer, check sustained eye closure, blinks, brief and sustained mouth openings, seated head turns and nods, changes in gaze, and a handheld phone. Repeat under typical changes in light and with glasses. Confirm audio output, mute, and clearing on Stop or loss of tracking. Check live charts, session save, history, and CSV, JSON and HTML exports.
6. Play a consented recording through EOF, then replay it and switch to the webcam. Stop or close the app during capture and confirm the physical camera and playback resources release. For longer sessions, record host memory, sustained webcam delivery rate, and frame reacquisition after occlusion and return.

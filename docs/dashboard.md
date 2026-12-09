# DriverAlert interface

| Section | What you can do |
| --- | --- |
| **Dashboard** | Start or stop monitoring, select the webcam or a recording, and see the preview with facial landmarks. The status banner and Eyes, Mouth and Head orientation indicators use plain-language states. Choose **Calibrate…** to open the guided workflow during a webcam session. The session panel shows potential yawns, confirmed inattention warning events and elapsed time. |
| **Analytics** | Inspect EAR, MAR, PERCLOS, blink metrics, fatigue assessment, gaze and head pose. The live graph also offers distraction score and phone confidence. Choose a signal to see its last 15 seconds. |
| **History** | Open **Last summary** after stopping or reaching the end of a recording. Save sessions locally, inspect historical traces and event timelines, compare sessions, and export CSV, JSON or HTML reports. |
| **Settings** | Choose the camera source and overlays, adjust warning audio, and recalibrate or reset eyes, mouth, head pose or gaze individually. Open **Vision and distraction…** to change providers and model options. **Advanced detection** contains the numerical thresholds, sensitivity, pose and fatigue settings. |

The dashboard fits the 850 × 620 minimum desktop window without scrolling and keeps the preview proportional. Green indicates normal observations, amber indicates caution, red highlights warnings, and gray indicates unavailable tracking or inactive monitoring. An unavailable eye, mouth, or head reading clears that indicator independently. Potential yawns are counted after a qualifying opening closes. The inattention counter uses the existing confirmed distraction warning count and avoids adding overlapping gaze and orientation events.

## Diagnostics and alerts

While stopped, turn on **Settings → Diagnostic mode** to see model details, frame rate, landmark count, fit quality, confidence and rejection reasons in **Analytics**. The crop outline appears in the preview when the modern provider has a crop. Settings applies diagnostic mode with the next session.

Monitoring, history and alert playback continue when switching sections. The dashboard applies the camera watchdog to the current snapshot. An expired observation clears live readings and stops its audible warning. During a session, completed event counts remain visible through tracking loss. Opening a completed summary is an explicit action in History.

Audible warnings and volume control the existing Java Sound alert. A fixed-volume device disables the slider. The mute control remains available. When suitable eye, pose, mouth or gaze measurements are unavailable, the corresponding analytics show a gap or an unavailable value.

## Hardware acceptance on macOS

Use a stationary setup and install the pinned models before checking the webcam.

1. Start the webcam from **Dashboard**. Confirm that the preview moves, preserves aspect ratio and displays the overlay. Toggle landmarks in **Settings** and confirm the preview continues.
2. Move out of view and return. Check that unavailable observations turn gray and recover when one face is visible.
3. With an observer, check sustained eye closure for amber caution, a red warning and audio if enabled. Reopening the eyes, leaving the frame, stopping or closing the app should clear the alarm.
4. Switch sections while monitoring. Confirm the preview resumes on **Dashboard**, the camera releases after **Stop**, and **Last summary** becomes available in **History**.
5. Repeat with a consented recording. Verify the graph and timeline reflect recorded observations, and check that **Replay** starts a fresh session. [Webcam acceptance](testing.md#webcam-acceptance)

## Verification

`./mvnw -B clean verify` runs the full suite, including tests for stale and partial tracking, yawn presentation and warning precedence. The JavaFX smoke test uses a local recorded fixture to check the four sections, compact and larger layouts, the diagnostic toggle, charts, settings, history, replay, source failures and stop. [GUI smoke test instructions](testing.md) · [Historical Stage 3 screenshots](screenshots/)

[Guided calibration and profile controls](stages/stage-16.md)

# Stage 16 · Guided calibration

Start a stationary webcam session and select **Calibrate…** in Dashboard or Settings. Follow the prompts with one face in view and even lighting. The wizard shows the live preview, capture progress, and whether the current measurement has usable tracking.

| Measurement | Capture | Acceptance |
| --- | --- | --- |
| Eyes (EAR) | Keep both eyes naturally open and face the camera for five seconds. | The existing EAR collector checks bilateral measurements, rejects outliers, and requires at least 20 accepted samples and three seconds of usable coverage. |
| Mouth (MAR) | Select **Capture** with lips relaxed and closed, with a comfortable opening, and with a comfortably wide opening. | Each capture needs eight samples spanning at least 750 ms. Unreliable samples restart the current capture. A capture has up to eight seconds to finish. Overlapping mouth positions fail the step. |
| Neutral head pose | Face forward and hold your head still for five seconds. | The existing pose collector checks fit error, sample count, angles, and stable coverage before accepting a neutral pose. |
| Forward gaze | Hold your head still and look at the camera for two seconds. | The existing iris collector checks sample count, coverage, and stability. Haar/LBF has no iris measurements, so the wizard marks this step unavailable. |

Choose **Retry** after a failed capture, **Skip** to advance, or **Cancel calibration** to resume monitoring. The summary shows which measurements were accepted, skipped, or unavailable in this run. Each accepted measurement takes effect and is queued for saving immediately. A failed attempt, a skipped step, or an unfinished capture leaves the previous value in place. Canceling also keeps steps already accepted in that run.

**Settings → Calibration** offers the same flow for one measurement, a reset for each measurement, and **Reset all calibrations**. Individual resets target the active provider, or the selected provider while stopped. With Auto selected, the active provider is confirmed once the webcam starts. A global reset clears both providers. Advanced detection retains the manual thresholds, EAR sensitivity and pose settings. EAR and MAR can use manual settings for the current application run.

## Local profile format

`calibrations.json` lives in the [per-user DriverAlert data directory](stage-8.md), beside the session history. Set `-Ddriveralert.dataDir=/path` or `DRIVERALERT_DATA_DIR` to use a separate test directory. The file contains `schemaVersion: 1` and a `profiles` array with at most one entry for each provider.

Each entry stores the provider identifier, model version, and up to four separately timestamped measurements. The timestamps are UTC instants. EAR stores a baseline, MAR stores the closing, opening and wide thresholds, pose stores the neutral pitch, yaw and roll, and gaze stores the neutral iris offsets. Fields without values are null. The file contains derived scalar values and no images, recordings, or raw landmarks.

DriverAlert loads the file on startup. A profile applies when the running webcam provider and verified facial model version match. Missing or mismatched profiles use the configured defaults or manual settings. A corrupt, oversized or unsupported file falls back to uncalibrated operation and reports the read problem in Settings. Recorded playback uses its selected detection settings without applying saved webcam baselines. Explicit evaluation configurations remain available to the CLI. History keeps its existing schema and records the effective settings used in each session.

A dedicated background writer saves whole profile snapshots in submission order. It stages each write in the data directory and atomically replaces the previous file. Successful calibration remains usable for the running application if a write fails. Settings reports the failure, and the last successfully written file is available on the next launch. The file is designed for a single application instance per data directory.

## Monitoring and verification

The wizard reuses `CalibrationService`, `MouthCalibration`, `HeadPoseCalibration`, and `GazeTracker`. Capture and inference continue on the existing monitoring worker. The analysis pipeline breaks event continuity and withholds eye, mouth, pose, gaze, and phone observations while calibration is active. Completed counters stay visible. Monitoring resumes with fresh temporal evidence after finishing or canceling. JavaFX updates the dialog and preview from published state, and file writes run independently of both JavaFX and capture.

[Automated and native results](stage-17.md) · [Stationary acceptance procedure](../testing.md#stages-16-and-17-acceptance)

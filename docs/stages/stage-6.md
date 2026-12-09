# Stage 6 · 3D head pose and orientation

DriverAlert estimates head orientation from the landmarks already fitted for eye and mouth monitoring. It displays sustained orientations as potential distraction indicators and detects completed downward-and-return movements as potential nods. Head orientation measures the face's approximate direction. Gaze concerns eye direction, attention concerns where someone is mentally engaged, and fatigue can involve many behaviors. An ordinary mirror or instrument check can produce the same orientation as a prolonged turn. Use the research prototype while seated and stationary.

## Pose geometry and error

Perspective-n-Point estimates a rotation and translation that project a known 3D configuration onto its observed 2D points. DriverAlert calls the pinned JavaCV OpenCV 4.11 bindings for `solvePnP` with `SOLVEPNP_SQPNP`, `Rodrigues`, and `projectPoints`. The worker reuses the same face detection and LBF fit for all indicators. [OpenCV PnP](https://docs.opencv.org/4.11.0/d5/d1f/calib3d_solvePnP.html) · [OpenCV camera calibration and reconstruction](https://docs.opencv.org/4.11.0/d9/d0c/group__calib3d.html)

| LBF index | Landmark | Model (X, Y, Z) |
| --- | --- | --- |
| 30 | Nose tip | (0, 0, 0) |
| 8 | Chin | (0, 65, 15) |
| 36 | Subject's right outer eye corner | (−45, −35, 25) |
| 45 | Subject's left outer eye corner | (45, −35, 25) |
| 48 | Subject's right mouth corner | (−30, 28, 20) |
| 54 | Subject's left mouth corner | (30, 28, 20) |

Model distances are arbitrary consistent units. At zero rotation, +X points to the right of the unmirrored image, +Y points down, and +Z points toward the back of the head, away from the camera. The modeled forward-facing direction is −Z. The projection uses a pinhole camera, zero skew, equal focal lengths of `max(width, height)` pixels, the image midpoint `((width − 1)/2, (height − 1)/2)`, and five zero distortion coefficients. These approximations and the generic geometry limit physical angle accuracy.

Rodrigues converts the rotation vector to a matrix. The Euler decomposition is `Rz(roll) Ry(yaw) Rx(pitch)`, with the rightmost rotation applied first. Positive pitch points the face downward. Positive yaw points it toward the subject's right (image left), and negative yaw points left. Positive roll rotates clockwise in the unmirrored image. Estimates near extreme pitch or yaw (80° from the model's neutral) are rejected.

Pose requires all six points, adequate spread, an eye span of at least 24 pixels and 4.5% of the shorter frame dimension, finite results, and positive camera-space depth. Fit error is the RMS pixel distance between observed and reprojected points divided by the distance between outer eye corners. The default upper limit is 8% of eye span. A low error indicates agreement with the assumed model and camera. Valid EAR or MAR can still be published when pose is unavailable.

## Smoothing, calibration and events

Each angle follows the shortest angular arc with an exponential moving average. The new measurement receives weight `1 − exp(−Δt / τ)`, using source time and a default time constant of 80 ms. A zero time constant disables smoothing. Invalid estimates, duplicate or reversed timestamps, and gaps beyond the shared observation limit reset the filter and pending events. Normalized video presentation timestamps drive video measurements, and monotonic capture timestamps drive webcam measurements. Raw angles remain in the snapshot and are available in a tooltip over the angle cards.

**Calibrate neutral** collects approximately five seconds of accepted webcam poses while the subject faces forward. It samples no faster than once every 25 ms. The per-axis median is calculated after unwrapping around a reference sample. An initial median rejects samples more than 5° away on any axis. Success requires at least 20 accepted samples, at least 75% of the candidates in the stable range, and at least three seconds of contiguous accepted intervals in aggregate. Invalid, rejected and excessive-gap intervals do not contribute. The final median supplies the session's neutral angles. Relative readings express the measured rotation in the calibrated neutral head’s coordinate frame. This reduces coupling between pitch, yaw and roll when the webcam is angled. Failed or canceled retries retain the previous neutral. **Reset neutral** restores the model's zero reference. A new session starts with the model's zero reference. Eye calibration remains independent. Neutral pose calibration suspends orientation and nod events.

| Experimental setting | Default |
| --- | --- |
| Left or right turn | Relative yaw magnitude ≥ 25° |
| Down or up | Relative pitch magnitude ≥ 20° |
| Side tilt | Relative roll magnitude ≥ 25° |
| Sustained orientation | 2,000 ms |
| Orientation recovery | 75% of the active angle threshold |
| Potential nod | Downward excursion ≥ 15° and recovery within 8° |
| Minimum pronounced nod excursion | 100 ms estimated from threshold crossings, with at least two samples at or above the threshold |
| Maximum nod excursion episode | 2,500 ms from first departure beyond the recovery band |

Orientation starts when a threshold is crossed. If several axes qualify, the strongest normalized deviation takes priority and yaw breaks ties. An active direction holds to its recovery threshold. A reliable orientation counts once on reaching the sustained duration. A transition or break starts a fresh episode. Missing pose changes the indicator to unavailable.

A nod begins from a reliably observed near-neutral pitch with yaw and roll inside their recovery bands. The head must move down, remain above the excursion threshold for the configured minimum, and return within the recovery band before the maximum time. Tracking loss, a strong turn or tilt, or an expired episode discards the candidate. The completed event retains elapsed duration and peak relative pitch. Sustained orientation and potential nods remain independent of EAR warning and audio decisions.

## Dashboard and session summary

Expand **Head pose** for relative pitch, yaw and roll, current orientation, fit error, sustained duration, counters, and neutral calibration. A sustained orientation also appears in the panel title. Open **Settings → Head pose settings…** to configure thresholds, timing, smoothing, the fit-error limit, and projected axes. The axis origin is the nose tip. X is red, Y green, and Z blue. Projection and landmark coordinates use the same preview fit, with an image reflection also applied to the axes if the preview is mirrored. Unavailable and stale measurements clear the axes. Select **Head pose** in the chart menu for signed pitch, yaw and roll traces over up to 45 seconds. Worker continuity markers preserve breaks even when UI polling skips an invalid reading.

**Last summary** includes completed potential nods, all sustained orientations, sustained turns by side, longest reliably observed sustained orientation, peak absolute relative angles, valid pose duration and coverage, and non-neutral duration and percentage. Valid pose coverage includes time with reliable geometry during calibration. Non-neutral percentage uses only reliably classified time from adjacent observations, excluding calibration. The summary uses webcam session wall time or analyzed video span for the coverage denominator. Durations and percentages without a usable denominator display as unavailable. A recording's estimated presentation time is available for chart position, with suspect intervals excluded from event timing.

## Verification and limitations

The merged Stage 5 baseline passed 135 tests. Stage 6 passed 156 tests with zero failures, errors, or skips. `./mvnw clean compile`, `./mvnw clean test`, and `./mvnw -B clean verify` succeeded with Java 25. Stage 6 adds native synthetic-projection tests for frontal, combined and signed angles, multiple frame dimensions, unavailable geometry, and reprojection residuals. Pure Java tests exercise calibration and smoothing, left and right event counting, nod completion and interruption, stale snapshots, charts, and time-based summary coverage.

On Apple Silicon macOS, the JavaFX smoke test checked settings validation at the compact window size and selected the head pose chart. A generated MP4 showed native pose and projected axes over a NASA portrait, followed by blank frames to verify that the axes clear. With the test's fit limit set to 12%, the EOF summary reported a 2.96-second media span and 66.2% pose coverage. The webcam test captured a 640 × 480 preview, started and canceled neutral calibration, stopped capture, and produced a completed webcam summary. The portrait fixture and generated clip stayed outside the repository. [NASA portrait source](https://www.nasa.gov/former-astronaut-eileen-collins/)

Successful live neutral calibration, natural head turns and nods with an observer, and physical speaker acceptance remain outstanding. No performance benchmark or physical pose accuracy study was conducted.

After a missed detection following one detected face, the same frontal Haar cascade retries intermediate face scales. It still requires a current frame detection and can lose the face during large turns or occlusion. The preview status distinguishes missing or multiple faces, unavailable landmarks, unavailable pose solves, and rejected fits. Approximate focal length, glasses, lighting, head position, camera angle and individual facial geometry can change the estimates. Brief motions can be missed at low frame rates. Head pose and motion are experimental observations. Perform physical checks only while stationary. [Stage 6 acceptance checklist](../testing.md#stage-6-acceptance)

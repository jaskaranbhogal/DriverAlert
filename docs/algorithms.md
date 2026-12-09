# Eye, mouth and head pose detection

DriverAlert computes a dimensionless Eye Aspect Ratio (EAR) from each eye's six LBF landmark points. It uses the subject's right eye at zero-based indices 36–41 and left eye at 42–47. Each contour is ordered from one corner, across two upper lid points, to the opposite corner, then back along the lower lid.

```text
d(A, B) = hypot(A.x - B.x, A.y - B.y)
EAR = (d(P2, P6) + d(P3, P5)) / (2 × d(P1, P4))
average EAR = (left EAR + right EAR) / 2
```

The two lid distances generally decrease as an eye closes. Dividing by eye width makes the ratio invariant to uniform scaling, and distances are unchanged by translation. The calculator uses double precision. It rejects missing points, incorrect point counts, non-finite coordinates or results, and widths below 1e-6 coordinate units. The vision pipeline additionally requires a 68-point fit, in-frame eye contours, and at least one pixel of width in each eye. Both eyes must produce a valid ratio to classify the frame. A valid ratio of zero can describe a fully closed eye. [Tereza Soukupová and Jan Čech, *Real-Time Eye Blink Detection Using Facial Landmarks* (2016), §2.1](https://vision.fe.uni-lj.si/cvww2016/proceedings/papers/05.pdf)

## Defaults

| Setting | Default |
| --- | --- |
| Close threshold | Average EAR below 0.20 |
| Reopen threshold | Average EAR at or above 0.23 |
| Normal blink | 60–500 ms inclusive |
| Caution | At least 1,000 ms of continuously observed closure |
| Warning | At least 2,000 ms of continuously observed closure |
| Maximum observation gap | 250 ms inclusive |

Thresholds are experimental engineering defaults with no medical validation. Glare, glasses, lighting, pose, low frame rates, or inaccurate landmarks can alter classification. The prototype estimates observed eye closure and should be tested only while seated and stationary.

## Classification and timing

1. With no prior valid state, classify below the close threshold as closed and values at or above it as open. After classification, values in the hysteresis band preserve the previous valid state.
2. Start timing at the first classified closed observation. Report `EYES_CLOSED`, `CAUTION`, or `DROWSINESS_WARNING` according to elapsed time at each subsequent closed observation. Check warning first so a valid observation can cross both boundaries in one step. Count one warning when a closure first reaches the warning state.
3. Reopening clears the closure timer and returns to `MONITORING`. Count one blink only if the closure followed an observed open state and ended within the inclusive normal blink interval. A closed first frame may start a closure timer, and that episode is ineligible for a blink.
4. Missing or invalid tracking cancels an unfinished blink, clears the closure timer, and publishes `TRACKING_LOST`. If a gap exceeds the configured maximum during a valid run, publish `TRACKING_LOST` on that frame. Its valid input can establish the fresh baseline and seed a new closure timer for the next observation. Duplicate or backward timestamps invalidate the affected observation and discard the previous time baseline.
5. Compare elapsed time using webcam capture or recorded media timestamps in nanoseconds. Display closure duration in whole milliseconds. A gap or tracking failure clears current timing and keeps completed session totals. Start and Stop reset totals.

The dashboard can suppress an aged measurement between frames using the same observation gap. The Stage 1 camera preview watchdog uses its own deadline. See [Monitoring contract](monitoring-contract.md) for how to read the two timeouts independently.

## Calibration and live configuration

During a webcam calibration attempt, collection replaces ordinary closure classification. The worker filters candidates over a five-second window and uses a median baseline. Personalized base thresholds are 70% and 80% of the accepted baseline. A threshold or duration update starts a fresh observation interval and retains completed session events. [Calibration filters and coverage requirements](stages/stage-4.md#calibration-and-settings)

## Stage 5 fatigue analytics

The worker reuses the EAR classifier state to accumulate rolling closed and valid time. Only intervals bounded by adjacent reliable observations qualify. The older observation determines the interval state and the rolling boundary clips partial intervals. The default 60-second window requires 10 valid seconds and 70% coverage. Blink frequency counts completed blinks per valid eye minute. Extended closures exceed the configured maximum normal blink duration. MAR uses the average of distances 61–67, 62–66 and 63–65 divided by the mouth width between 60 and 64. Potential yawns use independent MAR hysteresis with defaults of 0.45, 0.35, and 1,500 ms observed opening. [Stage 5 formulas and timing](stages/stage-5.md)

## Stage 6 head pose and orientation

Six 2D-to-3D correspondences feed OpenCV's SQPnP solver. Rodrigues provides the rotation matrix for a Z–Y–X Euler decomposition. Normalized reprojection error gates each pose, and variable-time shortest-arc smoothing feeds the orientation and nod detectors. Positive pitch points downward, positive yaw turns the subject to their right, and positive roll rotates clockwise in unmirrored preview coordinates. [Stage 6 coordinate model and algorithms](stages/stage-6.md)

## Stage 7 combined assessment

Five normalized contributions use maximum weights of 35 for sustained closure, 30 for rolling closure, 15 for yawning, 10 for extended blink behavior and 10 for completed potential nods. The pure Java engine clips source-time intervals at the configured rolling boundary and uses separate channel coverage. A partial assessment exposes observed points and the maximum including unresolved weights. [Stage 7 formulas and worked examples](stages/stage-7.md)

## Stages 11 and 12 vision and distraction

The modern face provider maps Face Mesh V2 geometry into the existing EAR, MAR and pose feature contracts. Approximate gaze derives from roll-aligned iris offsets with an optional neutral baseline. YOLOX-Nano phone detections use source-time sampling and can add points only when sustained and supported by gaze or orientation. [Feature mapping](stages/stage-11.md) · [Distraction formulas](stages/stage-12.md)

# Stage 12 · Experimental distraction indicators

The distraction application path uses the existing capture and vision worker. Its score is independent of fatigue, and source-time durations apply to webcams and replays. Use the prototype only while seated and stationary.

## Gaze

Face Mesh iris centers 468 and 473 are measured relative to the eye corners and lid midpoints. The eye-corner axis removes image-plane roll, and both axes are normalized by each eye width. The two offsets are averaged only when both eyes are open, their width is at least eight pixels, and their normalized measurements agree within 0.22. Valid moderate pose adds a small linear correction using relative yaw and pitch. The correction is +0.002 eye widths per yaw degree horizontally and −0.001 per pitch degree vertically. A 100 ms EMA smooths the corrected offsets. Missing or irregular observations reset current gaze.

On a modern webcam session, expand **Distraction indicators** and click **Calibrate gaze** while facing forward. The worker collects two seconds, requires at least ten samples and 1.2 seconds of adjacent valid coverage, and accepts a median if at least 80% of samples lie within 0.07 eye widths. Failure retains the previous baseline. Cancel or reset from the same panel. Gaze displays unavailable while collecting. Default horizontal and vertical thresholds are 0.14 and 0.085 eye widths. The existing direction persists until its component clears 70% of the threshold. Horizontal signs refer to the subject in an unmirrored preview. These are approximate direction categories. Eye anatomy, occlusion, glasses, and camera pose can affect the result.

## Phone inference and events

YOLOX-Nano 0.1.1rc0 runs in ONNX Runtime Java. A 416 × 416 input uses BGR float pixels in [0, 255] with aspect-preserving top-left padding of value 114. Decode the 3,549 predictions on strides 8, 16 and 32. Cell phone is COCO class index 67. Objectness × class confidence must meet the configured threshold and phone must be the strongest class. Decode offsets and exponential dimensions, invert resize, clip to the frame, and suppress overlaps above 0.45 intersection over union. The panel reports a visible phone, sustained phone presence, or possible phone-related distraction. [YOLOX release and inference reference](https://github.com/Megvii-BaseDetection/YOLOX/tree/0.1.1rc0)

Phone sampling defaults to 350 ms of source time. The same worker runs it synchronously so results have no asynchronous path across Stop, EOF, Replay or a source switch. Results are reused only inside the next sample interval, and an invalid timestamp or excessive source gap invalidates the cache. Only a fresh positive result can confirm sustained presence. A failed or missing object model leaves gaze and pose processing available.

## Timing and score

Defaults are 1,800 ms gaze away, 1,300 ms downward gaze, 2,000 ms head orientation and 1,000 ms phone presence. Each observation channel has independent continuity. A reliable 250 ms recovery rearms a confirmed episode. The phone-related event requires sustained phone presence and concurrent sustained gaze or orientation evidence. Absence of the model or missing geometry does not provide negative evidence.

The score adds gaze (45 points times the larger of normalized away or downward duration), orientation (25 points times normalized orientation duration), and phone-related evidence (30 points when the supported episode is active). Duration terms saturate at the configured sustained thresholds. Settings require integer weights that sum to 100. All positively weighted channels must be available for a full score. A visible phone alone contributes zero. The default warning requires a score of at least 60 with sustained supporting evidence for 1,000 ms. A 15-second cooldown bounds notification frequency. Direct EAR audio has priority, then fatigue notification audio, then optional distraction audio. A single device worker plays the tones without overlap. Combined and distraction sound are opt-in.

## Dashboard, saved history and exports

Use **Settings → Vision and distraction…** while stopped for provider choice, preprocessing, independent overlay toggles, thresholds, sampling and audio. In the live panel, check gaze, phone status, score and contribution measurements, sustained duration and event counts, and separate gaze and object coverage. Select **Distraction score** or **Phone confidence** from the chart menu. Gaps preserve unavailable observations.

Saved history uses schema 2. Schema 1 loads with an unavailable distraction section. New sessions contain model identities, gaze calibration, measurements and events. They do not contain images, raw video, boxes or facial landmarks. History includes the new chart traces, the Distraction event filter and comparison metrics. Summary and sample CSV, complete JSON and HTML reports include the corresponding new data. See [annotation and acceptance instructions](../distraction-evaluation.md) and [native benchmark results](../vision-provider-comparison.md).

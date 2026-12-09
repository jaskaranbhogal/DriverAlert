# Stage 9 · Research evaluation

The evaluation runner accepts timestamped ground truth for each event type and reports one-to-one matching, missed events, false positives, precision, recall, F1, timing offset and latency from annotated onset. The resulting Markdown and JSON include input classification, settings, coverage and direct and combined notification timelines. The condition-suite command presents results from multiple manifests with their development or holdout designations visible.

The runner uses the same observation processing as live monitoring. Synthetic observations enter after vision. Recorded inputs pass through production FFmpeg, Haar, LBF, solvePnP, detectors and scoring. Unpaced video removes deliberate waits and retains media timestamps. The webcam watchdog retains its standard timing.

With the development fixture, fixed and personalized thresholds each had 96.6% tracking coverage and 65.3% full-score coverage. Fixed EAR matched one of two planned warnings. Personalized EAR matched both and issued an unmatched warning for the deliberately ambiguous 0.23 EAR segment. Independent yawn, blink, nod and sustained orientation annotations matched in both configurations. The fixed run issued zero combined notifications. The personalized run issued one at 29.9 s, 100 ms before its unmatched direct warning. These are results from synthetic measurements used to check temporal behavior.

The native benchmark processed 320 × 240 and 640 × 480 variants of the same generated image sequence on Apple Silicon. It measures frame work, delivery, preview conversion, face detection, landmark inference, pose estimation, assessment and sampled memory. [Method and results](../benchmark-results.md)

Human environmental recordings, physical audio and calibration acceptance are pending. [Reproduce evaluation and annotate an authorized recording](../evaluation.md)

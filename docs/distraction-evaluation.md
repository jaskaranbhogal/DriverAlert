# Distraction evaluation

Keep synthetic state-machine tests, generated clips and consented stationary human recordings in separate reports. A withheld human dataset should cover glasses, lighting, different distances, brief glances, partial and full occlusion, head turns with and without eye movement, phone-like objects and phones merely visible. Mark unobservable gaze explicitly and record input resolution, model, thresholds and calibration.

The existing `evaluate` command accepts `GAZE_AWAY`, `GAZE_DOWN`, `DISTRACTION_ORIENTATION`, `SUSTAINED_PHONE`, `PHONE_RELATED`, and `DISTRACTION_WARNING` in expected event records and tolerance keys. Match one event per annotation. Review signed offsets, false positives, omissions, and coverage. A generated image sequence tests integration and cannot establish gaze or phone-use accuracy.

For labelled observations in sampled timelines, supply a local JSON manifest. Times are source milliseconds and intervals are half-open. Each label channel can be null if unannotated. Use `GENERATED_VIDEO` or `CONSENTED_STATIONARY_RECORDING`.

```json
{
  "fixture": "GENERATED_VIDEO",
  "condition": "portrait followed by blank frames",
  "recording": "fixture.mp4",
  "annotations": [
    {"startMillis": 2000, "endMillis": 2960, "gaze": "UNAVAILABLE", "phoneVisible": false}
  ]
}
```

```bash
./scripts/evaluate.sh distraction-annotations /path/to/manifest.json /path/to/observed.json
```

Reports separate matching, differing, and unavailable samples. They use the bounded history sampling cadence and are not frame-level accuracy. Keep media and manifests containing private data outside version control.

Native smoke tests on Apple Silicon verified Face Mesh on a public portrait and YOLOX on a CC0 smartphone photo. YOLOX returned one mapped box at confidence 0.871 using the default threshold. [Smartphone photo source](https://commons.wikimedia.org/wiki/File:Smartphone_Use.jpg)

The packaged annotation runner matched all 24 sampled observations labelled as unavailable gaze and no phone in the blank interval of the generated portrait clip. It recorded zero distraction warnings and zero phone-related events for the clip.

Physical checks require a seated, stationary participant. Compare both providers, start/cancel/retry forward gaze calibration, test brief and sustained deviations, hold or remove a phone, and check that direct EAR retains priority. Verify source switching, Replay, and Stop clear live state. Webcam permission and capture, successful physical gaze calibration, real-human gaze, phone and distraction accuracy, and hearing the alert tone remain pending.

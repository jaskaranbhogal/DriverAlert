# Stage 2 testing

## Automated checks

Run from the repository root with JDK 25.

```bash
./mvnw clean compile
./mvnw clean test
./mvnw -B clean verify
```

The automated suite runs without a webcam, graphical desktop, or downloaded models. EAR tests use known coordinates, and detector tests supply monotonic timestamps directly to cover exact durations, hysteresis, blink counting, warning deduplication, invalid measurements, gaps, and resets. Service tests exercise snapshot delivery, stale detection, missing models, and lifecycle behavior. GitHub Actions runs Maven verify on feature pushes and pull requests to main.

## Webcam acceptance

Stay seated and stationary for every check. Use even lighting and put one face in front of the camera.

1. Run `./scripts/download-models.sh` and `./mvnw javafx:run`. On macOS, allow Camera access for the terminal or IDE under **System Settings → Privacy & Security → Camera** if prompted. Click **Start Monitoring** again after granting access.
2. Check that the preview moves, Camera shows **Connected**, Landmarks shows **68**, and the detection state reads **Monitoring** while looking forward with eyes open. Check that the left, right, and average EAR are visible, and that EAR drops when the eyes close.
3. Blink normally a few times. Confirm that tracked blinks increase the count once on reopening and leave the warning count at zero. Very brief or poorly sampled blinks can be missed.
4. Close both eyes for a little over two seconds. Have an observer watch for **Eyes closed**, **Caution** around one second, and **Drowsiness warning** around two seconds. Open your eyes and check that the state returns to **Monitoring**, closure duration clears, and warning count has increased by one. A longer closure should leave the counter at one for that episode.
5. Move out of frame and return. Check that **Tracking lost** clears EAR and current closure, then usable tracking returns. Try leaving the frame partway through a closure and check that reacquisition starts a fresh episode.
6. Click **Stop Monitoring** and confirm that the preview and session totals clear. Start again and verify that monitoring resumes, the counters start at zero, and the interface stays responsive. Close the window and verify that the camera is released.

Default thresholds can vary in their effectiveness by person and camera conditions. Keep the face in a frontal pose and watch **Processing FPS** during validation. A frame gap above 250 ms interrupts the episode. Report whether the state changes were observed on live video, verified from timed test samples, or unavailable because of the camera or tracking conditions.

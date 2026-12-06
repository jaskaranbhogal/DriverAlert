package com.driveralert.detection;

import com.driveralert.model.HeadPoseMetrics.Nod;
import com.driveralert.model.HeadPoseSettings;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

public final class HeadNodDetector {
    private enum State { WAITING, ARMED, DESCENDING }
    private State state = State.WAITING;
    private boolean tracked;
    private long previousTime;
    private long started;
    private double previousPitch;
    private double peak;
    private long excursion;
    private int count;
    private Nod last;

    public void observe(double pitch, boolean neutralAxes, long time, long maxGap, HeadPoseSettings settings) {
        long delta = time - previousTime;
        if (!Double.isFinite(pitch) || tracked && delta <= 0) {
            breakObservation();
            return;
        }
        if (tracked && delta > maxGap) {
            breakObservation();
        }
        boolean nearNeutral = neutralAxes && Math.abs(pitch) <= settings.nodRecoveryDegrees();
        if (!neutralAxes || pitch < -settings.nodRecoveryDegrees()
                || state == State.DESCENDING && time - started > TimeUnit.MILLISECONDS.toNanos(settings.nodMaximumMillis())) {
            state = State.WAITING;
        }
        switch (state) {
            case WAITING -> {
                if (nearNeutral) {
                    state = State.ARMED;
                }
            }
            case ARMED -> {
                if (pitch > settings.nodRecoveryDegrees()) {
                    state = State.DESCENDING;
                    started = time;
                    peak = pitch;
                    excursion = 0;
                }
            }
            case DESCENDING -> {
                if (!nearNeutral && pitch >= settings.nodDegrees() && previousPitch >= settings.nodDegrees()) {
                    excursion += delta;
                }
                peak = Math.max(peak, pitch);
                if (nearNeutral) {
                    if (excursion >= TimeUnit.MILLISECONDS.toNanos(settings.nodMinimumMillis())) {
                        count++;
                        last = new Nod(TimeUnit.NANOSECONDS.toMillis(time - started), peak);
                    }
                    state = State.ARMED;
                }
            }
        }
        previousTime = time;
        previousPitch = pitch;
        tracked = true;
    }

    public void breakObservation() {
        state = State.WAITING;
        tracked = false;
    }

    public int count() { return count; }
    public Optional<Nod> last() { return Optional.ofNullable(last); }
}

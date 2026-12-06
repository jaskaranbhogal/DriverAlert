package com.driveralert.evaluation;

import com.driveralert.model.PoseAngles;
import com.driveralert.service.ObservationReplay.Sample;
import java.util.ArrayList;
import java.util.List;

/** Scripted temporal inputs for development. Timestamps never depend on wall time. */
final class SyntheticObservations {
    private SyntheticObservations() {}

    static List<Sample> build() {
        List<Sample> observations = new ArrayList<>();
        for (long time = 0; time <= 32_000; time += 100) {
            boolean tracked = !in(time, 24_000, 25_000);
            Double ear = .34;
            if (in(time, 1_000, 1_200) || in(time, 15_000, 15_300) || in(time, 17_000, 20_600)) {
                ear = .12;
            } else if (in(time, 11_000, 13_500)) {
                ear = .22;
            } else if (in(time, 28_000, 30_300)) {
                // An unannotated borderline episode deliberately tests a false positive.
                ear = .23;
            }
            double mar = in(time, 16_000, 19_300) || in(time, 20_000, 22_200) ? .66 : .18;
            double pitch = in(time, 15_300, 15_900) ? 30 : 0;
            double yaw = in(time, 21_000, 23_800) ? 38 : 0;
            observations.add(new Sample(time, true, tracked ? ear : null, tracked ? mar : null,
                    tracked ? new PoseAngles(pitch, yaw, 0) : null));
        }
        return List.copyOf(observations);
    }

    private static boolean in(long time, long start, long end) {
        return time >= start && time < end;
    }
}

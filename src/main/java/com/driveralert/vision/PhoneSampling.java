package com.driveralert.vision;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** Session-local synchronous sample scheduler. Cached results expire on the source clock. */
public final class PhoneSampling {
    @FunctionalInterface public interface Inference { List<PhoneDetection> detect(); }
    public record Sample(boolean available, boolean fresh, List<PhoneDetection> boxes, long inferenceNanos) {
        public static Sample unavailable() { return new Sample(false, false, List.of(), 0); }
        public Double confidence() { return boxes.isEmpty() ? null : boxes.getFirst().confidence(); }
    }

    private final long interval;
    private boolean seen;
    private long lastTime;
    private Long inferenceTime;
    private List<PhoneDetection> latest = List.of();

    public PhoneSampling(long intervalMillis) {
        interval = TimeUnit.MILLISECONDS.toNanos(intervalMillis);
    }

    public Sample observe(long timestamp, boolean reliable, long maximumGap, Inference inference) {
        if (inference == null || !reliable || seen && timestamp - lastTime <= 0) {
            inferenceTime = null;
            return Sample.unavailable();
        }
        if (seen && timestamp - lastTime > maximumGap) inferenceTime = null;
        seen = true;
        lastTime = timestamp;
        if (inferenceTime != null && timestamp - inferenceTime < interval) return new Sample(true, false, latest, 0);
        long started = System.nanoTime();
        try {
            latest = List.copyOf(inference.detect());
        } catch (RuntimeException e) {
            inferenceTime = null;
            throw e;
        }
        inferenceTime = timestamp;
        return new Sample(true, true, latest, System.nanoTime() - started);
    }
}

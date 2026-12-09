package com.driveralert.service;

import com.driveralert.detection.CalibrationService;
import com.driveralert.detection.CalibrationService.Progress;
import com.driveralert.detection.DrowsinessDetector;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.FatigueSettings;
import com.driveralert.model.MonitoringResult;

/** Applies input from the control mailbox between observations, on the monitoring worker. */
final class SessionAnalysis {
    enum Action { APPLY, CALIBRATE, CANCEL }
    record Control(DetectionProfile profile, FatigueSettings fatigue, Action action) {
        Control(DetectionProfile profile, Action action) {
            this(profile, FatigueSettings.defaults(), action);
        }
    }
    record Reading(MonitoringResult detection, Progress calibration, DetectionProfile profile,
                   FatigueAnalysis.Reading fatigue) {}

    private final DrowsinessDetector detector;
    private final FatigueAnalysis fatigue;
    private DetectionProfile profile;
    private Control applied;
    private Progress progress = Progress.idle();
    private CalibrationService calibration;
    private boolean clearOnNextObservation;

    SessionAnalysis(DetectionProfile profile) {
        this(profile, FatigueSettings.defaults());
    }

    SessionAnalysis(DetectionProfile profile, FatigueSettings settings) {
        this.profile = profile;
        detector = new DrowsinessDetector(profile.effective());
        fatigue = new FatigueAnalysis(settings, profile.effective().maximumObservationGapMillis());
    }

    Reading observe(Control control, EyeMetrics eyes, double fps, long now) {
        return observe(control, eyes, Double.NaN, true, fps, now);
    }

    Reading observe(Control control, EyeMetrics eyes, double mar, boolean reliable, double fps, long now) {
        return observe(control, eyes, mar, reliable, fps, now, control.fatigue(), false);
    }

    Reading observe(Control control, EyeMetrics eyes, double mar, boolean reliable, double fps, long now,
                    FatigueSettings mouthSettings, boolean breakMouth) {
        return observe(control, eyes, mar, reliable, fps, now, mouthSettings, breakMouth, false);
    }

    Reading observe(Control control, EyeMetrics eyes, double mar, boolean reliable, double fps, long now,
                    FatigueSettings mouthSettings, boolean breakMouth, boolean paused) {
        if (applied != control) {
            apply(control, now);
        }
        fatigue.configure(mouthSettings, control.profile().effective().maximumObservationGapMillis(), false);
        if (breakMouth) fatigue.breakMouth();
        if (!reliable) {
            eyes = EyeMetrics.unavailable(eyes.timestampNanos());
        }
        MonitoringResult result;
        if (paused) {
            detector.breakObservation();
            result = detector.calibrating(EyeMetrics.unavailable(eyes.timestampNanos()), fps);
        } else if (calibration != null) {
            progress = calibration.observe(eyes, now);
            if (progress.state() == CalibrationService.State.SUCCEEDED) {
                profile = profile.calibrated(progress.baseline());
                detector.updateSettings(profile.effective());
                calibration = null;
                clearOnNextObservation = true;
            } else if (progress.state() == CalibrationService.State.FAILED) {
                calibration = null;
                clearOnNextObservation = true;
            }
            result = detector.calibrating(eyes, fps);
        } else {
            if (clearOnNextObservation) {
                detector.breakObservation();
                fatigue.resetEyes();
                clearOnNextObservation = false;
            }
            result = detector.observe(eyes, fps);
        }
        var reading = fatigue.observe(result, detector.classifiedEyes(), detector.eyeEvents(), mar, reliable);
        return new Reading(result.withFatigue(reading.metrics()), progress, profile, reading);
    }

    private void apply(Control control, long now) {
        applied = control;
        var previous = profile.effective();
        var next = control.profile().effective();
        boolean gapChanged = previous.maximumObservationGapMillis() != next.maximumObservationGapMillis();
        if (gapChanged) fatigue.configure(fatigue.settings(), next.maximumObservationGapMillis(), true);
        if (!profile.equals(control.profile())) {
            profile = control.profile();
            detector.updateSettings(next);
            if (previous.closureThreshold() != next.closureThreshold()
                    || previous.reopeningThreshold() != next.reopeningThreshold() || gapChanged) {
                fatigue.resetEyes();
            } else {
                fatigue.breakEyes();
            }
            progress = Progress.idle();
        }
        switch (control.action()) {
            case CALIBRATE -> {
                detector.breakObservation();
                fatigue.resetEyes();
                fatigue.breakMouth();
                calibration = new CalibrationService(now, next.maximumObservationGapMillis());
            }
            case CANCEL -> {
                calibration = null;
                progress = Progress.canceled();
                detector.breakObservation();
                fatigue.resetEyes();
                fatigue.breakMouth();
            }
            case APPLY -> {
                if (calibration != null) {
                    calibration = null;
                    progress = Progress.canceled();
                    detector.breakObservation();
                    fatigue.resetEyes();
                    fatigue.breakMouth();
                }
            }
        }
    }
}

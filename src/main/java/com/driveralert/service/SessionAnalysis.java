package com.driveralert.service;

import com.driveralert.detection.CalibrationService;
import com.driveralert.detection.CalibrationService.Progress;
import com.driveralert.detection.DrowsinessDetector;
import com.driveralert.model.DetectionProfile;
import com.driveralert.model.EyeMetrics;
import com.driveralert.model.MonitoringResult;

/** Applies input from the control mailbox between observations, on the monitoring worker. */
final class SessionAnalysis {
    enum Action { APPLY, CALIBRATE, CANCEL }
    record Control(DetectionProfile profile, Action action) {}
    record Reading(MonitoringResult detection, Progress calibration, DetectionProfile profile) {}

    private final DrowsinessDetector detector;
    private DetectionProfile profile;
    private Control applied;
    private Progress progress = Progress.idle();
    private CalibrationService calibration;
    private boolean clearOnNextObservation;

    SessionAnalysis(DetectionProfile profile) {
        this.profile = profile;
        detector = new DrowsinessDetector(profile.effective());
    }

    Reading observe(Control control, EyeMetrics eyes, double fps, long now) {
        if (applied != control) {
            apply(control, now);
        }
        if (calibration != null) {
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
            return new Reading(detector.calibrating(eyes, fps), progress, profile);
        }
        if (clearOnNextObservation) {
            detector.breakObservation();
            clearOnNextObservation = false;
        }
        return new Reading(detector.observe(eyes, fps), progress, profile);
    }

    private void apply(Control control, long now) {
        applied = control;
        if (!profile.equals(control.profile())) {
            profile = control.profile();
            detector.updateSettings(profile.effective());
            progress = Progress.idle();
        }
        switch (control.action()) {
            case CALIBRATE -> {
                detector.breakObservation();
                calibration = new CalibrationService(now, profile.effective().maximumObservationGapMillis());
            }
            case CANCEL -> {
                calibration = null;
                progress = Progress.canceled();
                detector.breakObservation();
            }
            case APPLY -> {
                if (calibration != null) {
                    calibration = null;
                    progress = Progress.canceled();
                    detector.breakObservation();
                }
            }
        }
    }
}

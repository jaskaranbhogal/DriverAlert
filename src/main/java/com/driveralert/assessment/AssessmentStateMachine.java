package com.driveralert.assessment;

import com.driveralert.model.AssessmentLevel;
import com.driveralert.model.AssessmentSettings;
import java.util.concurrent.TimeUnit;

final class AssessmentStateMachine {
    private AssessmentLevel current = AssessmentLevel.COLLECTING_DATA;
    private AssessmentLevel candidate;
    private long since;

    AssessmentLevel observe(double score, long time, AssessmentSettings settings) {
        AssessmentLevel target = settings.band(score);
        if (current.scored() && target.ordinal() < current.ordinal()) {
            var recoveryBand = settings.band(score + settings.recoveryMargin());
            target = recoveryBand.ordinal() < current.ordinal() ? recoveryBand : current;
        }
        if (target == current || !current.scored() && target == AssessmentLevel.LOW) {
            current = target;
            candidate = null;
            return current;
        }
        if (candidate != target) {
            candidate = target;
            since = time;
        }
        long delay = target.ordinal() > current.ordinal() ? settings.escalationMillis() : settings.recoveryMillis();
        if (time - since >= TimeUnit.MILLISECONDS.toNanos(delay)) {
            current = target;
            candidate = null;
        }
        return current;
    }

    boolean pending() {
        return candidate != null;
    }

    void reset() {
        current = AssessmentLevel.COLLECTING_DATA;
        candidate = null;
    }
}

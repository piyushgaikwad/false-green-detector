package com.fgd.orchestrator;

import com.fgd.orchestrator.Model.CiOutcome;
import com.fgd.orchestrator.Model.FailureClass;
import com.fgd.orchestrator.Model.Strategy;

import java.util.List;

/** The retry decision for each strategy. Pure, so it is safe to call from workflow code. */
public final class RetryPolicy {
    private RetryPolicy() {}

    public static final int MAX_ATTEMPTS = 3;

    public enum Decision { STOP, RETRY, QUARANTINE }

    public static Decision decide(Strategy strategy, CiOutcome outcome, int attempt, List<String> knownFlaky) {
        // A CI success is never re-run: a false-green cannot be repaired by repetition.
        if (outcome.success() || strategy == Strategy.NO_RETRY) return Decision.STOP;

        boolean budgetLeft = attempt < MAX_ATTEMPTS;
        if (strategy == Strategy.NAIVE) return budgetLeft ? Decision.RETRY : Decision.STOP;

        FailureClass cause = outcome.failureClass();
        if (cause == FailureClass.INFRASTRUCTURE || cause == FailureClass.TRANSIENT) {
            return budgetLeft ? Decision.RETRY : Decision.STOP;
        }
        if (cause == FailureClass.TEST && !outcome.failedTests().isEmpty()
                && knownFlaky.containsAll(outcome.failedTests())) {
            return Decision.QUARANTINE;
        }
        return Decision.STOP;
    }
}

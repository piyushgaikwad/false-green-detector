package com.fgd.orchestrator;

import com.fgd.orchestrator.Model.*;
import io.temporal.activity.ActivityOptions;
import io.temporal.common.RetryOptions;
import io.temporal.workflow.Workflow;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class RunWorkflowImpl implements RunWorkflow {

    // Temporal retries here cover orchestration faults (API errors, worker restarts).
    // They are not CI attempts; CiActivity reuses an already-dispatched run.
    private final Activities.Ci ci = Workflow.newActivityStub(Activities.Ci.class,
            ActivityOptions.newBuilder()
                    .setStartToCloseTimeout(Duration.ofHours(2))
                    .setHeartbeatTimeout(Duration.ofMinutes(5))
                    .setRetryOptions(RetryOptions.newBuilder().setMaximumAttempts(5).build())
                    .build());

    private final Activities.Fgd fgd = Workflow.newActivityStub(Activities.Fgd.class,
            ActivityOptions.newBuilder()
                    .setStartToCloseTimeout(Duration.ofMinutes(10))
                    .setRetryOptions(RetryOptions.newBuilder().setMaximumAttempts(3).build())
                    .build());

    @Override
    public RunRecord run(RunRequest request) {
        long started = Workflow.currentTimeMillis();
        long runnerSeconds = 0;
        int attempt = 0;
        Set<String> failedTests = new LinkedHashSet<>();
        CiOutcome outcome;
        RetryPolicy.Decision decision;

        do {
            attempt++;
            outcome = ci.runCi(new AttemptRequest(request, attempt));
            runnerSeconds += outcome.runnerSeconds();
            failedTests.addAll(outcome.failedTests());
            decision = RetryPolicy.decide(request.strategy(), outcome, attempt, request.knownFlaky());
        } while (decision == RetryPolicy.Decision.RETRY);

        // Every strategy is scored by the same verifier, whether or not it used FGD to decide.
        FgdResult result = outcome.success()
                ? fgd.verify(request, outcome.evidenceDir())
                : new FgdResult("NOT_APPLICABLE", List.of());

        return new RunRecord(request.runId(), request.project().name(), request.project().commit(),
                request.strategy(), request.repetition(), request.injection(),
                outcome.conclusion(), result.verdict(), result.signals(), attempt, runnerSeconds,
                (Workflow.currentTimeMillis() - started) / 1000.0,
                decision == RetryPolicy.Decision.QUARANTINE, new ArrayList<>(failedTests));
    }
}

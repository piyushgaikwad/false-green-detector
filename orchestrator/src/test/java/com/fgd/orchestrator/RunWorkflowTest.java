package com.fgd.orchestrator;

import com.fgd.orchestrator.Model.*;
import io.temporal.client.WorkflowOptions;
import io.temporal.testing.TestWorkflowEnvironment;
import io.temporal.worker.Worker;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RunWorkflowTest {

    private static CiOutcome outcome(String conclusion, FailureClass cause, String... failed) {
        return new CiOutcome(conclusion, 10, "unused", cause, List.of(failed));
    }

    private static final CiOutcome PASS = outcome("success", FailureClass.NONE);
    private static final CiOutcome INFRA = outcome("failure", FailureClass.INFRASTRUCTURE);
    private static final CiOutcome TEST_FAIL = outcome("failure", FailureClass.TEST, "A#t");

    private RunRecord run(Strategy strategy, List<String> flaky, String verdict, CiOutcome... outcomes) {
        var queue = new ArrayDeque<>(List.of(outcomes));
        try (TestWorkflowEnvironment env = TestWorkflowEnvironment.newInstance()) {
            Worker worker = env.newWorker("test");
            worker.registerWorkflowImplementationTypes(RunWorkflowImpl.class);
            Activities.Ci ci = request -> queue.remove();
            Activities.Fgd fgd = (request, dir) -> new FgdResult(verdict, List.of());
            worker.registerActivitiesImplementations(ci, fgd);
            env.start();
            Project project = new Project("p", "o/p", "abc", "java", "21", "b", "t", "r", "a.jar");
            return env.getWorkflowClient()
                    .newWorkflowStub(RunWorkflow.class, WorkflowOptions.newBuilder().setTaskQueue("test").build())
                    .run(new RunRequest("id", strategy, 1, "none", project, flaky));
        }
    }

    @Test
    void noRetryRunsOnce() {
        RunRecord r = run(Strategy.NO_RETRY, List.of(), "TRUE_GREEN", INFRA);
        assertThat(r.attempts()).isEqualTo(1);
        assertThat(r.fgdVerdict()).isEqualTo("NOT_APPLICABLE");
    }

    @Test
    void naiveRetriesAnyFailureUpToThree() {
        RunRecord r = run(Strategy.NAIVE, List.of(), "TRUE_GREEN", TEST_FAIL, TEST_FAIL, TEST_FAIL);
        assertThat(r.attempts()).isEqualTo(3);
        assertThat(r.runnerSeconds()).isEqualTo(30);
    }

    @Test
    void policyRetriesInfrastructureFailures() {
        RunRecord r = run(Strategy.POLICY, List.of(), "TRUE_GREEN", INFRA, PASS);
        assertThat(r.attempts()).isEqualTo(2);
        assertThat(r.fgdVerdict()).isEqualTo("TRUE_GREEN");
    }

    @Test
    void policyDoesNotRetryTestFailuresOrFalseGreens() {
        assertThat(run(Strategy.POLICY, List.of(), "TRUE_GREEN", TEST_FAIL).attempts()).isEqualTo(1);
        assertThat(run(Strategy.POLICY, List.of(), "FALSE_GREEN", PASS).attempts()).isEqualTo(1);
    }

    @Test
    void policyQuarantinesKnownFlakyTests() {
        RunRecord r = run(Strategy.POLICY, List.of("A#t"), "TRUE_GREEN", TEST_FAIL);
        assertThat(r.quarantined()).isTrue();
        assertThat(r.attempts()).isEqualTo(1);
    }
}

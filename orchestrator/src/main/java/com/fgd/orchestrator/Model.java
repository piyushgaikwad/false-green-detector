package com.fgd.orchestrator;

import java.util.List;

/** Serializable values passed between the workflow and its activities. */
public final class Model {
    private Model() {}

    public enum Strategy { NO_RETRY, NAIVE, POLICY }

    public enum FailureClass { NONE, INFRASTRUCTURE, TRANSIENT, TEST, OTHER }

    /** One entry of projects.json. */
    public record Project(String name, String repository, String commit, String language,
                          String javaVersion, String buildCommand, String testCommand,
                          String reportGlob, String artifactPath) {}

    /**
     * One logical run. {@code injection} is "none" or a fault category; it is passed to the CI
     * workflow only, never to FGD. {@code knownFlaky} must come from a separate calibration phase.
     */
    public record RunRequest(String runId, Strategy strategy, int repetition, String injection,
                             Project project, List<String> knownFlaky) {}

    public record AttemptRequest(RunRequest run, int attempt) {}

    public record CiOutcome(String conclusion, long runnerSeconds, String evidenceDir,
                            FailureClass failureClass, List<String> failedTests) {
        public boolean success() {
            return "success".equals(conclusion);
        }
    }

    public record FgdResult(String verdict, List<String> signals) {}

    public record RunRecord(String runId, String project, String commit, Strategy strategy,
                            int repetition, String injection, String ciStatus, String fgdVerdict,
                            List<String> signals, int attempts, long runnerSeconds,
                            double ttvsSeconds, boolean quarantined, List<String> failedTests) {}
}

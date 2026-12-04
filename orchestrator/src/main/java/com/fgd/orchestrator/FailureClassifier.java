package com.fgd.orchestrator;

import com.fgd.orchestrator.Model.FailureClass;

import java.util.List;
import java.util.regex.Pattern;

/** Deterministic, signature-based classification of a non-successful CI execution. */
public final class FailureClassifier {
    private FailureClassifier() {}

    private static final Pattern TRANSIENT = Pattern.compile(
            "Connection (reset|refused|timed out)|Read timed out|Could not resolve host"
                    + "|Temporary failure in name resolution|ECONNRESET|ETIMEDOUT|TLS handshake timeout"
                    + "|(status code:? |HTTP[ /])(429|502|503|504)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern INFRASTRUCTURE = Pattern.compile(
            "No space left on device|runner has received a shutdown signal|lost communication with the server"
                    + "|Cannot connect to the Docker daemon",
            Pattern.CASE_INSENSITIVE);

    public static FailureClass classify(String conclusion, String log, List<String> failedTests) {
        if ("success".equals(conclusion)) return FailureClass.NONE;
        if (INFRASTRUCTURE.matcher(log).find()) return FailureClass.INFRASTRUCTURE;
        // A named test failure wins over network text that the test itself may have printed.
        if (!failedTests.isEmpty()) return FailureClass.TEST;
        if (TRANSIENT.matcher(log).find()) return FailureClass.TRANSIENT;
        if ("timed_out".equals(conclusion) || "startup_failure".equals(conclusion)) {
            return FailureClass.INFRASTRUCTURE;
        }
        return FailureClass.OTHER;
    }
}

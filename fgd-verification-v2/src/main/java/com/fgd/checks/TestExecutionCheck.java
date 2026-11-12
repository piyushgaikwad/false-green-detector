package com.fgd.checks;

import com.fgd.core.CheckContext;
import com.fgd.core.CheckResult;
import com.fgd.core.VerificationSignal;
import com.fgd.util.JUnitXmlParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Table 1 — Category: Missing Test Evidence.
 *
 * Validates that:
 *   (a) every configured JUnit XML report exists and is non-empty,
 *   (b) every report is parseable as valid JUnit XML,
 *   (c) at least one test was executed (not zero, not all skipped),
 *   (d) no test failed or errored.
 *
 * Zero-test counts are a canonical false-green signal: the CI pipeline ran
 * "successfully" but no tests were actually exercised.
 */
public final class TestExecutionCheck implements VerificationCheck {

    @Override
    public String name() {
        return "TestExecutionCheck";
    }

    @Override
    public CheckResult run(CheckContext ctx) {
        CheckResult.Builder result = CheckResult.builder(name());
        List<Path> reports = new ArrayList<>();

        // --test-report is a comma-separated list of report files or directories.
        for (String entry : ctx.config().testReportFilename().split(",")) {
            if (entry.isBlank()) continue;
            Path path = ctx.artifact(entry.trim());
            if (Files.isDirectory(path)) {
                try (Stream<Path> files = Files.walk(path)) {
                    List<Path> found = files
                            .filter(f -> Files.isRegularFile(f) && f.toString().endsWith(".xml"))
                            .sorted()
                            .toList();
                    if (found.isEmpty()) {
                        result.signal(VerificationSignal.MISSING_TEST_REPORT)
                              .detail("no_reports_in", path.toString());
                    }
                    reports.addAll(found);
                } catch (Exception e) {
                    result.signal(VerificationSignal.MISSING_TEST_REPORT)
                          .detail("report_io_error", e.getMessage());
                }
            } else if (Files.exists(path)) {
                reports.add(path);
            } else {
                result.signal(VerificationSignal.MISSING_TEST_REPORT)
                      .detail("expected_report", path.toString());
            }
        }

        long total = 0, failures = 0, errors = 0, skipped = 0;
        int parsed = 0;
        for (Path reportPath : reports) {
            try {
                if (Files.size(reportPath) == 0) {
                    result.signal(VerificationSignal.EMPTY_TEST_REPORT)
                          .detail("empty_report", reportPath.toString());
                    continue;
                }
                JUnitXmlParser.ParsedReport report = JUnitXmlParser.parse(reportPath);
                total    += report.totalTests();
                failures += report.failures();
                errors   += report.errors();
                skipped  += report.skipped();
                parsed++;
            } catch (Exception e) {
                result.signal(VerificationSignal.MISSING_TEST_REPORT)
                      .detail("report_parse_error", reportPath + ": " + e.getMessage());
            }
        }

        if (parsed == 0) return result.build();

        result.detail("reports_parsed", parsed)
              .detail("tests_total", total)
              .detail("tests_failures", failures)
              .detail("tests_errors", errors)
              .detail("tests_skipped", skipped);

        if (total == 0) {
            result.signal(VerificationSignal.TESTS_NOT_EXECUTED)
                  .detail("reason", "zero tests reported in JUnit XML");
        } else if (skipped >= total) {
            result.signal(VerificationSignal.TESTS_NOT_EXECUTED)
                  .detail("reason", "all tests were skipped");
        }
        if (failures + errors > 0) {
            result.signal(VerificationSignal.TESTS_FAILED);
        }

        return result.build();
    }
}

package com.fgd.checks;

import com.fgd.core.VerificationSignal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import static com.fgd.checks.Fixtures.signals;
import static com.fgd.checks.Fixtures.write;
import static org.assertj.core.api.Assertions.assertThat;

class TestExecutionCheckTest {

    @TempDir Path dir;

    private List<VerificationSignal> report(String xml) throws Exception {
        write(dir, "test_report.xml", xml);
        return signals(new TestExecutionCheck(), dir);
    }

    @Test
    void passesWhenTestsRanAndPassed() throws Exception {
        assertThat(report("<testsuite tests=\"2\"/>")).isEmpty();
    }

    @Test
    void flagsZeroAndAllSkipped() throws Exception {
        assertThat(report("<testsuite tests=\"0\"/>")).containsExactly(VerificationSignal.TESTS_NOT_EXECUTED);
        assertThat(report("<testsuite tests=\"2\" skipped=\"2\"/>")).containsExactly(VerificationSignal.TESTS_NOT_EXECUTED);
    }

    @Test
    void flagsFailuresHiddenInChildSuites() throws Exception {
        assertThat(report("<testsuites tests=\"2\"><testsuite tests=\"2\" errors=\"1\"/></testsuites>"))
                .containsExactly(VerificationSignal.TESTS_FAILED);
    }

    @Test
    void flagsMissingAndUnparseableReports() throws Exception {
        assertThat(signals(new TestExecutionCheck(), dir)).containsExactly(VerificationSignal.MISSING_TEST_REPORT);
        assertThat(report("<testsuite")).containsExactly(VerificationSignal.MISSING_TEST_REPORT);
    }

    @Test
    void readsReportDirectories() throws Exception {
        write(dir, "reports/a.xml", "<testsuite tests=\"1\"/>");
        write(dir, "reports/nested/b.xml", "<testsuite tests=\"1\" failures=\"1\"/>");
        assertThat(signals(new TestExecutionCheck(), dir, b -> b.testReportFilename("reports")))
                .containsExactly(VerificationSignal.TESTS_FAILED);
    }
}

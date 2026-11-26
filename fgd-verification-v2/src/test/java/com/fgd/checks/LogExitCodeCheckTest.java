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

class LogExitCodeCheckTest {

    @TempDir Path dir;

    @Test
    void passesCleanLog() throws Exception {
        write(dir, "ci.log", "all good");
        assertThat(signals(new LogExitCodeCheck(), dir)).isEmpty();
    }

    @Test
    void flagsFailureWordsDespiteExitZero() throws Exception {
        write(dir, "ci.log", "BUILD FAILURE");
        assertThat(signals(new LogExitCodeCheck(), dir))
                .containsExactly(VerificationSignal.LOG_EXIT_CODE_INCONSISTENCY);
    }

    @Test
    void flagsMissingLog() {
        assertThat(signals(new LogExitCodeCheck(), dir)).containsExactly(VerificationSignal.MISSING_LOG);
    }

    @Test
    void scansLogsWithInvalidUtf8() throws Exception {
        Files.write(dir.resolve("ci.log"), new byte[] {(byte) 0xff, 32, 70, 65, 84, 65, 76});
        assertThat(signals(new LogExitCodeCheck(), dir))
                .containsExactly(VerificationSignal.LOG_EXIT_CODE_INCONSISTENCY);
    }
}

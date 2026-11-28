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

class ProvenanceCheckTest {

    @TempDir Path dir;

    @Test
    void passesMatchingCommit() throws Exception {
        write(dir, "provenance.json", "{\"commit\":\"abc123\"}");
        assertThat(signals(new ProvenanceCheck(), dir)).isEmpty();
    }

    @Test
    void flagsWrongOrMissingCommit() throws Exception {
        write(dir, "provenance.json", "{\"commit\":\"other\"}");
        assertThat(signals(new ProvenanceCheck(), dir)).containsExactly(VerificationSignal.PROVENANCE_MISMATCH);
        write(dir, "provenance.json", "{}");
        assertThat(signals(new ProvenanceCheck(), dir)).containsExactly(VerificationSignal.PROVENANCE_MISMATCH);
    }

    @Test
    void flagsAbsentExpectedBranch() throws Exception {
        write(dir, "provenance.json", "{\"commit\":\"abc123\"}");
        assertThat(signals(new ProvenanceCheck(), dir, b -> b.expectedBranch("main")))
                .containsExactly(VerificationSignal.PROVENANCE_MISMATCH);
    }
}

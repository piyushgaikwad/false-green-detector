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

class ArtifactIntegrityCheckTest {

    @TempDir Path dir;

    private List<VerificationSignal> require(String name) {
        return signals(new ArtifactIntegrityCheck(), dir, b -> b.requiredArtifacts(List.of(name)));
    }

    @Test
    void flagsMissingAndEmpty() throws Exception {
        assertThat(require("a.bin")).containsExactly(VerificationSignal.MISSING_ARTIFACT);
        write(dir, "a.bin", "");
        assertThat(require("a.bin")).containsExactly(VerificationSignal.EMPTY_ARTIFACT);
    }

    @Test
    void flagsCorruptZip() throws Exception {
        write(dir, "a.jar", "not a zip");
        assertThat(require("a.jar")).containsExactly(VerificationSignal.CORRUPT_ARTIFACT);
    }

    @Test
    void acceptsValidGzipAndFlagsTruncated() throws Exception {
        Path file = dir.resolve("a.tar.gz");
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(file))) {
            out.write(new byte[4096]);
        }
        assertThat(require("a.tar.gz")).isEmpty();
        byte[] whole = Files.readAllBytes(file);
        Files.write(file, java.util.Arrays.copyOf(whole, whole.length / 2));
        assertThat(require("a.tar.gz")).containsExactly(VerificationSignal.CORRUPT_ARTIFACT);
    }

    @Test
    void flagsChecksumMismatch() throws Exception {
        write(dir, "a.bin", "data");
        write(dir, "a.bin.sha256", "0000  a.bin");
        assertThat(require("a.bin")).containsExactly(VerificationSignal.CORRUPT_ARTIFACT);
    }
}

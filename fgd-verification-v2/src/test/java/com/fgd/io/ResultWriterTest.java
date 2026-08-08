package com.fgd.io;

import com.fgd.core.Verdict;
import com.fgd.core.VerificationResult;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ResultWriterTest {

    @Test
    void writesToBareFileName() throws Exception {
        Path out = Path.of("fgd-writer-test.json");
        VerificationResult result =
                new VerificationResult(Verdict.TRUE_GREEN, "abc", Instant.EPOCH, List.of());
        try {
            ResultWriter.write(result, out.toString(), new PrintStream(OutputStream.nullOutputStream()));
            assertThat(Files.readString(out)).contains("TRUE_GREEN");
        } finally {
            Files.deleteIfExists(out);
        }
    }
}

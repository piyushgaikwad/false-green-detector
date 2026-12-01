package com.fgd;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class EndToEndTest {

    @TempDir Path dir;

    private int run(String... extra) throws Exception {
        var cmd = new java.util.ArrayList<>(java.util.List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), "com.fgd.FalseGreenDetector"));
        cmd.addAll(java.util.List.of(extra));
        return new ProcessBuilder(cmd).directory(dir.toFile())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start().waitFor();
    }

    @Test
    void exitCodesFollowVerdict() throws Exception {
        Files.createDirectories(dir.resolve("artifacts"));
        Files.createDirectories(dir.resolve("logs"));
        Files.writeString(dir.resolve("artifacts/test_report.xml"), "<testsuite tests=\"1\"/>");
        Files.writeString(dir.resolve("artifacts/build_artifact.bin"), "data");
        Files.writeString(dir.resolve("artifacts/provenance.json"), "{\"commit\":\"abc123\"}");
        Files.writeString(dir.resolve("logs/ci.log"), "ok");

        assertThat(run("--commit", "abc123")).isZero();
        assertThat(Files.readString(dir.resolve("artifacts/fgd_result.json"))).contains("TRUE_GREEN");
        assertThat(run("--commit", "different")).isEqualTo(2);
        assertThat(run()).isEqualTo(3);
    }
}

package com.fgd.orchestrator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fgd.orchestrator.Model.FgdResult;
import com.fgd.orchestrator.Model.RunRequest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Runs the FGD JAR over a downloaded evidence directory. */
public class FgdActivity implements Activities.Fgd {

    private final Path jar;

    public FgdActivity(Path jar) {
        this.jar = jar.toAbsolutePath();
    }

    @Override
    public FgdResult verify(RunRequest run, String evidenceDir) {
        Path dir = Path.of(evidenceDir);
        String artifact = Path.of(run.project().artifactPath()).getFileName().toString();
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-jar", jar.toString(),
                "--commit", run.project().commit(),
                "--artifacts-dir", "artifacts",
                "--logs", "logs/ci.log",
                "--cache-meta", "cache/metadata.json",
                "--test-report", "reports",
                "--required", "provenance.json," + artifact,
                "--require-provenance"));
        try {
            Path runStart = dir.resolve("run-start.txt");
            if (Files.exists(runStart)) {
                command.add("--run-start");
                command.add(Files.readString(runStart).trim());
            }
            Path out = dir.resolve("fgd_stdout.json");
            Process process = new ProcessBuilder(command)
                    .directory(dir.toFile())
                    .redirectOutput(out.toFile())
                    .redirectError(ProcessBuilder.Redirect.INHERIT)
                    .start();
            if (!process.waitFor(5, TimeUnit.MINUTES)) {
                process.destroyForcibly();
                throw new IllegalStateException("FGD timed out");
            }
            int exit = process.exitValue();
            if (exit != 0 && exit != 2) throw new IllegalStateException("FGD failed with exit code " + exit);

            JsonNode json = new ObjectMapper().readTree(out.toFile());
            List<String> signals = new ArrayList<>();
            json.path("signals").forEach(s -> signals.add(s.asText()));
            return new FgdResult(json.path("verdict").asText(), signals);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}

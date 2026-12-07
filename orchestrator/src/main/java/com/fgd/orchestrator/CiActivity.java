package com.fgd.orchestrator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fgd.orchestrator.Model.*;
import io.temporal.activity.Activity;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Drives the experiment workflow in GitHub Actions through the REST API. */
public class CiActivity implements Activities.Ci {

    private static final String API = "https://api.github.com/repos/";
    private static final String WORKFLOW = "fgd-experiment.yml";

    private final String harnessRepo; // owner/name of the repository holding the workflow
    private final String ref;
    private final String token;
    private final Path workDir;
    private final HttpClient http = HttpClient.newHttpClient(); // does not follow redirects
    private final ObjectMapper json = new ObjectMapper();

    public CiActivity(String harnessRepo, String ref, String token, Path workDir) {
        this.harnessRepo = harnessRepo;
        this.ref = ref;
        this.token = token;
        this.workDir = workDir.toAbsolutePath();
    }

    @Override
    public CiOutcome runCi(AttemptRequest request) {
        String requestId = request.run().runId() + "-a" + request.attempt();
        try {
            JsonNode run = find(requestId);
            if (run == null) dispatch(requestId, request);
            while (run == null || !"completed".equals(run.path("status").asText())) {
                Activity.getExecutionContext().heartbeat(requestId);
                Thread.sleep(15_000);
                run = find(requestId);
            }
            long runId = run.path("id").asLong();
            Path evidence = download(runId, requestId);
            String conclusion = run.path("conclusion").asText();
            Path logFile = evidence.resolve("logs/ci.log");
            String log = Files.exists(logFile) ? new String(Files.readAllBytes(logFile)) : "";
            List<String> failed = failedTests(evidence.resolve("artifacts/reports"));
            return new CiOutcome(conclusion, runnerSeconds(runId), evidence.toString(),
                    FailureClassifier.classify(conclusion, log, failed), failed);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (Exception e) {
            throw new IllegalStateException("CI execution failed for " + requestId, e);
        }
    }

    private HttpRequest.Builder github(String url) {
        return HttpRequest.newBuilder(URI.create(url))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/vnd.github+json");
    }

    private JsonNode get(String path) throws IOException, InterruptedException {
        HttpResponse<String> response = http.send(github(API + harnessRepo + path).build(),
                HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IOException("GET " + path + " -> " + response.statusCode());
        return json.readTree(response.body());
    }

    /** The dispatch call returns no run id, so runs are matched on their run-name. */
    private JsonNode find(String requestId) throws IOException, InterruptedException {
        for (int page = 1; page <= 3; page++) {
            JsonNode runs = get("/actions/workflows/" + WORKFLOW
                    + "/runs?event=workflow_dispatch&per_page=100&page=" + page).path("workflow_runs");
            for (JsonNode run : runs) {
                if (requestId.equals(run.path("display_title").asText())) return run;
            }
            if (runs.size() < 100) break;
        }
        return null;
    }

    private void dispatch(String requestId, AttemptRequest request) throws IOException, InterruptedException {
        Project p = request.run().project();
        String body = json.writeValueAsString(Map.of("ref", ref, "inputs", Map.of(
                "request_id", requestId,
                "injection", request.run().injection(),
                "project", json.writeValueAsString(p))));
        HttpResponse<String> response = http.send(
                github(API + harnessRepo + "/actions/workflows/" + WORKFLOW + "/dispatches")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            throw new IOException("dispatch -> " + response.statusCode() + " " + response.body());
        }
    }

    /** Total job time on the runner, excluding time spent queued. */
    private long runnerSeconds(long runId) throws IOException, InterruptedException {
        long total = 0;
        for (JsonNode job : get("/actions/runs/" + runId + "/jobs?per_page=100").path("jobs")) {
            String start = job.path("started_at").asText("");
            String end = job.path("completed_at").asText("");
            if (start.isEmpty() || end.isEmpty() || "null".equals(end)) continue;
            total += Math.max(0, Instant.parse(end).getEpochSecond() - Instant.parse(start).getEpochSecond());
        }
        return total;
    }

    private Path download(long runId, String requestId) throws IOException, InterruptedException {
        Path dir = workDir.resolve(requestId);
        Files.createDirectories(dir);
        JsonNode artifacts = get("/actions/runs/" + runId + "/artifacts").path("artifacts");
        if (artifacts.isEmpty()) return dir; // nothing uploaded: FGD will report the missing evidence

        HttpResponse<Void> redirect = http.send(
                github(artifacts.get(0).path("archive_download_url").asText()).build(),
                HttpResponse.BodyHandlers.discarding());
        String location = redirect.headers().firstValue("location")
                .orElseThrow(() -> new IOException("no artifact download location"));
        // The signed URL must be fetched without the GitHub token.
        HttpResponse<InputStream> zip = http.send(HttpRequest.newBuilder(URI.create(location)).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        if (zip.statusCode() != 200) throw new IOException("artifact download -> " + zip.statusCode());

        Path tar = dir.resolve("evidence.tar.gz");
        try (ZipInputStream in = new ZipInputStream(zip.body())) {
            for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                if ("evidence.tar.gz".equals(e.getName())) {
                    Files.copy(in, tar, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        // tar (unlike zip upload) preserves the modification times the stale-cache check needs.
        int exit = new ProcessBuilder("tar", "-xzf", tar.toString(), "-C", dir.toString())
                .inheritIO().start().waitFor();
        if (exit != 0) throw new IOException("tar exited with " + exit);
        return dir;
    }

    static List<String> failedTests(Path reports) throws Exception {
        List<String> failed = new ArrayList<>();
        if (!Files.isDirectory(reports)) return failed;
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        List<Path> files;
        try (Stream<Path> walk = Files.walk(reports)) {
            files = walk.filter(f -> f.toString().endsWith(".xml")).sorted().toList();
        }
        for (Path file : files) {
            try (InputStream in = Files.newInputStream(file)) {
                NodeList cases = factory.newDocumentBuilder().parse(in).getElementsByTagName("testcase");
                for (int i = 0; i < cases.getLength(); i++) {
                    Element test = (Element) cases.item(i);
                    if (test.getElementsByTagName("failure").getLength() > 0
                            || test.getElementsByTagName("error").getLength() > 0) {
                        failed.add(test.getAttribute("classname") + "#" + test.getAttribute("name"));
                    }
                }
            } catch (org.xml.sax.SAXException e) {
                // An unreadable report is FGD's finding; it names no failed test here.
            }
        }
        return failed;
    }
}

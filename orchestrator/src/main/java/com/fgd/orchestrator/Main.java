package com.fgd.orchestrator;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fgd.orchestrator.Model.*;
import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowExecutionAlreadyStarted;
import io.temporal.client.WorkflowOptions;
import io.temporal.serviceclient.WorkflowServiceStubs;
import io.temporal.worker.Worker;
import io.temporal.worker.WorkerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runs the planned logical runs one at a time, appending one record per run.
 *
 * Usage: Main &lt;projects.json&gt; &lt;plan.jsonl&gt; &lt;records.jsonl&gt; [known_flaky.json]
 * Environment: GITHUB_TOKEN, HARNESS_REPO (owner/name), HARNESS_REF, FGD_JAR.
 * Runs already present in records.jsonl are skipped, so an interrupted study can resume.
 */
public final class Main {

    private static final String QUEUE = "fgd-experiment";

    record Planned(String runId, Strategy strategy, int repetition, String injection, String project) {}

    public static void main(String[] args) throws IOException {
        if (args.length < 3) {
            System.err.println("usage: <projects.json> <plan.jsonl> <records.jsonl> [known_flaky.json]");
            System.exit(1);
        }
        ObjectMapper json = new ObjectMapper();
        Map<String, Project> projects = new HashMap<>();
        for (Project p : json.readValue(Path.of(args[0]).toFile(), new TypeReference<List<Project>>() {})) {
            projects.put(p.name(), p);
        }
        Map<String, List<String>> flaky = args.length > 3
                ? json.readValue(Path.of(args[3]).toFile(), new TypeReference<>() {})
                : Map.of();
        Path records = Path.of(args[2]);
        Set<String> done = new HashSet<>();
        if (Files.exists(records)) {
            for (String line : Files.readAllLines(records)) done.add(json.readTree(line).path("runId").asText());
        }

        WorkflowServiceStubs service = WorkflowServiceStubs.newLocalServiceStubs();
        WorkflowClient client = WorkflowClient.newInstance(service);
        WorkerFactory factory = WorkerFactory.newInstance(client);
        Worker worker = factory.newWorker(QUEUE);
        worker.registerWorkflowImplementationTypes(RunWorkflowImpl.class);
        worker.registerActivitiesImplementations(
                new CiActivity(env("HARNESS_REPO"), env("HARNESS_REF"), env("GITHUB_TOKEN"), Path.of("work")),
                new FgdActivity(Path.of(env("FGD_JAR"))));
        factory.start();

        for (String line : Files.readAllLines(Path.of(args[1]))) {
            Planned planned = json.readValue(line, Planned.class);
            if (done.contains(planned.runId())) continue;
            Project project = projects.get(planned.project());
            if (project == null) throw new IllegalArgumentException("Unknown project " + planned.project());

            RunWorkflow workflow = client.newWorkflowStub(RunWorkflow.class, WorkflowOptions.newBuilder()
                    .setTaskQueue(QUEUE).setWorkflowId(planned.runId()).build());
            RunRecord record;
            try {
                record = workflow.run(new RunRequest(planned.runId(), planned.strategy(),
                        planned.repetition(), planned.injection(), project,
                        flaky.getOrDefault(project.name(), List.of())));
            } catch (WorkflowExecutionAlreadyStarted e) {
                // The previous process stopped mid-run: wait for that execution instead.
                record = client.newUntypedWorkflowStub(planned.runId()).getResult(RunRecord.class);
            }
            Files.writeString(records, json.writeValueAsString(record) + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
        factory.shutdown();
        service.shutdown();
    }

    private static String env(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalStateException("Set " + name);
        return value;
    }
}

package com.fgd.orchestrator;

import com.fgd.orchestrator.Model.RunRecord;
import com.fgd.orchestrator.Model.RunRequest;
import io.temporal.workflow.WorkflowInterface;
import io.temporal.workflow.WorkflowMethod;

@WorkflowInterface
public interface RunWorkflow {
    @WorkflowMethod
    RunRecord run(RunRequest request);
}

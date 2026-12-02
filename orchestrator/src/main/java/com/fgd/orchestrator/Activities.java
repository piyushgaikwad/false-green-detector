package com.fgd.orchestrator;

import com.fgd.orchestrator.Model.AttemptRequest;
import com.fgd.orchestrator.Model.CiOutcome;
import com.fgd.orchestrator.Model.FgdResult;
import com.fgd.orchestrator.Model.RunRequest;
import io.temporal.activity.ActivityInterface;

public final class Activities {
    private Activities() {}

    @ActivityInterface
    public interface Ci {
        /** Triggers one CI execution, waits for it and fetches its evidence. */
        CiOutcome runCi(AttemptRequest request);
    }

    @ActivityInterface
    public interface Fgd {
        FgdResult verify(RunRequest run, String evidenceDir);
    }
}

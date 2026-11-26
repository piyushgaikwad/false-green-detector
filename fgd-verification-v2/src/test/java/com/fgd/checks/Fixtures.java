package com.fgd.checks;

import com.fgd.config.FGDConfig;
import com.fgd.core.CheckContext;
import com.fgd.core.VerificationSignal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

final class Fixtures {
    private Fixtures() {}

    static void write(Path dir, String name, String content) throws IOException {
        Path file = dir.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    static List<VerificationSignal> signals(VerificationCheck check, Path dir,
                                            Consumer<FGDConfig.Builder> customise) {
        FGDConfig.Builder b = FGDConfig.builder()
                .commitId("abc123")
                .artifactsDir(dir.toString())
                .logsPath(dir.resolve("ci.log").toString())
                .cacheMetaPath(dir.resolve("cache.json").toString());
        customise.accept(b);
        return check.run(new CheckContext(b.build())).signals();
    }

    static List<VerificationSignal> signals(VerificationCheck check, Path dir) {
        return signals(check, dir, b -> {});
    }
}

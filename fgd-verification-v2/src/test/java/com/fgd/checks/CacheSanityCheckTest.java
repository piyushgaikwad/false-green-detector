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

class CacheSanityCheckTest {

    @TempDir Path dir;

    private List<VerificationSignal> meta(String json) throws Exception {
        write(dir, "cache.json", json);
        return signals(new CacheSanityCheck(), dir);
    }

    @Test
    void passesWithoutCacheOrWithVerifiedHit() throws Exception {
        assertThat(signals(new CacheSanityCheck(), dir)).isEmpty();
        assertThat(meta("{\"hit\":false}")).isEmpty();
        assertThat(meta("{\"hit\":true,\"outputValid\":true}")).isEmpty();
    }

    @Test
    void flagsUnverifiedHitAndBadMetadata() throws Exception {
        assertThat(meta("{\"hit\":true}")).containsExactly(VerificationSignal.CACHE_SANITY_FAIL);
        assertThat(meta("garbage")).containsExactly(VerificationSignal.CACHE_SANITY_FAIL);
    }

    @Test
    void flagsArtifactOlderThanRun() throws Exception {
        write(dir, "a.bin", "data");
        Files.setLastModifiedTime(dir.resolve("a.bin"), FileTime.from(Instant.EPOCH));
        assertThat(signals(new CacheSanityCheck(), dir,
                b -> b.requiredArtifacts(List.of("a.bin")).runStartTime(Instant.now())))
                .containsExactly(VerificationSignal.CACHE_SANITY_FAIL);
    }
}

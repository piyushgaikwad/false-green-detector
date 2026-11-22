package com.fgd.checks;

import com.fgd.core.CheckContext;
import com.fgd.core.CheckResult;
import com.fgd.core.VerificationSignal;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Table 1 — Category: Artifact Integrity Failure.
 *
 * Validates that every required artifact listed in the FGD config:
 *   (a) exists on disk,
 *   (b) is non-empty,
 *   (c) meets the minimum size threshold (if configured),
 *   (d) reads cleanly if it is a zip-based or gzip archive, and
 *   (e) matches its ".sha256" sidecar (if present).
 *
 * Unlike v1, this check does NOT stop at the first missing file. It collects
 * violations across all required artifacts so the output JSON reflects the
 * complete failure picture.
 */
public final class ArtifactIntegrityCheck implements VerificationCheck {

    @Override
    public String name() {
        return "ArtifactIntegrityCheck";
    }

    @Override
    public CheckResult run(CheckContext ctx) {
        CheckResult.Builder result = CheckResult.builder(name());
        List<String> required = ctx.config().requiredArtifacts();

        for (String filename : required) {
            Path artifact = ctx.artifact(filename);

            if (!Files.exists(artifact)) {
                result.signal(VerificationSignal.MISSING_ARTIFACT)
                      .detail("missing_artifact", filename);
                continue;
            }

            try {
                long size = Files.size(artifact);
                result.detail("artifact_size_bytes_" + filename, size);

                if (size == 0) {
                    result.signal(VerificationSignal.EMPTY_ARTIFACT)
                          .detail("empty_artifact", filename);
                    continue;
                }

                long minBytes = ctx.config().minArtifactBytes();
                if (minBytes > 0 && size < minBytes) {
                    result.signal(VerificationSignal.CORRUPT_ARTIFACT)
                          .detail("undersized_artifact", filename)
                          .detail("expected_min_bytes", minBytes)
                          .detail("actual_bytes", size);
                }

                verifyArchive(artifact);
                verifyChecksum(artifact, result);

            } catch (Exception e) {
                result.signal(VerificationSignal.CORRUPT_ARTIFACT)
                      .detail("artifact_io_error_" + filename, e.getMessage());
            }
        }

        return result.build();
    }

    /** Reads the whole archive; throws if it is truncated or corrupted. */
    private static void verifyArchive(Path artifact) throws IOException {
        String name = artifact.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".zip") || name.endsWith(".jar")
                || name.endsWith(".war") || name.endsWith(".whl")) {
            try (ZipFile zip = new ZipFile(artifact.toFile())) {
                for (ZipEntry entry : Collections.list(zip.entries())) {
                    CRC32 crc = new CRC32();
                    try (InputStream in = new CheckedInputStream(zip.getInputStream(entry), crc)) {
                        in.transferTo(OutputStream.nullOutputStream());
                    }
                    if (entry.getCrc() != -1 && entry.getCrc() != crc.getValue()) {
                        throw new IOException("CRC mismatch in " + entry.getName());
                    }
                }
            }
        } else if (name.endsWith(".gz") || name.endsWith(".tgz")) {
            try (InputStream in = new GZIPInputStream(Files.newInputStream(artifact))) {
                in.transferTo(OutputStream.nullOutputStream());
            }
        }
    }

    /** Verifies against a sha256sum-style "<file>.sha256" sidecar, when one exists. */
    private static void verifyChecksum(Path artifact, CheckResult.Builder result) throws Exception {
        Path sidecar = artifact.resolveSibling(artifact.getFileName() + ".sha256");
        if (!Files.exists(sidecar)) return;

        String expected = Files.readString(sidecar).trim().split("\\s+")[0];
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new DigestInputStream(Files.newInputStream(artifact), digest)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
        if (!HexFormat.of().formatHex(digest.digest()).equalsIgnoreCase(expected)) {
            result.signal(VerificationSignal.CORRUPT_ARTIFACT)
                  .detail("checksum_mismatch", artifact.getFileName().toString());
        }
    }
}

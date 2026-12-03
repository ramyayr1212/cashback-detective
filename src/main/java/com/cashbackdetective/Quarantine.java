package com.cashbackdetective;

import static com.cashbackdetective.LedgerModels.Format;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
class Quarantine {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(Quarantine.class);
    private final Path directory;
    private final long maxBytes;
    private final byte[] key;

    Quarantine(@Value("${cashback.data-dir}") Path root, @Value("${cashback.max-upload-bytes}") long maxBytes)
            throws IOException {
        if (maxBytes < 1 || maxBytes > 10_000_000) {
            throw new IllegalArgumentException("Invalid upload byte limit");
        }
        this.maxBytes = maxBytes;
        directory = root.toAbsolutePath().normalize().resolve("quarantine");
        var ownerOnly = PosixFilePermissions.fromString("rwx------");
        if (Files.isSymbolicLink(root) || Files.isSymbolicLink(directory)) {
            throw new IOException("Invalid private storage");
        }
        Files.createDirectories(directory, PosixFilePermissions.asFileAttribute(ownerOnly));
        Files.setPosixFilePermissions(directory, ownerOnly);
        var file = directory.resolve(".digest-key");
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            var generated = new byte[32];
            new SecureRandom().nextBytes(generated);
            var temp = Files.createTempFile(directory, ".key-", null);
            try {
                Files.write(temp, generated);
                try {
                    Files.createLink(file, temp);
                } catch (FileAlreadyExistsException concurrentInitialization) {
                    // A second process created the key before this one published it.
                }
            } finally {
                Files.deleteIfExists(temp);
            }
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Invalid private storage key");
        }
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        key = Files.readAllBytes(file);
        if (key.length != 32) {
            throw new IOException("Invalid private storage key");
        }
    }

    record Staged(String digest, Format format) {}

    Staged stage(UUID id, UUID card, MultipartFile upload) {
        if (upload.isEmpty()) {
            throw ApiError.invalid("EMPTY_UPLOAD");
        }
        if (upload.getSize() > maxBytes) {
            throw new ApiError(HttpStatus.PAYLOAD_TOO_LARGE, "UPLOAD_LIMIT");
        }
        String name = upload.getOriginalFilename() == null ? "" : upload.getOriginalFilename().toLowerCase(Locale.ROOT);
        Format format;
        if (name.endsWith(".csv")) {
            format = Format.CSV;
        } else if (name.endsWith(".xlsx")) {
            format = Format.XLSX;
        } else if (name.endsWith(".pdf")) {
            format = Format.PDF;
        } else {
            throw unsupported();
        }
        try (var input = new java.io.BufferedInputStream(upload.getInputStream())) {
            input.mark(8);
            var start = input.readNBytes(8);
            input.reset();
            var startText = new String(start, StandardCharsets.US_ASCII);
            var suppliedType = upload.getContentType();
            boolean typeOk = suppliedType == null || suppliedType.equals("application/octet-stream") || switch (format) {
                case PDF -> suppliedType.equals("application/pdf");
                case XLSX -> suppliedType.equals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
                case CSV -> suppliedType.equals("text/csv") || suppliedType.equals("text/plain");
            };
            boolean magicOk = switch (format) {
                case PDF -> startText.startsWith("%PDF-");
                case XLSX -> startText.startsWith("PK\003\004");
                case CSV -> !startText.startsWith("PK") && !startText.startsWith("%PDF-") &&
                        !startText.contains("\0");
            };
            if (!typeOk || !magicOk) {
                throw unsupported();
            }
            var hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(key, "HmacSHA256"));
            hmac.update(card.toString().getBytes(StandardCharsets.US_ASCII));
            Files.createFile(path(id), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            try (var output = Files.newOutputStream(path(id))) {
                byte[] buffer = new byte[8192];
                long size = 0;
                for (int read; (read = input.read(buffer)) != -1;) {
                    size += read;
                    if (size > maxBytes) {
                        throw new ApiError(HttpStatus.PAYLOAD_TOO_LARGE, "UPLOAD_LIMIT");
                    }
                    output.write(buffer, 0, read);
                    hmac.update(buffer, 0, read);
                }
            }
            return new Staged(HexFormat.of().formatHex(hmac.doFinal()), format);
        } catch (ApiError error) {
            remove(id);
            throw error;
        } catch (IOException | GeneralSecurityException error) {
            remove(id);
            throw new ApiError(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE");
        }
    }

    Path path(UUID id) { return directory.resolve(id + ".upload"); }

    void remove(UUID id) {
        try {
            Files.deleteIfExists(path(id));
        } catch (IOException error) {
            LOG.warn("Quarantine cleanup failed for import {}", id);
        }
    }

    void sweep(java.util.function.Predicate<UUID> stillQueued) {
        var cutoff = Instant.now().minus(1, ChronoUnit.DAYS);
        try (var files = Files.newDirectoryStream(directory, "*.upload")) {
            for (var file : files) {
                var name = file.getFileName().toString();
                UUID id;
                try {
                    id = UUID.fromString(name.substring(0, name.length() - ".upload".length()));
                } catch (IllegalArgumentException invalidName) {
                    continue;
                }
                if (Files.getLastModifiedTime(file, LinkOption.NOFOLLOW_LINKS).toInstant().isBefore(cutoff)
                        && !stillQueued.test(id)) {
                    remove(id);
                }
            }
        } catch (IOException error) {
            LOG.warn("Quarantine sweep failed");
        }
    }

    private static ApiError unsupported() {
        return new ApiError(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_FORMAT");
    }
}

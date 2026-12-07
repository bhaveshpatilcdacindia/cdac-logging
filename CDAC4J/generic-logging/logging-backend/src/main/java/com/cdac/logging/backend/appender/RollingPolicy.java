package com.cdac.logging.backend.appender;

import com.cdac.logging.core.configuration.RollingPolicyConfig;
import com.cdac.logging.exception.LoggingException;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;

/**
 * Evaluates size-based and date-based rolling policies for {@link RollingFileAppender}.
 */
public final class RollingPolicy {

    private final long maxFileSizeBytes;
    private final int maxHistory;
    private final String fileNamePattern;
    private final boolean rollOnDate;

    public RollingPolicy(long maxFileSizeBytes, int maxHistory, String fileNamePattern, boolean rollOnDate) {
        this.maxFileSizeBytes = maxFileSizeBytes > 0 ? maxFileSizeBytes : 10L * 1024 * 1024;
        this.maxHistory = maxHistory > 0 ? maxHistory : 5;
        this.fileNamePattern = fileNamePattern;
        this.rollOnDate = rollOnDate;
    }

    public static RollingPolicy fromConfig(RollingPolicyConfig config) {
        RollingPolicyConfig effective = config != null ? config : RollingPolicyConfig.defaults();
        return new RollingPolicy(
                parseByteSize(effective.maxFileSize()),
                effective.maxHistory(),
                effective.fileNamePattern(),
                effective.rollOnDate()
        );
    }

    public long getMaxFileSizeBytes() {
        return maxFileSizeBytes;
    }

    public int getMaxHistory() {
        return maxHistory;
    }

    public boolean isRollOnDate() {
        return rollOnDate;
    }

    public Path resolveArchivePath(Path activeFile, int index, LocalDate date) {
        Objects.requireNonNull(activeFile, "activeFile must not be null");
        String pattern = fileNamePattern;
        if (pattern == null || pattern.isBlank()) {
            String fileName = activeFile.getFileName().toString();
            int dot = fileName.lastIndexOf('.');
            String stem = dot > 0 ? fileName.substring(0, dot) : fileName;
            String ext = dot > 0 ? fileName.substring(dot) : "";
            String archiveName = stem + "-" + index + ext;
            Path parent = activeFile.getParent();
            return parent == null ? Path.of(archiveName) : parent.resolve(archiveName);
        }

        String resolved = pattern.replace("%i", String.valueOf(index));
        int dateStart = resolved.indexOf("%d{");
        if (dateStart >= 0) {
            int dateEnd = resolved.indexOf('}', dateStart + 3);
            if (dateEnd > dateStart) {
                String fmt = resolved.substring(dateStart + 3, dateEnd);
                String formattedDate = DateTimeFormatter.ofPattern(fmt).format(date);
                resolved = resolved.substring(0, dateStart) + formattedDate + resolved.substring(dateEnd + 1);
            }
        }
        return Path.of(resolved);
    }

    public static long parseByteSize(String raw) {
        if (raw == null || raw.isBlank()) {
            return 10L * 1024 * 1024;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        long multiplier = 1L;
        String numberPart = normalized;
        if (normalized.endsWith("GB")) {
            multiplier = 1024L * 1024L * 1024L;
            numberPart = normalized.substring(0, normalized.length() - 2);
        } else if (normalized.endsWith("MB")) {
            multiplier = 1024L * 1024L;
            numberPart = normalized.substring(0, normalized.length() - 2);
        } else if (normalized.endsWith("KB")) {
            multiplier = 1024L;
            numberPart = normalized.substring(0, normalized.length() - 2);
        } else if (normalized.endsWith("B")) {
            multiplier = 1L;
            numberPart = normalized.substring(0, normalized.length() - 1);
        }
        try {
            long value = Long.parseLong(numberPart.trim());
            if (value <= 0) {
                throw new LoggingException("maxFileSize must be positive: " + raw);
            }
            return value * multiplier;
        } catch (NumberFormatException ex) {
            throw new LoggingException("Invalid maxFileSize value: " + raw, ex);
        }
    }
}

package com.cdac.logging.backend.appender;

import com.cdac.logging.LogEvent;
import com.cdac.logging.backend.layout.Layout;
import com.cdac.logging.backend.layout.PatternLayout;
import com.cdac.logging.exception.LoggingException;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe {@link Appender} implementing size-based and date-based log rollover
 * with bounded archive history retention.
 */
public final class RollingFileAppender implements Appender {

    private final String name;
    private final Path filePath;
    private final Layout layout;
    private final RollingPolicy rollingPolicy;
    private final boolean append;
    private final ReentrantLock writeLock = new ReentrantLock();

    private volatile boolean started;
    private BufferedWriter writer;
    private long currentBytes;
    private LocalDate activeDate;

    public RollingFileAppender(Path filePath, Layout layout, RollingPolicy rollingPolicy) {
        this("ROLLING_FILE", filePath, layout, rollingPolicy, true);
    }

    public RollingFileAppender(String name,
                               Path filePath,
                               Layout layout,
                               RollingPolicy rollingPolicy,
                               boolean append) {
        this.name = Objects.requireNonNull(name, "name must not be null");
        this.filePath = Objects.requireNonNull(filePath, "filePath must not be null");
        this.layout = layout != null ? layout : new PatternLayout();
        this.rollingPolicy = Objects.requireNonNull(rollingPolicy, "rollingPolicy must not be null");
        this.append = append;
    }

    public Path getFilePath() {
        return filePath;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Layout getLayout() {
        return layout;
    }

    @Override
    public void start() {
        writeLock.lock();
        try {
            if (started) {
                return;
            }
            Path parent = filePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            StandardOpenOption writeOption = append
                    ? StandardOpenOption.APPEND
                    : StandardOpenOption.TRUNCATE_EXISTING;
            this.writer = Files.newBufferedWriter(
                    filePath,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    writeOption);
            this.currentBytes = append && Files.exists(filePath) ? Files.size(filePath) : 0L;
            this.activeDate = LocalDate.now();
            this.started = true;
        } catch (IOException ex) {
            throw new LoggingException("Failed to open rolling log file: " + filePath, ex);
        } finally {
            writeLock.unlock();
        }
    }

    @Override
    public void stop() {
        writeLock.lock();
        try {
            started = false;
            closeWriterQuietly();
        } finally {
            writeLock.unlock();
        }
    }

    @Override
    public boolean isStarted() {
        return started;
    }

    @Override
    public void append(LogEvent event) {
        if (!started || event == null) {
            return;
        }
        String formatted = layout.format(event);
        byte[] bytes = formatted.getBytes(StandardCharsets.UTF_8);

        writeLock.lock();
        try {
            if (!started || writer == null) {
                return;
            }
            LocalDate today = LocalDate.now();
            boolean sizeExceeded = currentBytes > 0 && (currentBytes + bytes.length) > rollingPolicy.getMaxFileSizeBytes();
            boolean dateRolled = rollingPolicy.isRollOnDate() && !today.equals(activeDate);
            if (sizeExceeded || dateRolled) {
                rollover(today);
            }
            writer.write(formatted);
            writer.flush();
            currentBytes += bytes.length;
        } catch (IOException ex) {
            System.err.println("[generic-logging] Failed writing to rolling log file '" + filePath + "': " + ex.getMessage());
        } finally {
            writeLock.unlock();
        }
    }

    private void rollover(LocalDate newDate) throws IOException {
        closeWriterQuietly();

        int maxHistory = rollingPolicy.getMaxHistory();
        Path oldest = rollingPolicy.resolveArchivePath(filePath, maxHistory, activeDate);
        Files.deleteIfExists(oldest);

        for (int i = maxHistory - 1; i >= 1; i--) {
            Path src = rollingPolicy.resolveArchivePath(filePath, i, activeDate);
            Path dst = rollingPolicy.resolveArchivePath(filePath, i + 1, activeDate);
            if (Files.exists(src)) {
                Path dstParent = dst.getParent();
                if (dstParent != null) {
                    Files.createDirectories(dstParent);
                }
                Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING);
            }
        }

        if (Files.exists(filePath)) {
            Path firstBackup = rollingPolicy.resolveArchivePath(filePath, 1, activeDate);
            Path backupParent = firstBackup.getParent();
            if (backupParent != null) {
                Files.createDirectories(backupParent);
            }
            Files.move(filePath, firstBackup, StandardCopyOption.REPLACE_EXISTING);
        }

        this.writer = Files.newBufferedWriter(
                filePath,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING);
        this.currentBytes = 0L;
        this.activeDate = newDate;
    }

    private void closeWriterQuietly() {
        if (writer != null) {
            try {
                writer.flush();
                writer.close();
            } catch (IOException ex) {
                System.err.println("[generic-logging] Failed to close rolling file '" + filePath + "': " + ex.getMessage());
            } finally {
                writer = null;
            }
        }
    }
}

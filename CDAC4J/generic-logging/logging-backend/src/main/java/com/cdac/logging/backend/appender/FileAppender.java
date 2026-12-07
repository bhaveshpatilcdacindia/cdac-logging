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
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe {@link Appender} writing formatted log events to a local file,
 * automatically creating parent directories on startup.
 */
public final class FileAppender implements Appender {

    private final String name;
    private final Path filePath;
    private final Layout layout;
    private final boolean append;
    private final ReentrantLock writeLock = new ReentrantLock();
    private volatile boolean started;
    private BufferedWriter writer;

    public FileAppender(Path filePath, Layout layout) {
        this("FILE", filePath, layout, true);
    }

    public FileAppender(String name, Path filePath, Layout layout, boolean append) {
        this.name = Objects.requireNonNull(name, "name must not be null");
        this.filePath = Objects.requireNonNull(filePath, "filePath must not be null");
        this.layout = layout != null ? layout : new PatternLayout();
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
            this.started = true;
        } catch (IOException ex) {
            throw new LoggingException("Failed to open log file: " + filePath, ex);
        } finally {
            writeLock.unlock();
        }
    }

    @Override
    public void stop() {
        writeLock.lock();
        try {
            started = false;
            if (writer != null) {
                writer.flush();
                writer.close();
                writer = null;
            }
        } catch (IOException ex) {
            System.err.println("[generic-logging] Failed to close FileAppender '" + filePath + "': " + ex.getMessage());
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
        writeLock.lock();
        try {
            if (!started || writer == null) {
                return;
            }
            writer.write(formatted);
            writer.flush();
        } catch (IOException ex) {
            System.err.println("[generic-logging] Failed writing to log file '" + filePath + "': " + ex.getMessage());
        } finally {
            writeLock.unlock();
        }
    }
}

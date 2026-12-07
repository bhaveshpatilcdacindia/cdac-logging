package com.cdac.logging.backend;

import com.cdac.logging.LogLevel;
import com.cdac.logging.MDC;
import com.cdac.logging.Marker;
import com.cdac.logging.backend.appender.ConsoleAppender;
import com.cdac.logging.backend.appender.FileAppender;
import com.cdac.logging.backend.formatter.MessageFormatter;
import com.cdac.logging.backend.layout.PatternLayout;
import com.cdac.logging.core.event.DefaultLogEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackendFormattingAndAppenderTest {

    @Test
    void formatsPlaceholdersAndEscapes() {
        assertEquals("User alice logged in from 127.0.0.1",
                MessageFormatter.format("User {} logged in from {}", new Object[]{"alice", "127.0.0.1"}));
        assertEquals("Literal {} and value 42",
                MessageFormatter.format("Literal \\{} and value {}", new Object[]{42}));
    }

    @Test
    void rendersPatternLayoutAndAppendsToConsoleAndFile(@TempDir Path tempDir) throws Exception {
        PatternLayout layout = new PatternLayout("%d{yyyy-MM-dd} [%level] [%thread] %logger [%marker] [%mdc{req}] - %msg%n");
        DefaultLogEvent event = DefaultLogEvent.builder()
                .timestamp(Instant.parse("2026-11-26T12:00:00Z"))
                .level(LogLevel.INFO)
                .loggerName("Application")
                .threadName("main")
                .marker(Marker.of("HTTP"))
                .mdcContext(Map.of("req", "42"))
                .message("Started on port {}")
                .arguments(8080)
                .build();

        ByteArrayOutputStream consoleBytes = new ByteArrayOutputStream();
        ConsoleAppender consoleAppender = new ConsoleAppender("CONSOLE", layout, new PrintStream(consoleBytes, true, StandardCharsets.UTF_8));
        consoleAppender.start();
        consoleAppender.append(event);
        consoleAppender.stop();

        String consoleOut = consoleBytes.toString(StandardCharsets.UTF_8);
        assertTrue(consoleOut.contains("[INFO] [main] Application [HTTP] [42] - Started on port 8080"));

        Path logFile = tempDir.resolve("nested/app.log");
        FileAppender fileAppender = new FileAppender(logFile, layout);
        fileAppender.start();
        fileAppender.append(event);
        fileAppender.stop();

        String fileContent = Files.readString(logFile, StandardCharsets.UTF_8);
        assertEquals(consoleOut, fileContent);
        MDC.clear();
    }
}

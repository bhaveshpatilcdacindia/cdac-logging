package com.cdac.logging.backend;

import com.cdac.logging.LogEvent;
import com.cdac.logging.LogLevel;
import com.cdac.logging.Marker;
import com.cdac.logging.backend.appender.Appender;
import com.cdac.logging.backend.appender.RollingFileAppender;
import com.cdac.logging.backend.appender.RollingPolicy;
import com.cdac.logging.backend.config.BackendConfigurer;
import com.cdac.logging.backend.config.PluginRegistry;
import com.cdac.logging.backend.layout.JsonLayout;
import com.cdac.logging.backend.layout.Layout;
import com.cdac.logging.backend.layout.PatternLayout;
import com.cdac.logging.core.LoggingManager;
import com.cdac.logging.core.configuration.ConfigurationLoader;
import com.cdac.logging.core.configuration.LoggingConfiguration;
import com.cdac.logging.core.event.DefaultLogEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonAndRollingFileTest {

    @Test
    void formatsCanonicalJsonEvent() {
        JsonLayout layout = new JsonLayout();
        DefaultLogEvent event = DefaultLogEvent.builder()
                .timestamp(Instant.parse("2026-11-28T06:00:00Z"))
                .level(LogLevel.ERROR)
                .loggerName("com.cdac.OrderService")
                .threadName("main")
                .correlationId("corr-1")
                .marker(Marker.of("BILLING"))
                .mdcContext(Map.of("correlationId", "corr-1"))
                .fields(Map.of("amount", 100, "retry", false))
                .message("Order {} failed")
                .arguments("ord-1")
                .throwable(new IllegalStateException("timeout"))
                .build();

        String json = layout.format(event).trim();
        assertTrue(json.contains("\"schemaVersion\":\"1.0\""));
        assertTrue(json.contains("\"timestamp\":\"2026-11-28T06:00:00Z\""));
        assertTrue(json.contains("\"level\":\"ERROR\""));
        assertTrue(json.contains("\"message\":\"Order ord-1 failed\""));
        assertTrue(json.contains("\"template\":\"Order {} failed\""));
        assertTrue(json.contains("\"correlationId\":\"corr-1\""));
        assertTrue(json.contains("\"marker\":\"BILLING\""));
        assertTrue(json.contains("\"amount\":100"));
        assertTrue(json.contains("\"type\":\"IllegalStateException\""));
        assertTrue(json.contains("\"language\":\"java\""));
    }

    @Test
    void rollsFilesBySizeAndHonorsMaxHistory(@TempDir Path tempDir) throws Exception {
        Path active = tempDir.resolve("app.log");
        RollingPolicy policy = new RollingPolicy(
                130,
                2,
                tempDir.resolve("app-%i.log").toString(),
                false);
        RollingFileAppender appender = new RollingFileAppender(
                "ROLL",
                active,
                new PatternLayout("[%level] %logger - %msg%n"),
                policy,
                false);
        appender.start();
        for (int i = 1; i <= 5; i++) {
            appender.append(DefaultLogEvent.builder()
                    .level(LogLevel.INFO)
                    .loggerName("Roll")
                    .message("Message number " + i + " padding for rollover test")
                    .build());
        }
        appender.stop();

        assertTrue(Files.exists(active));
        assertTrue(Files.exists(tempDir.resolve("app-1.log")));
        assertTrue(Files.exists(tempDir.resolve("app-2.log")));
        assertFalse(Files.exists(tempDir.resolve("app-3.log")));
    }

    @Test
    void supportsCustomAppenderPluginRegistration() {
        List<String> captured = new ArrayList<>();
        PluginRegistry.registerAppender("memory-test", (cfg, layout) -> new Appender() {
            private boolean started;

            @Override
            public String getName() {
                return cfg.name();
            }

            @Override
            public Layout getLayout() {
                return layout;
            }

            @Override
            public void start() {
                started = true;
            }

            @Override
            public void stop() {
                started = false;
            }

            @Override
            public boolean isStarted() {
                return started;
            }

            @Override
            public void append(LogEvent event) {
                captured.add(layout.format(event).trim());
            }
        });

        LoggingConfiguration cfg = ConfigurationLoader.loadYamlString("""
                schemaVersion: 1
                logging:
                  level: INFO
                  appenders:
                    mem:
                      type: memory-test
                      layout: pattern
                      pattern: "%level:%msg"
                """);
        LoggingManager manager = new LoggingManager(cfg);
        BackendConfigurer.configure(manager, cfg);
        manager.getLogger("Custom").info("hello plugin");
        assertEquals(List.of("INFO:hello plugin"), captured);
        manager.shutdown();
    }
}

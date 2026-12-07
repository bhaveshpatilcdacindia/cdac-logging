package com.cdac.logging.core;

import com.cdac.logging.LogEvent;
import com.cdac.logging.LogLevel;
import com.cdac.logging.Logger;
import com.cdac.logging.MDC;
import com.cdac.logging.Marker;
import com.cdac.logging.core.configuration.ConfigurationLoader;
import com.cdac.logging.core.configuration.LoggingConfiguration;
import com.cdac.logging.core.filter.FieldFilter;
import com.cdac.logging.core.filter.MarkerFilter;
import com.cdac.logging.core.processor.CorrelationProcessor;
import com.cdac.logging.core.processor.RedactProcessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class YamlAndProcessorTest {

    @AfterEach
    void cleanup() {
        MDC.clear();
    }

    @Test
    void parsesYamlWithLoggersProcessorsFiltersAndRollingPolicy() {
        String yaml = """
                schemaVersion: 1
                logging:
                  level: WARN
                  correlationKey: requestId
                  loggers:
                    com.cdac.auth: DEBUG
                  processors:
                    - type: correlation
                    - type: redact
                      redactKeys: ["password", "token"]
                      mask: "***"
                  filters:
                    - type: level
                    - type: marker
                      marker: NOISE
                      mode: DENY
                  appenders:
                    rolling:
                      type: rolling-file
                      enabled: true
                      level: INFO
                      layout: json
                      filePath: logs/out.log
                      rollingPolicy:
                        maxFileSize: 5MB
                        maxHistory: 3
                        rollOnDate: true
                """;

        LoggingConfiguration cfg = ConfigurationLoader.loadYamlString(yaml);
        assertEquals(LogLevel.WARN, cfg.getRootLevel());
        assertEquals(LogLevel.DEBUG, cfg.getLevel("com.cdac.auth.TokenService"));
        assertEquals("requestId", cfg.getCorrelationKey());
        assertEquals(2, cfg.getProcessorConfigs().size());
        assertEquals(List.of("password", "token"), cfg.getProcessorConfigs().get(1).getStringList("redactKeys"));
        assertEquals(1, cfg.getAppenderConfigs().size());
        assertEquals("rolling-file", cfg.getAppenderConfigs().get(0).type());
        assertEquals("5MB", cfg.getAppenderConfigs().get(0).rollingPolicy().maxFileSize());
        assertEquals(3, cfg.getAppenderConfigs().get(0).rollingPolicy().maxHistory());
        assertTrue(cfg.getAppenderConfigs().get(0).rollingPolicy().rollOnDate());
    }

    @Test
    void executesProcessorsAndFiltersInPipelineOrder() {
        LoggingConfiguration cfg = ConfigurationLoader.loadYamlString("""
                schemaVersion: 1
                logging:
                  level: INFO
                  correlationKey: requestId
                """);
        LoggingManager manager = new LoggingManager(cfg);
        manager.getContext().addProcessor(new CorrelationProcessor("requestId"));
        manager.getContext().addProcessor(new RedactProcessor(List.of("password"), "***"));
        manager.getContext().addFilter(new MarkerFilter("NOISE", MarkerFilter.Mode.DENY));
        manager.getContext().addFilter(new FieldFilter("env", "prod", MarkerFilter.Mode.ALLOW));

        List<LogEvent> captured = new ArrayList<>();
        manager.getContext().addHandler(captured::add);

        Logger logger = manager.getLogger("com.cdac.Auth");
        MDC.put("requestId", "req-99");
        logger.atInfo().marker(Marker.of("NOISE")).field("env", "prod").log("dropped by marker");
        logger.atInfo().field("env", "dev").log("dropped by field");
        logger.atInfo()
                .marker(Marker.of("AUDIT"))
                .fields(Map.of("env", "prod", "password", "hunter2"))
                .log("accepted {}", "ok");

        assertEquals(1, captured.size());
        LogEvent event = captured.get(0);
        assertEquals("req-99", event.getCorrelationId());
        assertEquals("***", event.getFields().get("password"));
        manager.shutdown();
    }
}

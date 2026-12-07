package com.cdac.logging.distribution;

import com.cdac.logging.LogLevel;
import com.cdac.logging.Logger;
import com.cdac.logging.LoggerFactory;
import com.cdac.logging.MDC;
import com.cdac.logging.backend.GenericLoggingProvider;
import com.cdac.logging.core.configuration.DefaultConfiguration;
import com.cdac.logging.spi.LoggingProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DistributionIntegrationTest {

    @Test
    void discoversGenericLoggingProviderAndLogsEndToEnd(@TempDir Path tempDir) throws Exception {
        LoggingProvider provider = LoggerFactory.getProvider();
        GenericLoggingProvider backendProvider = assertInstanceOf(GenericLoggingProvider.class, provider);
        assertEquals("generic-logging-backend", backendProvider.getName());

        Path logFile = tempDir.resolve("integration.log");
        backendProvider.reconfigure(DefaultConfiguration.builder()
                .rootLevel(LogLevel.DEBUG)
                .appender("CONSOLE,FILE")
                .filePath(logFile.toString())
                .build());

        Logger logger = LoggerFactory.getLogger(DistributionIntegrationTest.class);
        try (MDC.CloseableEntry ignored = MDC.putCloseable("user", "tester")) {
            logger.debug("Integration debug message {}", 1);
            logger.error("Simulated failure", new IllegalArgumentException("bad input"));
        }

        String content = Files.readString(logFile);
        assertTrue(content.contains("[DEBUG]"));
        assertTrue(content.contains("Integration debug message 1"));
        assertTrue(content.contains("Simulated failure"));
        assertTrue(content.contains("IllegalArgumentException: bad input"));
    }
}

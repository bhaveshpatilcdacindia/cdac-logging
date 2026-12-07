package com.cdac.logging;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogLevelTest {

    @Test
    void respectsThresholdOrdering() {
        assertFalse(LogLevel.DEBUG.isEnabledFor(LogLevel.INFO));
        assertTrue(LogLevel.INFO.isEnabledFor(LogLevel.INFO));
        assertTrue(LogLevel.WARN.isEnabledFor(LogLevel.INFO));
        assertTrue(LogLevel.ERROR.isEnabledFor(LogLevel.INFO));
        assertFalse(LogLevel.ERROR.isEnabledFor(LogLevel.OFF));
        assertFalse(LogLevel.OFF.isEnabledFor(LogLevel.TRACE));
    }

    @Test
    void parsesCaseInsensitivelyWithFallback() {
        assertEquals(LogLevel.DEBUG, LogLevel.parse(" debug ", LogLevel.INFO));
        assertEquals(LogLevel.INFO, LogLevel.parse("unknown", LogLevel.INFO));
        assertEquals(LogLevel.WARN, LogLevel.parse(null, LogLevel.WARN));
    }

    @Test
    void fallsBackToNopProviderWhenNoSpiImplementationPresent() {
        LoggerFactory.reset();
        Logger logger = LoggerFactory.getLogger(LogLevelTest.class);
        assertEquals(LogLevelTest.class.getName(), logger.getName());
        assertEquals("nop", LoggerFactory.getProvider().getName());
        assertFalse(logger.isInfoEnabled());
        logger.info("Should safely no-op");
    }

    @Test
    void validatesNullOrBlankLoggerNames() {
        assertThrows(NullPointerException.class, () -> LoggerFactory.getLogger((Class<?>) null));
        assertThrows(IllegalArgumentException.class, () -> LoggerFactory.getLogger("   "));
    }
}

package com.cdac.logging.core;

import com.cdac.logging.LogEvent;
import com.cdac.logging.LogLevel;
import com.cdac.logging.Logger;
import com.cdac.logging.MDC;
import com.cdac.logging.Marker;
import com.cdac.logging.core.configuration.ConfigurationLoader;
import com.cdac.logging.core.configuration.DefaultConfiguration;
import com.cdac.logging.core.configuration.LoggingConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreLoggingLifecycleTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void resolvesPackagePrefixLevelsFromProperties() {
        Properties props = new Properties();
        props.setProperty("logging.level", "WARN");
        props.setProperty("logging.level.com.example", "INFO");
        props.setProperty("logging.level.com.example.db", "TRACE");

        LoggingConfiguration config = ConfigurationLoader.fromProperties(props);
        assertEquals(LogLevel.WARN, config.getRootLevel());
        assertEquals(LogLevel.TRACE, config.getLevel("com.example.db.UserRepo"));
        assertEquals(LogLevel.INFO, config.getLevel("com.example.web.Controller"));
        assertEquals(LogLevel.WARN, config.getLevel("org.other.Service"));
    }

    @Test
    void cachesLoggersAndDispatchesFilteredEventsWithMdcAndTrailingThrowable() {
        LoggingConfiguration config = DefaultConfiguration.builder()
                .rootLevel(LogLevel.INFO)
                .build();
        LoggingManager manager = new LoggingManager(config);
        List<LogEvent> captured = new ArrayList<>();
        manager.getContext().addHandler(captured::add);

        Logger l1 = manager.getLogger("com.generic.Sample");
        Logger l2 = manager.getLogger("com.generic.Sample");
        assertSame(l1, l2);

        assertFalse(l1.isDebugEnabled());
        assertTrue(l1.isInfoEnabled());

        l1.debug("Should be filtered out");
        MDC.put("req", "r-1");
        RuntimeException boom = new RuntimeException("boom");
        l1.log(LogLevel.ERROR, Marker.of("ALERT"), "Failed for user {}", "alice", boom);

        assertEquals(1, captured.size());
        LogEvent event = captured.get(0);
        assertEquals(LogLevel.ERROR, event.getLevel());
        assertEquals("ALERT", event.getMarker().getName());
        assertEquals("r-1", event.getMdcContext().get("req"));
        assertEquals(1, event.getArguments().length);
        assertEquals("alice", event.getArguments()[0]);
        assertNotNull(event.getThrowable());
        assertEquals("boom", event.getThrowable().getMessage());

        manager.shutdown();
    }
}

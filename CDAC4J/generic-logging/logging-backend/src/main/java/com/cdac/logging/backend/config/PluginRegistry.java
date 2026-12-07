package com.cdac.logging.backend.config;

import com.cdac.logging.backend.appender.Appender;
import com.cdac.logging.backend.appender.ConsoleAppender;
import com.cdac.logging.backend.appender.FileAppender;
import com.cdac.logging.backend.appender.RollingFileAppender;
import com.cdac.logging.backend.appender.RollingPolicy;
import com.cdac.logging.backend.layout.JsonLayout;
import com.cdac.logging.backend.layout.Layout;
import com.cdac.logging.backend.layout.PatternLayout;
import com.cdac.logging.core.configuration.AppenderConfig;
import com.cdac.logging.core.configuration.FilterConfig;
import com.cdac.logging.core.configuration.LoggingConfiguration;
import com.cdac.logging.core.configuration.ProcessorConfig;
import com.cdac.logging.core.filter.FieldFilter;
import com.cdac.logging.core.filter.LevelFilter;
import com.cdac.logging.core.filter.LogFilter;
import com.cdac.logging.core.filter.MarkerFilter;
import com.cdac.logging.core.processor.CorrelationProcessor;
import com.cdac.logging.core.processor.LogEventProcessor;
import com.cdac.logging.core.processor.RedactProcessor;
import com.cdac.logging.exception.LoggingException;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Extensible registry for custom appenders, layouts, filters, and event processors.
 */
public final class PluginRegistry {

    private static final Map<String, BiFunction<AppenderConfig, Layout, Appender>> APPENDER_FACTORIES =
            new ConcurrentHashMap<>();
    private static final Map<String, Function<AppenderConfig, Layout>> LAYOUT_FACTORIES =
            new ConcurrentHashMap<>();
    private static final Map<String, BiFunction<FilterConfig, LoggingConfiguration, LogFilter>> FILTER_FACTORIES =
            new ConcurrentHashMap<>();
    private static final Map<String, BiFunction<ProcessorConfig, LoggingConfiguration, LogEventProcessor>> PROCESSOR_FACTORIES =
            new ConcurrentHashMap<>();

    static {
        registerLayout("pattern", cfg -> new PatternLayout(cfg.pattern()));
        registerLayout("json", cfg -> new JsonLayout());

        registerAppender("console", (cfg, layout) -> new ConsoleAppender(cfg.name(), layout, System.out));
        registerAppender("file", (cfg, layout) ->
                new FileAppender(cfg.name(), Path.of(cfg.filePath()), layout, cfg.append()));
        registerAppender("rolling-file", (cfg, layout) ->
                new RollingFileAppender(cfg.name(), Path.of(cfg.filePath()), layout,
                        RollingPolicy.fromConfig(cfg.rollingPolicy()), cfg.append()));

        registerFilter("level", (cfg, rootCfg) -> new LevelFilter(rootCfg));
        registerFilter("marker", (cfg, rootCfg) -> new MarkerFilter(
                cfg.getString("marker", ""),
                MarkerFilter.Mode.valueOf(cfg.getString("mode", "ALLOW").toUpperCase(Locale.ROOT))));
        registerFilter("field", (cfg, rootCfg) -> new FieldFilter(
                cfg.getString("field", ""),
                cfg.getString("equals", null),
                MarkerFilter.Mode.valueOf(cfg.getString("mode", "ALLOW").toUpperCase(Locale.ROOT))));

        registerProcessor("correlation", (cfg, rootCfg) ->
                new CorrelationProcessor(rootCfg.getCorrelationKey()));
        registerProcessor("redact", (cfg, rootCfg) ->
                new RedactProcessor(cfg.getStringList("redactKeys"), cfg.getString("mask", "***")));
    }

    private PluginRegistry() {
    }

    public static void registerAppender(String type, BiFunction<AppenderConfig, Layout, Appender> factory) {
        APPENDER_FACTORIES.put(normalize(type), Objects.requireNonNull(factory, "factory must not be null"));
    }

    public static void registerLayout(String type, Function<AppenderConfig, Layout> factory) {
        LAYOUT_FACTORIES.put(normalize(type), Objects.requireNonNull(factory, "factory must not be null"));
    }

    public static void registerFilter(String type, BiFunction<FilterConfig, LoggingConfiguration, LogFilter> factory) {
        FILTER_FACTORIES.put(normalize(type), Objects.requireNonNull(factory, "factory must not be null"));
    }

    public static void registerProcessor(String type, BiFunction<ProcessorConfig, LoggingConfiguration, LogEventProcessor> factory) {
        PROCESSOR_FACTORIES.put(normalize(type), Objects.requireNonNull(factory, "factory must not be null"));
    }

    public static Layout createLayout(AppenderConfig config) {
        String key = normalize(config.layout());
        Function<AppenderConfig, Layout> factory = LAYOUT_FACTORIES.get(key);
        if (factory == null) {
            throw new LoggingException("Unsupported logging layout: " + config.layout());
        }
        return factory.apply(config);
    }

    public static Appender createAppender(AppenderConfig config, Layout layout) {
        String key = normalize(config.type());
        BiFunction<AppenderConfig, Layout, Appender> factory = APPENDER_FACTORIES.get(key);
        if (factory == null) {
            throw new LoggingException("Unsupported logging appender: " + config.type());
        }
        return factory.apply(config, layout);
    }

    public static LogFilter createFilter(FilterConfig config, LoggingConfiguration rootCfg) {
        String key = normalize(config.type());
        BiFunction<FilterConfig, LoggingConfiguration, LogFilter> factory = FILTER_FACTORIES.get(key);
        if (factory == null) {
            throw new LoggingException("Unsupported logging filter: " + config.type());
        }
        return factory.apply(config, rootCfg);
    }

    public static LogEventProcessor createProcessor(ProcessorConfig config, LoggingConfiguration rootCfg) {
        String key = normalize(config.type());
        BiFunction<ProcessorConfig, LoggingConfiguration, LogEventProcessor> factory = PROCESSOR_FACTORIES.get(key);
        if (factory == null) {
            throw new LoggingException("Unsupported logging processor: " + config.type());
        }
        return factory.apply(config, rootCfg);
    }

    private static String normalize(String type) {
        if (type == null || type.isBlank()) {
            throw new LoggingException("Plugin type must not be blank");
        }
        return type.trim().toLowerCase(Locale.ROOT);
    }
}

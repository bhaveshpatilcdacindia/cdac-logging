package com.cdac.logging.backend.config;

import com.cdac.logging.backend.appender.Appender;
import com.cdac.logging.backend.appender.ConsoleAppender;
import com.cdac.logging.backend.handler.BackendLogEventHandler;
import com.cdac.logging.backend.layout.Layout;
import com.cdac.logging.backend.layout.PatternLayout;
import com.cdac.logging.core.LoggingManager;
import com.cdac.logging.core.configuration.AppenderConfig;
import com.cdac.logging.core.configuration.FilterConfig;
import com.cdac.logging.core.configuration.LoggingConfiguration;
import com.cdac.logging.core.configuration.ProcessorConfig;
import com.cdac.logging.core.filter.LogFilter;
import com.cdac.logging.core.processor.LogEventProcessor;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Translates {@link LoggingConfiguration} into concrete backend {@link Layout},
 * {@link Appender},
 * {@link LogFilter}, and {@link LogEventProcessor} instances via
 * {@link PluginRegistry}.
 */
public final class BackendConfigurer {

    private BackendConfigurer() {
    }

    public static void configure(LoggingManager manager, LoggingConfiguration configuration) {
        Objects.requireNonNull(manager, "manager must not be null");
        Objects.requireNonNull(configuration, "configuration must not be null");

        List<BackendLogEventHandler.AppenderBinding> bindings = createBindings(configuration);
        BackendLogEventHandler handler = BackendLogEventHandler.fromBindings(bindings);

        List<LogFilter> filters = new ArrayList<>();
        for (FilterConfig filterConfig : configuration.getFilterConfigs()) {
            filters.add(PluginRegistry.createFilter(filterConfig, configuration));
        }

        List<LogEventProcessor> processors = new ArrayList<>();
        for (ProcessorConfig processorConfig : configuration.getProcessorConfigs()) {
            processors.add(PluginRegistry.createProcessor(processorConfig, configuration));
        }

        manager.reconfigure(configuration, List.of(handler), filters, processors);
    }

    public static List<Appender> createAppenders(LoggingConfiguration configuration, Layout layout) {
        List<Appender> result = new ArrayList<>();
        for (AppenderConfig cfg : resolveAppenderConfigs(configuration)) {
            if (cfg.enabled()) {
                result.add(
                        PluginRegistry.createAppender(cfg, layout != null ? layout : PluginRegistry.createLayout(cfg)));
            }
        }
        if (result.isEmpty()) {
            result.add(new ConsoleAppender(layout != null ? layout : new PatternLayout(configuration.getPattern())));
        }
        return result;
    }

    private static List<BackendLogEventHandler.AppenderBinding> createBindings(LoggingConfiguration configuration) {
        List<BackendLogEventHandler.AppenderBinding> bindings = new ArrayList<>();
        for (AppenderConfig cfg : resolveAppenderConfigs(configuration)) {
            if (!cfg.enabled()) {
                continue;
            }
            Layout layout = PluginRegistry.createLayout(cfg);
            Appender appender = PluginRegistry.createAppender(cfg, layout);
            bindings.add(new BackendLogEventHandler.AppenderBinding(appender, cfg.level()));
        }
        if (bindings.isEmpty()) {
            bindings.add(new BackendLogEventHandler.AppenderBinding(
                    new ConsoleAppender(new PatternLayout(configuration.getPattern())), null));
        }
        return bindings;
    }

    private static List<AppenderConfig> resolveAppenderConfigs(LoggingConfiguration configuration) {
        List<AppenderConfig> structured = configuration.getAppenderConfigs();
        if (structured != null && !structured.isEmpty()) {
            return structured;
        }
        List<AppenderConfig> synthesized = new ArrayList<>();
        for (String name : configuration.getAppenders()) {
            synthesized.add(new AppenderConfig(
                    name,
                    name,
                    true,
                    null,
                    "pattern",
                    configuration.getPattern(),
                    configuration.getFilePath(),
                    true,
                    null
            ));
        }
        return synthesized;
    }
}

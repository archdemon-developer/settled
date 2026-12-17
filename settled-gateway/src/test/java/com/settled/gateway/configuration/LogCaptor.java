package com.settled.gateway.configuration;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import org.slf4j.LoggerFactory;

public class LogCaptor implements AutoCloseable {

    private final Logger logger;
    private final Level originalLevel;
    private final List<ILoggingEvent> events = new CopyOnWriteArrayList<>();
    private final AppenderBase<ILoggingEvent> appender;

    private LogCaptor(Class<?> type) {
        logger = (Logger) LoggerFactory.getLogger(type);
        originalLevel = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        appender = new AppenderBase<>() {
            @Override
            protected void append(ILoggingEvent event) {
                events.add(event);
            }
        };
        appender.start();
        logger.addAppender(appender);
    }

    public static LogCaptor of(Class<?> type) {
        return new LogCaptor(type);
    }

    public List<ILoggingEvent> events() {
        return events;
    }

    public ILoggingEvent eventAt(Level level) {
        return events.stream()
                .filter(event -> event.getLevel() == level)
                .findFirst()
                .orElseThrow();
    }

    public static Map<String, Object> keyValues(ILoggingEvent event) {
        return event.getKeyValuePairs().stream().collect(Collectors.toMap(kv -> kv.key, kv -> kv.value));
    }

    @Override
    public void close() {
        logger.detachAppender(appender);
        logger.setLevel(originalLevel);
    }
}

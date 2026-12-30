package org.akhq;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.core.ConsoleAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.File;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogbackConfigTest {
    // Loaded by path: on the test classpath, logback.xml resolves to the one in src/test/resources
    private static final File CONFIG = new File("src/main/resources/logback.xml");
    private static final String ANSI_ESCAPE = "\u001B";

    private LoggerContext context;

    @BeforeEach
    void setUp() throws Exception {
        context = new LoggerContext();
        JoranConfigurator configurator = new JoranConfigurator();
        configurator.setContext(context);
        configurator.doConfigure(CONFIG);
    }

    @AfterEach
    void tearDown() {
        context.stop();
    }

    @ParameterizedTest
    @CsvSource({"STDOUT, INFO", "STDERR, WARN", "STDERR, ERROR"})
    void defaultPatternHasNoColors(String appenderName, String level) {
        ConsoleAppender<ILoggingEvent> appender = (ConsoleAppender<ILoggingEvent>) context
            .getLogger(Logger.ROOT_LOGGER_NAME)
            .getAppender(appenderName);
        assertNotNull(appender);

        Logger logger = context.getLogger("org.akhq.Test");
        LoggingEvent event = new LoggingEvent(null, logger, Level.valueOf(level), "test message", null, null);
        String line = new String(appender.getEncoder().encode(event), StandardCharsets.UTF_8);

        assertTrue(line.contains(level), line);
        assertTrue(line.contains("org.akhq.Test"), line);
        assertTrue(line.contains("test message"), line);
        assertFalse(line.contains(ANSI_ESCAPE), line);
    }
}

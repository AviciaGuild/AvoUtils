package info.avicia.avoutils.testutil;

import info.avicia.avoutils.AvoUtilsMod;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.util.ArrayList;
import java.util.List;

/** Collects the warnings and errors that the mod logs until it's closed. */
public final class LogCapture extends AbstractAppender implements AutoCloseable {

    private final Logger logger = (Logger) LogManager.getLogger(AvoUtilsMod.MOD_ID);
    private final List<String> messages = new ArrayList<>();

    public LogCapture() {
        super("LogCapture", null, null, true, Property.EMPTY_ARRAY);
        start();
        logger.addAppender(this);
    }

    @Override
    public synchronized void append(LogEvent event) {
        if (event.getLevel().isMoreSpecificThan(Level.WARN)) {
            messages.add(event.getMessage().getFormattedMessage());
        }
    }

    public synchronized List<String> messages() {
        return List.copyOf(messages);
    }

    @Override
    public void close() {
        logger.removeAppender(this);
        stop();
    }
}

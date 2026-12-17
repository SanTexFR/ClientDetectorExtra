package santexfr.fabric;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;

/** Le code commun écrit avec java.util.logging : on le redirige vers la console Fabric (SLF4J). */
final class Slf4jHandler extends Handler{
    private final Logger logger;

    Slf4jHandler(String name){
        this.logger=LoggerFactory.getLogger(name);
    }

    @Override
    public void publish(LogRecord record){
        final int level=record.getLevel().intValue();
        if(level>=Level.SEVERE.intValue())logger.error(record.getMessage());
        else if(level>=Level.WARNING.intValue())logger.warn(record.getMessage());
        else logger.info(record.getMessage());
    }

    @Override public void flush(){}
    @Override public void close(){}
}

package com.denizenscript.denizencore.utilities.debugging;

import com.denizenscript.denizencore.utilities.CoreUtilities;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.logging.*;

public class DebugLog extends Logger {
    private final static DebugFormatter formatter = new DebugFormatter();
    private FileHandler handler;

    public DebugLog(String l, String f) {
        super(l, null);
        try {
            handler = new FileHandler(f, true);
            addHandler(handler);
            setLevel(Level.ALL);
            handler.setFormatter(formatter);
        }
        catch (Exception e) {
            System.out.println("Error creating logger '" + l + "': ");
            Debug.echoError(e);
        }
    }

    public void close() {
        if (this.handler != null) {
            this.handler.close();
        }
    }

    private static class DebugFormatter extends Formatter {
        private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss ").withZone(ZoneId.systemDefault());

        @Override
        public String format(LogRecord rec) {
            Throwable exception = rec.getThrown();
            String out = DATE_FORMATTER.format(Instant.ofEpochMilli(rec.getMillis()));
            out += "[" + CoreUtilities.toUpperCase(rec.getLevel().getName()) + "] ";
            out += rec.getMessage() + '\n';
            if (exception != null) {
                StringWriter writer = new StringWriter();
                exception.printStackTrace(new PrintWriter(writer));
                return out + writer;
            }
            return out;
        }
    }
}

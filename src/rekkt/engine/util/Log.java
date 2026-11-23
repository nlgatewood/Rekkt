package rekkt.engine.util;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 *
 * @author nlgatewood
 * @Description Minimal logger. Writes to stderr (journald when run by systemd).
 *
 */

public final class Log {

	private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
	private static volatile boolean quiet = false;

	private Log() {}

	/** Local console mode silences info logs so they don't clutter the game. */
	public static void setQuiet(boolean q) {

		quiet = q;
	}

	public static void info(String msg) {

		if(!quiet) {
			System.err.println(LocalDateTime.now().format(FMT) + " INFO  " + msg);
		}
	}

	public static void warn(String msg) {

		System.err.println(LocalDateTime.now().format(FMT) + " WARN  " + msg);
	}

	public static void error(String msg, Throwable t) {

		System.err.println(LocalDateTime.now().format(FMT) + " ERROR " + msg);
		if(t != null) {
			t.printStackTrace();
		}
	}
}

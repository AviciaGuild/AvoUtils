package info.avicia.avoutils.features.allies.gui;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** How the panel words when an ally's last guild raid was. Times are in seconds since the epoch. */
final class RaidAge {
    /** A guild raid this recent is shown as one: the alliance is in use. */
    static final long RECENT_SECONDS = 7 * 86_400L;

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DATE_AND_TIME =
            DateTimeFormatter.ofPattern("MMM d yyyy, HH:mm", Locale.ENGLISH);

    private RaidAge() {
    }

    /** Short enough for the panel's column: "just now", "5m ago", "3h ago", "12d ago". */
    static String ago(long nowSeconds, long thenSeconds) {
        long seconds = Math.max(0, nowSeconds - thenSeconds);
        if (seconds < 60) return "just now";
        if (seconds < 3_600) return seconds / 60 + "m ago";
        if (seconds < 2 * 86_400) return seconds / 3_600 + "h ago";
        return seconds / 86_400 + "d ago";
    }

    static boolean isRecent(long nowSeconds, long thenSeconds) {
        return nowSeconds - thenSeconds <= RECENT_SECONDS;
    }

    static String date(long seconds, ZoneId zone) {
        return DATE.withZone(zone).format(Instant.ofEpochSecond(seconds));
    }

    static String dateAndTime(long seconds, ZoneId zone) {
        return DATE_AND_TIME.withZone(zone).format(Instant.ofEpochSecond(seconds));
    }
}

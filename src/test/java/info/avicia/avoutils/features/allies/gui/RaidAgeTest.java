package info.avicia.avoutils.features.allies.gui;

import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RaidAgeTest {

    private static final long NOW = 1_700_000_000L;
    private static final long MINUTE = 60;
    private static final long HOUR = 3_600;
    private static final long DAY = 86_400;

    @Test
    void saysHowLongAgoInTheLargestUnitThatFits() {
        assertEquals("just now", RaidAge.ago(NOW, NOW));
        assertEquals("just now", RaidAge.ago(NOW, NOW - 59));
        assertEquals("1m ago", RaidAge.ago(NOW, NOW - MINUTE));
        assertEquals("59m ago", RaidAge.ago(NOW, NOW - HOUR + 1));
        assertEquals("1h ago", RaidAge.ago(NOW, NOW - HOUR));
        assertEquals("47h ago", RaidAge.ago(NOW, NOW - 2 * DAY + 1));
        assertEquals("2d ago", RaidAge.ago(NOW, NOW - 2 * DAY));
        assertEquals("400d ago", RaidAge.ago(NOW, NOW - 400 * DAY));
    }

    @Test
    void aTimeAheadOfThisClockIsJustNow() {
        assertEquals("just now", RaidAge.ago(NOW, NOW + 5 * MINUTE));
    }

    @Test
    void aRaidOfTheLastWeekIsRecent() {
        assertTrue(RaidAge.isRecent(NOW, NOW));
        assertTrue(RaidAge.isRecent(NOW, NOW - 7 * DAY));
        assertFalse(RaidAge.isRecent(NOW, NOW - 7 * DAY - 1));
    }

    @Test
    void writesDatesInThePlayersTimeZone() {
        assertEquals("Nov 14 2023", RaidAge.date(NOW, ZoneOffset.UTC));
        assertEquals("Nov 14 2023, 22:13", RaidAge.dateAndTime(NOW, ZoneOffset.UTC));
        assertEquals("Nov 15 2023, 07:13", RaidAge.dateAndTime(NOW, ZoneId.of("Asia/Tokyo")));
    }
}

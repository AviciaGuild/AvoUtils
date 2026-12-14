package info.avicia.avoutils.features.allies.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AllyRaidsPanelLayoutTest {

    @Test
    void showsOnlyTheHintWhenNarrowerThanItsMinimum() {
        int minimumLeftPos = AllyRaidsPanelLayout.MIN_WIDTH + 2 * AllyRaidsPanelLayout.MARGIN;

        assertFalse(new AllyRaidsPanelLayout(400, 300, minimumLeftPos, 40, 222).showsHint());
        assertTrue(new AllyRaidsPanelLayout(400, 300, minimumLeftPos - 1, 40, 222).showsHint());
    }

    @Test
    void isItsMinimumHeightBesideAShorterMenu() {
        AllyRaidsPanelLayout layout = new AllyRaidsPanelLayout(640, 360, 232, 100, 60);

        assertEquals(100 + AllyRaidsPanelLayout.MIN_HEIGHT, layout.bottom());
    }

    @Test
    void theRowsStartUnderTheColumnTitlesAndTheirSeparator() {
        AllyRaidsPanelLayout layout = new AllyRaidsPanelLayout(640, 360, 232, 69, 222);

        assertEquals(layout.y() + AllyRaidsPanelLayout.HEADER_H + AllyRaidsPanelLayout.TABLE_TOP_GAP,
                layout.headTop());
        assertEquals(layout.headTop() + AllyRaidsPanelLayout.TABLE_HEAD_H + 1, layout.headSeparatorY());
        assertEquals(layout.headSeparatorY() + 1, layout.rowsTop());
    }

    @Test
    void theRowsGoDownToTheBottomBorder() {
        AllyRaidsPanelLayout layout = new AllyRaidsPanelLayout(640, 360, 232, 69, 222);

        assertEquals(layout.bottom() - AllyRaidsPanelLayout.BORDER, layout.rowsBottom());
    }

    @Test
    void sevenAlliesFitWithoutScrollingEvenBesideAShortMenu() {
        AllyRaidsPanelLayout layout = new AllyRaidsPanelLayout(640, 360, 232, 100, 60);

        assertTrue(layout.rowsTop() + 7 * AllyRaidsPanelLayout.ROW_H <= layout.rowsBottom(),
                "rows end at " + (layout.rowsTop() + 7 * AllyRaidsPanelLayout.ROW_H) + ", their room at "
                        + layout.rowsBottom());
    }
}

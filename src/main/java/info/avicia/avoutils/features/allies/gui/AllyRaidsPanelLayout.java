package info.avicia.avoutils.features.allies.gui;

import info.avicia.avoutils.core.gui.SidePanelLayout;

/**
 * Where the allied guilds panel goes beside the Diplomacy menu ({@link SidePanelLayout}), and where its rows go. Plain
 * arithmetic with no Minecraft types, so tests check it without a game.
 *
 * @param leftPos     the menu's left edge
 * @param topPos      the menu's top edge
 * @param imageHeight the menu's height
 */
public record AllyRaidsPanelLayout(int screenWidth, int screenHeight, int leftPos, int topPos, int imageHeight)
        implements SidePanelLayout {
    /** Narrower than this, only a hint to lower the GUI scale is shown: the names would have no room. */
    static final int MIN_WIDTH = 120;
    /** Room for the seven allies the Diplomacy menu shows, without scrolling. */
    static final int MIN_HEIGHT = 125;
    static final int TABLE_TOP_GAP = 2;
    static final int TABLE_HEAD_H = 10;
    /** Between a guild's name and the time of its last raid. */
    static final int COLUMN_GAP = 4;

    @Override
    public int minWidth() {
        return MIN_WIDTH;
    }

    @Override
    public int minHeight() {
        return MIN_HEIGHT;
    }

    /** Top of the column titles, under the header. */
    int headTop() {
        return y() + HEADER_H + TABLE_TOP_GAP;
    }

    int headSeparatorY() {
        return headTop() + TABLE_HEAD_H + 1;
    }

    /** Top of the guilds' rows: right below the separator under the column titles. */
    int rowsTop() {
        return headSeparatorY() + 1;
    }

    /** Bottom of the guilds' rows: the panel's bottom border. */
    int rowsBottom() {
        return bottom() - BORDER;
    }
}

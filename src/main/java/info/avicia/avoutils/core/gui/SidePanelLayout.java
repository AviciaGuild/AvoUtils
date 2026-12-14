package info.avicia.avoutils.core.gui;

/**
 * Where a panel goes beside a container menu: left of it, up to {@link #MAX_WIDTH} wide, from the menu's top to its
 * bottom. Plain arithmetic with no Minecraft types, so tests check it without a game.
 */
public interface SidePanelLayout {
    int MAX_WIDTH = 170;
    /** Space to the screen edge and to the menu. */
    int MARGIN = 4;
    int BORDER = 1;
    /** Symmetric inner horizontal padding between the panel border and what's in the panel. */
    int PADDING = 5;
    /** The header, its top border and bottom separator included (1 + 15 + 1). */
    int HEADER_H = 17;
    int ROW_H = 13;
    int LINE_H = 9;

    int screenHeight();

    /** The menu's left edge. */
    int leftPos();

    /** The menu's top edge. */
    int topPos();

    /** The menu's height. */
    int imageHeight();

    /** Narrower than this, only a hint to lower the GUI scale is shown: what's in the panel would have no room. */
    int minWidth();

    /** How high the panel is beside a menu that isn't as high. */
    int minHeight();

    default int width() {
        return Math.min(MAX_WIDTH, leftPos() - 2 * MARGIN);
    }

    default boolean showsHint() {
        return width() < minWidth();
    }

    default int x() {
        return right() - width();
    }

    default int right() {
        return leftPos() - MARGIN;
    }

    default int y() {
        return Math.max(MARGIN, topPos());
    }

    default int bottom() {
        return Math.min(screenHeight() - MARGIN, Math.max(topPos() + imageHeight(), y() + minHeight()));
    }

    /** Left edge of what's in the panel. */
    default int contentLeft() {
        return x() + BORDER + PADDING;
    }

    /** Right edge of what's in the panel; any scrollbar sits in the padding beyond it. */
    default int contentRight() {
        return right() - BORDER - PADDING;
    }

    default int contentWidth() {
        return contentRight() - contentLeft();
    }

    default boolean contains(double mouseX, double mouseY) {
        return mouseX >= x() && mouseX < right() && mouseY >= y() && mouseY < bottom();
    }
}

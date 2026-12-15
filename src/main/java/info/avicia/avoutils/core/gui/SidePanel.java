package info.avicia.avoutils.core.gui;

import static info.avicia.avoutils.core.gui.SidePanelLayout.BORDER;
import static info.avicia.avoutils.core.gui.SidePanelLayout.HEADER_H;
import static info.avicia.avoutils.core.gui.SidePanelLayout.LINE_H;
import static info.avicia.avoutils.core.gui.SidePanelLayout.MARGIN;

import info.avicia.avoutils.AvoUtilsMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/**
 * An overlay panel left of a container menu, drawn from AbstractContainerScreenMixin like a widget the screen doesn't
 * know about: its frame, and its text in AvoUtils' dedicated compact Unifont definition ({@code avoutils:compact}),
 * which server resource packs cannot override.
 */
public abstract class SidePanel {
    protected static final Style UI = Style.EMPTY.withFont(
            new FontDescription.Resource(Identifier.fromNamespaceAndPath(AvoUtilsMod.MOD_ID, "compact")));
    protected static final int TOOLTIP_WIDTH = 220;
    protected static final int TEXT_GRAY = 0xFFA0A5B5;
    protected static final int TEXT_DIM = 0xFF6A6F80;
    protected static final int ROW_ODD = 0xFF121219;
    protected static final int ROW_HOVER = 0xFF1A1A26;
    /** Unifont's capitals are this tall and this far below the top of a line, which is what's centred in a box. */
    private static final int CAP_H = 5;
    private static final int CAP_TOP = 2;

    protected final Font font = Minecraft.getInstance().font;

    /** The panel's background, its header with the title, and its outline. */
    protected void drawFrame(GuiGraphicsExtractor graphics, SidePanelLayout layout, String title) {
        int x = layout.x();
        int y = layout.y();
        int right = layout.right();
        int bottom = layout.bottom();
        graphics.fill(x, y, right, bottom, UiStyle.MODAL_BACKGROUND);
        graphics.fill(x + BORDER, y + BORDER, right - BORDER, y + HEADER_H - 1, UiStyle.MODAL_HEADER);
        graphics.fill(x + BORDER, y + HEADER_H - 1, right - BORDER, y + HEADER_H, UiStyle.MODAL_SEPARATOR);
        CompatibilityHelper.drawBorder(graphics, x, y, right - x, bottom - y, UiStyle.MODAL_OUTLINE);
        text(graphics, title, layout.contentLeft(), centeredY(y + BORDER, HEADER_H - 2), UiStyle.TEXT_WHITE);
    }

    /** What's shown instead of a panel that has no room: {@code hint}, at the left of the screen. */
    protected void drawHint(GuiGraphicsExtractor graphics, SidePanelLayout layout, String hint) {
        int width = layout.leftPos() - 2 * MARGIN;
        if (width < 30) return;
        int y = layout.y();
        for (FormattedCharSequence line : font.split(ui(hint), width)) {
            graphics.text(font, line, MARGIN, y, TEXT_GRAY, false);
            y += LINE_H;
        }
    }

    protected void text(GuiGraphicsExtractor graphics, String text, int x, int y, int color) {
        graphics.text(font, ui(text), x, y, color, false);
    }

    protected static Component ui(String text) {
        return Component.literal(text).withStyle(UI);
    }

    /** Text's visible width: the font's width counts a pixel of space after the last character. */
    protected int textWidth(String text) {
        return Math.max(0, font.width(ui(text)) - 1);
    }

    /** Where a line of text goes for its capitals to sit in the middle of a box {@code height} high at {@code top}. */
    protected int centeredY(int top, int height) {
        return font.width(ui("M")) <= 4 ? top + (height - CAP_H) / 2 - CAP_TOP : top + (height - 7) / 2;
    }

    protected String fit(String text, int width) {
        if (textWidth(text) <= width) return text;
        return font.getSplitter().plainHeadByWidth(text, width - font.width(ui("…")), UI).stripTrailing() + "…";
    }
}

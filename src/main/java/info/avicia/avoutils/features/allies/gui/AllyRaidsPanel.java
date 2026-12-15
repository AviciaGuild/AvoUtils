package info.avicia.avoutils.features.allies.gui;

import static info.avicia.avoutils.features.allies.gui.AllyRaidsPanelLayout.BORDER;
import static info.avicia.avoutils.features.allies.gui.AllyRaidsPanelLayout.COLUMN_GAP;
import static info.avicia.avoutils.features.allies.gui.AllyRaidsPanelLayout.LINE_H;
import static info.avicia.avoutils.features.allies.gui.AllyRaidsPanelLayout.ROW_H;
import static info.avicia.avoutils.features.allies.gui.AllyRaidsPanelLayout.TABLE_HEAD_H;

import info.avicia.avoutils.core.gui.ScrollViewport;
import info.avicia.avoutils.core.gui.SidePanel;
import info.avicia.avoutils.core.gui.UiStyle;
import info.avicia.avoutils.features.allies.AllyRaidsFeature;
import info.avicia.avoutils.features.allies.AllyRaidsFeature.AlliedGuild;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * The allied guilds panel left of the Diplomacy menu: an overlay drawn from AbstractContainerScreenMixin, like the
 * pending-rewards panel beside the member list. A row per allied guild with when the last guild raid with it was, the
 * one last raided with first. It only shows what {@link AllyRaidsFeature} got from the backend.
 */
public final class AllyRaidsPanel extends SidePanel {
    private static final int RECENT_COLOR = 0xFF55FF55;
    private static final String TITLE = "Allied Guilds";
    private static final String WHEN_TITLE = "Last graid";
    private static final String NEVER = "never";
    private static final String NO_ALLIES = "No allied guilds.";
    private static final String HINT = "Lower the GUI scale to see the guild raids with allies.";

    /** A guild's row at its unscrolled position. */
    private record Row(int y, AlliedGuild guild, String name, String when, int whenColor, boolean odd) {}

    private final AllyRaidsFeature feature;
    private final ScrollViewport viewport = new ScrollViewport();
    private final List<Row> rows = new ArrayList<>();
    private AllyRaidsPanelLayout layout;
    private int builtVersion = -1;
    private long builtMinute = -1;
    private int contentHeight;

    public AllyRaidsPanel(AllyRaidsFeature feature) {
        this.feature = feature;
    }

    public void render(GuiGraphicsExtractor graphics, AllyRaidsPanelLayout newLayout) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        long nowSeconds = System.currentTimeMillis() / 1000;
        // The rows say how long ago, so they are rebuilt every minute too
        if (!newLayout.equals(layout) || builtVersion != feature.version() || builtMinute != nowSeconds / 60) {
            rebuild(newLayout, nowSeconds);
        }
        if (layout.showsHint()) {
            drawHint(graphics, layout, HINT);
            return;
        }
        drawFrame(graphics, layout, TITLE);

        int x = layout.x();
        int right = layout.right();
        Row hovered = null;
        if (rows.isEmpty()) {
            text(graphics, NO_ALLIES, x + (layout.width() - textWidth(NO_ALLIES)) / 2,
                    centeredY(layout.headTop() + 6, LINE_H), TEXT_GRAY);
        } else {
            drawTableHead(graphics);
            viewport.update(layout.rowsTop(), layout.rowsBottom(), contentHeight);
            int offset = viewport.getOffset();
            boolean mouseInRows = viewport.contains(mouseY) && mouseX >= x && mouseX < right;
            viewport.enableScissor(graphics, x + BORDER, right - BORDER);
            for (Row row : rows) {
                int rowY = row.y() - offset;
                boolean hover = mouseInRows && mouseY >= rowY && mouseY < rowY + ROW_H;
                drawRow(graphics, row, rowY, hover);
                if (hover) {
                    hovered = row;
                }
            }
            graphics.disableScissor();
            viewport.drawScrollbar(graphics, right - BORDER - 3);
        }
        if (hovered != null) {
            showTooltip(graphics, hovered.guild(), mouseX, mouseY);
        }
    }

    /** Whether the point is on the panel. */
    public boolean contains(double mouseX, double mouseY) {
        return layout != null && !layout.showsHint() && layout.contains(mouseX, mouseY);
    }

    /** Container screens don't pass the wheel to widgets, so the screen mixin brings it here. */
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (!contains(mouseX, mouseY)) {
            return false;
        }
        viewport.scroll(amount);
        return true;
    }

    private void rebuild(AllyRaidsPanelLayout newLayout, long nowSeconds) {
        layout = newLayout;
        builtVersion = feature.version();
        builtMinute = nowSeconds / 60;
        rows.clear();
        if (layout.showsHint()) {
            return;
        }

        List<AlliedGuild> allies = feature.allies();
        List<String> whens = new ArrayList<>();
        int whenWidth = textWidth(WHEN_TITLE);
        for (AlliedGuild guild : allies) {
            String when = guild.lastGraidAt() != null ? RaidAge.ago(nowSeconds, guild.lastGraidAt()) : NEVER;
            whens.add(when);
            whenWidth = Math.max(whenWidth, textWidth(when));
        }
        int nameRoom = layout.contentWidth() - whenWidth - COLUMN_GAP;
        int y = layout.rowsTop();
        for (int i = 0; i < allies.size(); i++) {
            AlliedGuild guild = allies.get(i);
            Long lastGraidAt = guild.lastGraidAt();
            int whenColor = lastGraidAt == null ? TEXT_DIM
                    : RaidAge.isRecent(nowSeconds, lastGraidAt) ? RECENT_COLOR : TEXT_GRAY;
            rows.add(new Row(y, guild, fit(guild.label(), nameRoom), whens.get(i), whenColor, i % 2 == 1));
            y += ROW_H;
        }
        contentHeight = y - layout.rowsTop();
    }

    /** The column titles, which stay put while the rows scroll. */
    private void drawTableHead(GuiGraphicsExtractor graphics) {
        int headY = centeredY(layout.headTop(), TABLE_HEAD_H);
        String count = rows.size() + (rows.size() == 1 ? " ally" : " allies");
        text(graphics, count, layout.contentLeft(), headY, TEXT_GRAY);
        text(graphics, WHEN_TITLE, layout.contentRight() - textWidth(WHEN_TITLE), headY, TEXT_GRAY);
        int lineY = layout.headSeparatorY();
        graphics.fill(layout.x() + BORDER, lineY, layout.right() - BORDER, lineY + 1, UiStyle.MODAL_SEPARATOR);
    }

    private void drawRow(GuiGraphicsExtractor graphics, Row row, int y, boolean hovered) {
        int background = hovered ? ROW_HOVER : row.odd() ? ROW_ODD : 0;
        if (background != 0) {
            graphics.fill(layout.x() + BORDER, y, layout.right() - BORDER, y + ROW_H, background);
        }
        int textY = centeredY(y, ROW_H);
        text(graphics, row.name(), layout.contentLeft(), textY, UiStyle.TEXT_WHITE);
        text(graphics, row.when(), layout.contentRight() - textWidth(row.when()), textY, row.whenColor());
    }

    /** The guild's whole name, and the day of its last guild raid or since when none was seen. */
    private void showTooltip(GuiGraphicsExtractor graphics, AlliedGuild guild, int mouseX, int mouseY) {
        ZoneId zone = ZoneId.systemDefault();
        String raid = guild.lastGraidAt() != null
                ? "Last guild raid: " + RaidAge.dateAndTime(guild.lastGraidAt(), zone)
                : guild.addedAt() > 0 ? "No guild raid seen since " + RaidAge.date(guild.addedAt(), zone) + "."
                : "No guild raid seen yet.";
        List<FormattedCharSequence> lines =
                new ArrayList<>(font.split(Component.literal(guild.label()), TOOLTIP_WIDTH));
        lines.addAll(font.split(Component.literal(raid), TOOLTIP_WIDTH));
        graphics.setTooltipForNextFrame(font, lines, mouseX, mouseY);
    }
}

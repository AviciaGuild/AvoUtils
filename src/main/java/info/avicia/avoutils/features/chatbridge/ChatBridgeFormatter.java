package info.avicia.avoutils.features.chatbridge;

import info.avicia.avoutils.AvoUtilsMod;
import info.avicia.avoutils.core.util.WynnPillUtil;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * Formats bridged Discord messages to sit flush with Wynncraft's native guild chat using
 * Wynncraft's {@code chat/prefix} shield emblem and continuation rail, the {@code AVO} pill
 * (without the {@code ››} separator), and a cohesive {@link BridgeColorTheme}.
 */
public final class ChatBridgeFormatter {

    public static final String PILL_LABEL = "AVO";

    static final FontDescription WYNN_PREFIX_FONT =
            new FontDescription.Resource(Identifier.parse("chat/prefix"));
    static final String WYNN_SHIELD = fromCodePoints(0xCFFFC, 0xE006, 0xCFFFF, 0xE002, 0xCFFFE);
    static final String WYNN_CONTINUATION = fromCodePoints(0xCFFFC, 0xE001, 0xD0006);
    static final String FALLBACK_GUTTER = "\u2502 ";

    /** Aqua Wynncraft draws guild chat in. */
    private static final int GUILD_CHAT_RGB = 0x55FFFF;
    /** A font in which the gutter glyphs draw nothing and take no width. */
    static final FontDescription GUILD_MARKER_FONT = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath(AvoUtilsMod.MOD_ID, "guild_marker"));

    private static final Style FALLBACK_ITEM_STYLE = Style.EMPTY
            .withColor(ChatFormatting.GRAY)
            .withItalic(true)
            .withHoverEvent(new HoverEvent.ShowText(
                    Component.literal("Wynntils shared item (join a Wynncraft world with Wynntils to view)")
                            .withStyle(ChatFormatting.GRAY)));

    private ChatBridgeFormatter() {
    }

    /** Builds the leading left-gutter prefix: shield on a fresh run, or vertical continuation rail. */
    public static MutableComponent gutterPrefix(boolean shield, BridgeColorTheme theme) {
        return gutterPrefix(shield, theme, WynnPillUtil.canUsePill());
    }

    private static MutableComponent gutterPrefix(boolean shield, BridgeColorTheme theme, boolean wynncraftGlyphs) {
        if (wynncraftGlyphs) {
            Style prefixStyle = Style.EMPTY
                    .withFont(WYNN_PREFIX_FONT)
                    .withColor(theme.gutterColor());
            return Component.empty()
                    .append(Component.literal(shield ? WYNN_SHIELD : WYNN_CONTINUATION).setStyle(prefixStyle))
                    .append(Component.literal(" "));
        }
        return Component.empty()
                .append(Component.literal(FALLBACK_GUTTER).setStyle(Style.EMPTY.withColor(theme.gutterColor())));
    }

    /**
     * Builds the gutter that opens a chat line. Wynntils treats a line as guild chat, and so shows
     * it in its Guild tab, only when it starts with the gutter glyphs in guild aqua; the font they
     * are in is ignored. A gutter in any other colour is therefore led by an invisible aqua copy.
     */
    private static MutableComponent lineGutter(boolean shield, BridgeColorTheme theme) {
        boolean wynncraftGlyphs = WynnPillUtil.canUsePill();
        MutableComponent gutter = gutterPrefix(shield, theme, wynncraftGlyphs);
        if (!wynncraftGlyphs || theme.gutterColor().getValue() == GUILD_CHAT_RGB) {
            return gutter;
        }
        Style markerStyle = Style.EMPTY.withFont(GUILD_MARKER_FONT).withColor(GUILD_CHAT_RGB);
        return Component.empty()
                .append(Component.literal(shield ? WYNN_SHIELD : WYNN_CONTINUATION).setStyle(markerStyle))
                .append(gutter);
    }

    /**
     * Builds the continuation rail drawn in front of the wrapped rows of a bridge line. It never
     * opens a chat line, so it carries no invisible aqua copy.
     */
    public static MutableComponent continuationPrefix(BridgeColorTheme theme) {
        return gutterPrefix(false, theme);
    }

    /** Formats the primary line of a Discord message: {@code [shield|rail] [AVO] username: text}. */
    public static MutableComponent formatSenderLine(
            String username,
            String message,
            boolean wynntilsHandlesItems,
            BridgeColorTheme theme,
            boolean useShield) {
        String safeUsername = username != null ? username : "";
        String safeMessage = message != null ? message : "";

        Style usernameStyle = Style.EMPTY.withColor(theme.usernameColor());
        MutableComponent formatted = lineGutter(useShield, theme)
                .append(WynnPillUtil.create(PILL_LABEL, theme.pillBackground(), theme.pillForeground()))
                .append(Component.literal(" "))
                .append(Component.literal(safeUsername).setStyle(usernameStyle))
                .append(Component.literal(": ").setStyle(usernameStyle));

        return appendMessageBody(formatted, safeMessage, wynntilsHandlesItems, theme);
    }

    /** Formats an explicit newline continuation line of a Discord message: {@code [rail] text}. */
    public static MutableComponent formatContinuationLine(
            String lineText,
            boolean wynntilsHandlesItems,
            BridgeColorTheme theme) {
        String safeLine = lineText != null ? lineText : "";
        return appendMessageBody(lineGutter(false, theme), safeLine, wynntilsHandlesItems, theme);
    }

    /** Builds a sample line for live colour preview in the config modal. */
    public static Component formatPreview(int rgb) {
        return formatSenderLine("Player", "Hello guild!", true, BridgeColorTheme.of(rgb), true);
    }

    /**
     * Splits a Discord message on any newline sequence, dropping trailing blank lines so an empty
     * trailing newline never emits an orphan continuation rail.
     */
    public static List<String> splitMessageLines(String message) {
        if (message == null || message.isEmpty()) {
            return List.of("");
        }
        List<String> lines = new ArrayList<>(Arrays.asList(message.split("\\R", -1)));
        while (lines.size() > 1 && lines.getLast().isBlank()) {
            lines.removeLast();
        }
        return List.copyOf(lines);
    }

    private static MutableComponent appendMessageBody(
            MutableComponent target,
            String message,
            boolean wynntilsHandlesItems,
            BridgeColorTheme theme) {
        Style textStyle = Style.EMPTY.withColor(theme.messageColor());
        if (wynntilsHandlesItems) {
            // LocalPlayer.displayClientMessage routes through ChatListener.handleSystemMessage,
            // so Wynntils's ChatItemFeature natively decodes raw item strings into hoverable tooltips.
            return target.append(Component.literal(message).setStyle(textStyle));
        }

        ItemEncodingDetector.Extraction extraction = ItemEncodingDetector.extract(message);
        if (!extraction.hasItems()) {
            return target.append(Component.literal(message).setStyle(textStyle));
        }

        List<String> parts = extraction.rawParts();
        List<ItemEncodingDetector.DetectedItem> items = extraction.items();
        for (int i = 0; i < parts.size(); i++) {
            String part = parts.get(i);
            if (!part.isEmpty()) {
                target.append(Component.literal(part).setStyle(textStyle));
            }
            if (i < items.size()) {
                target.append(Component.literal(items.get(i).fallbackLabel()).setStyle(FALLBACK_ITEM_STYLE));
            }
        }
        return target;
    }

    private static String fromCodePoints(int... codePoints) {
        return new String(codePoints, 0, codePoints.length);
    }
}

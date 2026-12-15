package info.avicia.avoutils.features.chatbridge;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.SpaceProvider;
import com.mojang.serialization.JsonOps;
import info.avicia.avoutils.core.util.WynnPillUtil;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.gui.font.providers.GlyphProviderDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatBridgeFormatterTest {

    private static final int GUILD_AQUA = 0x55FFFF;

    @AfterEach
    void tearDown() {
        WynnPillUtil.setUsePillOverride(null);
    }

    @Test
    void formatsWynncraftSenderLineWithShieldAvoPillAndNoArrows() {
        WynnPillUtil.setUsePillOverride(true);
        BridgeColorTheme theme = BridgeColorTheme.of(0x55FF55);

        Component line = ChatBridgeFormatter.formatSenderLine("Alex", "hello guild", true, theme, true);
        String raw = line.getString();

        assertFalse(raw.contains("\u203A\u203A"), "bridge messages must not include ››");
        assertTrue(raw.contains("\uE040")); // 'a'
        assertTrue(raw.contains("\uE055")); // 'v'
        assertTrue(raw.contains("\uE04E")); // 'o'
        assertTrue(raw.endsWith(" Alex: hello guild"));

        List<StyledSegment> segments = flatten(line);
        StyledSegment gutter = visibleGutter(segments);
        assertEquals(ChatBridgeFormatter.WYNN_SHIELD, gutter.text());
        assertEquals(0x55FF55, gutter.style().getColor().getValue());

        StyledSegment userSeg = segments.stream().filter(s -> s.text().equals("Alex")).findFirst().orElseThrow();
        assertEquals(theme.usernameColor(), userSeg.style().getColor());

        StyledSegment bodySeg = segments.stream().filter(s -> s.text().equals("hello guild")).findFirst().orElseThrow();
        assertEquals(theme.messageColor(), bodySeg.style().getColor());
    }

    @Test
    void formatsWynncraftConsecutiveAndMultilineContinuationsWithRail() {
        WynnPillUtil.setUsePillOverride(true);
        BridgeColorTheme theme = BridgeColorTheme.of(0x0000AA);

        Component consecutive = ChatBridgeFormatter.formatSenderLine("Alex", "second msg", true, theme, false);
        List<StyledSegment> consecutiveSegments = flatten(consecutive);
        assertEquals(ChatBridgeFormatter.WYNN_CONTINUATION, visibleGutter(consecutiveSegments).text());
        // Dark blue pill background flips pill label foreground to white for contrast
        StyledSegment pillGlyph = consecutiveSegments.stream()
                .filter(s -> s.text().contains("\uE040"))
                .findFirst()
                .orElseThrow();
        assertEquals(0xFFFFFF, pillGlyph.style().getColor().getValue());

        Component continuation = ChatBridgeFormatter.formatContinuationLine("line two", true, theme);
        assertEquals(ChatBridgeFormatter.WYNN_CONTINUATION, visibleGutter(flatten(continuation)).text());
        assertTrue(continuation.getString().endsWith(" line two"));
        assertFalse(continuation.getString().contains("Alex"));
    }

    @Test
    void recolouredWynncraftLinesOpenWithInvisibleAquaGutterForWynntilsGuildTab() {
        WynnPillUtil.setUsePillOverride(true);

        for (int rgb : new int[] {0x55FF55, 0xFFFF55, 0x5865F2, 0xFFFFFF, 0x000000, 0x55FFFE}) {
            BridgeColorTheme theme = BridgeColorTheme.of(rgb);
            assertOpensWithGuildMarker(
                    ChatBridgeFormatter.formatSenderLine("Alex", "hi", true, theme, true),
                    ChatBridgeFormatter.WYNN_SHIELD,
                    rgb);
            assertOpensWithGuildMarker(
                    ChatBridgeFormatter.formatSenderLine("Alex", "hi", true, theme, false),
                    ChatBridgeFormatter.WYNN_CONTINUATION,
                    rgb);
            assertOpensWithGuildMarker(
                    ChatBridgeFormatter.formatContinuationLine("more", true, theme),
                    ChatBridgeFormatter.WYNN_CONTINUATION,
                    rgb);
        }
    }

    @Test
    void defaultColourWynncraftLinesNeedNoMarker() {
        WynnPillUtil.setUsePillOverride(true);
        BridgeColorTheme theme = BridgeColorTheme.of(BridgeColorTheme.DEFAULT_RGB);

        Component sender = ChatBridgeFormatter.formatSenderLine("Alex", "hi", true, theme, true);
        assertTrue(sender.getString().startsWith(ChatBridgeFormatter.WYNN_SHIELD + " "));
        StyledSegment first = flatten(sender).get(0);
        assertEquals(ChatBridgeFormatter.WYNN_PREFIX_FONT, first.style().getFont());
        assertEquals(GUILD_AQUA, first.style().getColor().getValue());

        Component continuation = ChatBridgeFormatter.formatContinuationLine("more", true, theme);
        assertEquals(ChatBridgeFormatter.WYNN_CONTINUATION + " more", continuation.getString());
    }

    @Test
    void wrappedLineRailCarriesNoMarker() {
        WynnPillUtil.setUsePillOverride(true);

        Component rail = ChatBridgeFormatter.continuationPrefix(BridgeColorTheme.of(0x55FF55));

        assertEquals(ChatBridgeFormatter.WYNN_CONTINUATION + " ", rail.getString());
    }

    @Test
    void guildMarkerFontGivesEveryGutterGlyphZeroWidth() throws IOException {
        Identifier fontId = ((FontDescription.Resource) ChatBridgeFormatter.GUILD_MARKER_FONT).id();
        String path = "/assets/" + fontId.getNamespace() + "/font/" + fontId.getPath() + ".json";

        Map<Integer, Float> advances = new HashMap<>();
        try (InputStream in = ChatBridgeFormatter.class.getResourceAsStream(path)) {
            assertNotNull(in, "missing font definition " + path);
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            for (JsonElement provider : root.getAsJsonArray("providers")) {
                GlyphProviderDefinition definition = GlyphProviderDefinition.Conditional.CODEC
                        .parse(JsonOps.INSTANCE, provider)
                        .getOrThrow()
                        .definition();
                advances.putAll(assertInstanceOf(SpaceProvider.Definition.class, definition).advances());
            }
        }

        String gutterGlyphs = ChatBridgeFormatter.WYNN_SHIELD + ChatBridgeFormatter.WYNN_CONTINUATION;
        gutterGlyphs.codePoints().forEach(codePoint -> assertEquals(
                Float.valueOf(0f),
                advances.get(codePoint),
                () -> String.format("U+%04X must be defined with zero width", codePoint)));
    }

    @Test
    void formatsFallbackGutterAndBracketedAvoPillOffWynncraft() {
        WynnPillUtil.setUsePillOverride(false);
        BridgeColorTheme theme = BridgeColorTheme.of(0xFFAA00);

        Component line = ChatBridgeFormatter.formatSenderLine("Alex", "hello", true, theme, true);
        assertEquals("\u2502 [AVO] Alex: hello", line.getString());
        assertFalse(line.getString().contains("\u203A\u203A"));
        assertFalse(line.getString().contains("\uE010"));

        Component continuation = ChatBridgeFormatter.formatContinuationLine("next line", true, theme);
        assertEquals("\u2502 next line", continuation.getString());
    }

    @Test
    void splitMessageLinesHandlesNewlinesAndDropsTrailingBlanks() {
        assertEquals(List.of(""), ChatBridgeFormatter.splitMessageLines(null));
        assertEquals(List.of(""), ChatBridgeFormatter.splitMessageLines(""));
        assertEquals(List.of("hello"), ChatBridgeFormatter.splitMessageLines("hello"));
        assertEquals(List.of("line 1", "line 2"), ChatBridgeFormatter.splitMessageLines("line 1\nline 2\n\n"));
        assertEquals(List.of("line 1", "", "line 3"), ChatBridgeFormatter.splitMessageLines("line 1\r\n\r\nline 3\r\n   "));
    }

    @Test
    void formatPreviewBuildsSampleBridgeMessage() {
        WynnPillUtil.setUsePillOverride(false);
        Component preview = ChatBridgeFormatter.formatPreview(0x5865F2);
        assertEquals("\u2502 [AVO] Player: Hello guild!", preview.getString());
    }

    private record StyledSegment(Style style, String text) {
    }

    private static List<StyledSegment> flatten(Component component) {
        List<StyledSegment> out = new ArrayList<>();
        component.visitUnbounded((style, text) -> {
            if (!text.isEmpty()) {
                out.add(new StyledSegment(style, text));
            }
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    /** The gutter the player sees: the first run drawn in Wynncraft's {@code chat/prefix} font. */
    private static StyledSegment visibleGutter(List<StyledSegment> segments) {
        return segments.stream()
                .filter(s -> ChatBridgeFormatter.WYNN_PREFIX_FONT.equals(s.style().getFont()))
                .findFirst()
                .orElseThrow();
    }

    /**
     * Wynntils reads the first run's colour, formatting and text, so that run must be the plain
     * aqua gutter glyphs, with the gutter in the chosen colour straight after it.
     */
    private static void assertOpensWithGuildMarker(Component line, String glyphs, int rgb) {
        String colour = String.format("#%06X", rgb);
        List<StyledSegment> segments = flatten(line);

        StyledSegment marker = segments.get(0);
        assertEquals(glyphs, marker.text(), colour);
        assertEquals(ChatBridgeFormatter.GUILD_MARKER_FONT, marker.style().getFont(), colour);
        assertEquals(GUILD_AQUA, marker.style().getColor().getValue(), colour);
        assertFalse(
                marker.style().isBold()
                        || marker.style().isItalic()
                        || marker.style().isUnderlined()
                        || marker.style().isStrikethrough()
                        || marker.style().isObfuscated(),
                colour);

        StyledSegment gutter = segments.get(1);
        assertEquals(glyphs, gutter.text(), colour);
        assertEquals(ChatBridgeFormatter.WYNN_PREFIX_FONT, gutter.style().getFont(), colour);
        assertEquals(rgb, gutter.style().getColor().getValue(), colour);
    }
}

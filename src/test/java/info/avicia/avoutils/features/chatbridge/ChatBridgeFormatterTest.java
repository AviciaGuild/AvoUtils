package info.avicia.avoutils.features.chatbridge;

import info.avicia.avoutils.core.util.WynnPillUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatBridgeFormatterTest {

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

        assertTrue(raw.startsWith(ChatBridgeFormatter.WYNN_SHIELD + " "));
        assertFalse(raw.contains("\u203A\u203A"), "bridge messages must not include ››");
        assertTrue(raw.contains("\uE040")); // 'a'
        assertTrue(raw.contains("\uE055")); // 'v'
        assertTrue(raw.contains("\uE04E")); // 'o'
        assertTrue(raw.endsWith(" Alex: hello guild"));

        List<StyledSegment> segments = flatten(line);
        assertEquals(ChatBridgeFormatter.WYNN_PREFIX_FONT, segments.get(0).style().getFont());
        assertEquals(0x55FF55, segments.get(0).style().getColor().getValue());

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
        assertTrue(consecutive.getString().startsWith(ChatBridgeFormatter.WYNN_CONTINUATION + " "));
        // Dark blue pill background flips pill label foreground to white for contrast
        List<StyledSegment> consecutiveSegments = flatten(consecutive);
        StyledSegment pillGlyph = consecutiveSegments.stream()
                .filter(s -> s.text().contains("\uE040"))
                .findFirst()
                .orElseThrow();
        assertEquals(0xFFFFFF, pillGlyph.style().getColor().getValue());

        Component continuation = ChatBridgeFormatter.formatContinuationLine("line two", true, theme);
        assertTrue(continuation.getString().startsWith(ChatBridgeFormatter.WYNN_CONTINUATION + " "));
        assertTrue(continuation.getString().endsWith("line two"));
        assertFalse(continuation.getString().contains("Alex"));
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
        component.visit((style, text) -> {
            if (!text.isEmpty()) {
                out.add(new StyledSegment(style, text));
            }
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }
}

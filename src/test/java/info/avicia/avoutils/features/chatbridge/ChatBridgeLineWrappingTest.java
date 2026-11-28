package info.avicia.avoutils.features.chatbridge;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class ChatBridgeLineWrappingTest {

    @Test
    void singleLineMessageReturnsUnchangedWithoutRewrapping() {
        FormattedCharSequence onlyLine = FormattedCharSequence.forward("hello", Style.EMPTY);
        List<FormattedCharSequence> initial = List.of(onlyLine);
        AtomicInteger calls = new AtomicInteger();

        List<FormattedCharSequence> result = ChatBridgeLineWrapping.addContinuationPrefixes(
                initial,
                200,
                12,
                width -> {
                    calls.incrementAndGet();
                    return List.of();
                },
                FormattedCharSequence.forward("| ", Style.EMPTY));

        assertSame(initial, result);
        assertEquals(0, calls.get());
    }

    @Test
    void wrappedLinesReservePrefixWidthStripVanillaIndentAndPrependRail() {
        AtomicInteger requestedWidth = new AtomicInteger();
        Style bodyStyle = Style.EMPTY.withColor(ChatFormatting.AQUA);
        FormattedCharSequence vanillaIndent = FormattedCharSequence.codepoint(' ', Style.EMPTY);

        List<FormattedCharSequence> initial = List.of(
                FormattedCharSequence.forward("line 1", bodyStyle),
                FormattedCharSequence.composite(vanillaIndent, FormattedCharSequence.forward("line 2", bodyStyle)));

        List<FormattedCharSequence> rewrapped = List.of(
                FormattedCharSequence.forward("line 1", bodyStyle),
                FormattedCharSequence.composite(vanillaIndent, FormattedCharSequence.forward("line 2", bodyStyle)),
                FormattedCharSequence.composite(vanillaIndent, FormattedCharSequence.forward("line 3", bodyStyle)));

        List<FormattedCharSequence> result = ChatBridgeLineWrapping.addContinuationPrefixes(
                initial,
                200,
                14,
                width -> {
                    requestedWidth.set(width);
                    return rewrapped;
                },
                FormattedCharSequence.forward("| ", Style.EMPTY.withColor(ChatFormatting.GREEN)));

        assertEquals(186, requestedWidth.get());
        assertEquals(3, result.size());
        assertEquals("line 1", renderText(result.get(0)));
        assertEquals("| line 2", renderText(result.get(1)));
        assertEquals("| line 3", renderText(result.get(2)));
    }

    @Test
    void keepsLeadingSpaceWhenItIsStyledRatherThanVanillaIndent() {
        Style bodyStyle = Style.EMPTY.withColor(ChatFormatting.AQUA);
        FormattedCharSequence styledLeadingSpace = FormattedCharSequence.forward("  indented", bodyStyle);

        FormattedCharSequence stripped = ChatBridgeLineWrapping.withoutVanillaContinuationIndent(styledLeadingSpace);
        assertEquals("  indented", renderText(stripped));

        FormattedCharSequence withVanillaIndent = FormattedCharSequence.composite(
                FormattedCharSequence.codepoint(' ', Style.EMPTY),
                FormattedCharSequence.forward("word", bodyStyle));
        assertEquals("word", renderText(ChatBridgeLineWrapping.withoutVanillaContinuationIndent(withVanillaIndent)));
    }

    private static String renderText(FormattedCharSequence sequence) {
        StringBuilder sb = new StringBuilder();
        sequence.accept((index, style, codePoint) -> {
            sb.appendCodePoint(codePoint);
            return true;
        });
        return sb.toString();
    }
}

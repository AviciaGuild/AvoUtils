package info.avicia.avoutils.features.chatbridge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

/**
 * Adds aligned continuation rails to visual lines produced by Minecraft's chat wrapping.
 */
public final class ChatBridgeLineWrapping {

    private ChatBridgeLineWrapping() {
    }

    public static List<FormattedCharSequence> wrapBridgeMessage(
            List<FormattedCharSequence> initialLines,
            int maxWidth,
            int prefixWidth,
            IntFunction<List<FormattedCharSequence>> wrapAtWidth,
            Component continuationPrefix) {
        return addContinuationPrefixes(
                initialLines,
                maxWidth,
                prefixWidth,
                wrapAtWidth,
                continuationPrefix.getVisualOrderText());
    }

    static List<FormattedCharSequence> addContinuationPrefixes(
            List<FormattedCharSequence> initialLines,
            int maxWidth,
            int prefixWidth,
            IntFunction<List<FormattedCharSequence>> wrapAtWidth,
            FormattedCharSequence prefix) {
        if (initialLines == null || initialLines.size() <= 1) {
            return initialLines;
        }

        List<FormattedCharSequence> wrappedLines = wrapAtWidth.apply(Math.max(1, maxWidth - prefixWidth));
        List<FormattedCharSequence> prefixedLines = new ArrayList<>(wrappedLines.size());
        for (int index = 0; index < wrappedLines.size(); index++) {
            FormattedCharSequence line = wrappedLines.get(index);
            prefixedLines.add(index == 0
                    ? line
                    : FormattedCharSequence.composite(prefix, withoutVanillaContinuationIndent(line)));
        }
        return List.copyOf(prefixedLines);
    }

    /**
     * Minecraft's {@code ComponentRenderUtils.wrapComponents} prepends a single plain space
     * ({@code Style.EMPTY}) to every automatically wrapped continuation line. Strip only that
     * synthetic indent so the continuation rail aligns flush with line 1.
     */
    static FormattedCharSequence withoutVanillaContinuationIndent(FormattedCharSequence line) {
        return sink -> {
            boolean[] first = {true};
            return line.accept((index, style, codePoint) -> {
                if (first[0]) {
                    first[0] = false;
                    if (codePoint == ' ' && Style.EMPTY.equals(style)) {
                        return true;
                    }
                }
                return sink.accept(index, style, codePoint);
            });
        };
    }
}

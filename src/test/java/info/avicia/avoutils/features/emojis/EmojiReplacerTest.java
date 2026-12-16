package info.avicia.avoutils.features.emojis;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;

class EmojiReplacerTest {

    @Test
    void replaceReturnsNullForNullInput() {
        assertNull(EmojiReplacer.replace(null));
        assertNull(EmojiReplacer.replace(null, new EmojiTrie()));
    }

    @Test
    void replaceReturnsSameInstanceWhenNoColonsPresent() {
        Component text = Component.literal("This is a message with no colons at all.");
        assertSame(text, EmojiReplacer.replace(text));
        assertSame(text, EmojiReplacer.replace(text, new EmojiTrie()));
    }

    @Test
    void replaceReturnsSameInstanceForSingleColon() {
        Component text = Component.literal("PlayerName: Hello world!");
        assertSame(text, EmojiReplacer.replace(text));
        assertSame(text, EmojiReplacer.replace(text, new EmojiTrie()));
    }

    @Test
    void replaceLeavesRawUnicodeEmojisUntouched() {
        EmojiTrie trie = new EmojiTrie();
        trie.insert(":catwat:", "\uDB80\uDC00");

        Component text = Component.literal("Good game! 😀 ❤️ 👍");
        assertSame(text, EmojiReplacer.replace(text));
        assertSame(text, EmojiReplacer.replace(text, trie));
    }

    @Test
    void replaceSubstitutesKnownShortcodeWithTrieMappingAndDedicatedEmojiFont() {
        EmojiTrie trie = new EmojiTrie();
        String pua = Character.toString(EmojiFeature.CUSTOM_EMOJI_BASE_CODEPOINT);
        trie.insert(":aga:", pua);

        Component text = Component.literal("Look at this :aga: emoji!");
        Component replaced = EmojiReplacer.replace(text, trie);

        assertNotNull(replaced);
        assertEquals("Look at this " + pua + " emoji!", replaced.getString());

        record StyledSpan(String text, FontDescription font) {}
        List<StyledSpan> spans = new ArrayList<>();
        replaced.visitUnbounded((style, str) -> {
            spans.add(new StyledSpan(str, style.getFont()));
            return Optional.empty();
        }, Style.EMPTY);

        assertEquals(3, spans.size());
        assertEquals(FontDescription.DEFAULT, spans.get(0).font());
        assertEquals("Look at this ", spans.get(0).text());
        assertEquals(EmojiFeature.EMOJI_FONT, spans.get(1).font());
        assertEquals(pua, spans.get(1).text());
        assertEquals(FontDescription.DEFAULT, spans.get(2).font());
        assertEquals(" emoji!", spans.get(2).text());
    }

    @Test
    void replacePreservesTextWhenShortcodeUnknownOrInvalid() {
        EmojiTrie trie = new EmojiTrie();
        trie.insert(":catwat:", "\uDB80\uDC00");

        Component unknown = Component.literal("Unknown :notreal: shortcode");
        assertSame(unknown, EmojiReplacer.replace(unknown, trie));

        Component invalid = Component.literal("Not a shortcode :hello world: here");
        assertSame(invalid, EmojiReplacer.replace(invalid, trie));
    }

    @Test
    void replaceHandlesAdjacentAndConsecutiveColons() {
        EmojiTrie trie = new EmojiTrie();
        String pua = Character.toString(EmojiFeature.CUSTOM_EMOJI_BASE_CODEPOINT);
        trie.insert(":aga:", pua);

        Component adjacent = Component.literal("::aga:");
        Component replacedAdjacent = EmojiReplacer.replace(adjacent, trie);
        assertNotNull(replacedAdjacent);
        assertEquals(":" + pua, replacedAdjacent.getString());

        Component afterUnknown = Component.literal(":unknown::aga:");
        Component replacedAfterUnknown = EmojiReplacer.replace(afterUnknown, trie);
        assertNotNull(replacedAfterUnknown);
        assertEquals(":unknown:" + pua, replacedAfterUnknown.getString());
    }

    @Test
    void replaceSubstitutesDisambiguatedTildeShortcodesAndPreservesHoverName() {
        EmojiTrie trie = new EmojiTrie();
        String puaBase = Character.toString(EmojiFeature.CUSTOM_EMOJI_BASE_CODEPOINT);
        String puaDup = Character.toString(EmojiFeature.CUSTOM_EMOJI_BASE_CODEPOINT + 1);
        trie.insert(":huh:", puaBase);
        trie.insert(":huh~1:", puaDup);

        Component text = Component.literal("wait :huh: and :huh~1:!");
        Component replaced = EmojiReplacer.replace(text, trie);

        assertNotNull(replaced);
        assertEquals("wait " + puaBase + " and " + puaDup + "!", replaced.getString());

        List<String> hoverNames = new ArrayList<>();
        replaced.visitUnbounded((style, str) -> {
            if (style.getHoverEvent() != null) {
                EmojiTooltipHelper.EmojiHoverData data = EmojiTooltipHelper.parseEmojiHover(style.getHoverEvent());
                if (data != null) {
                    hoverNames.add(data.emojiName());
                }
            }
            return Optional.empty();
        }, Style.EMPTY);
        assertEquals(List.of("huh", "huh~1"), hoverNames);
    }
}


package info.avicia.avoutils.features.emojis;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmojiAutocompleteTest {

    @Test
    void matchShortcodesFindsPrefixMatchesCaseInsensitively() {
        Set<String> custom = Set.of(":aga:", ":agabounce:", ":catwat:", ":Avicia:");
        Set<String> standard = Set.of(":apple:", ":agree:");

        List<String> matches = EmojiAutocomplete.matchShortcodes(custom, standard, ":ag");
        // Custom emojis sorted first (:aga:, :agabounce:), then standard (:agree:)
        assertEquals(List.of(":aga:", ":agabounce:", ":agree:"), matches);

        List<String> upperMatches = EmojiAutocomplete.matchShortcodes(custom, standard, ":AV");
        assertEquals(List.of(":Avicia:"), upperMatches);
    }

    @Test
    void matchShortcodesReturnsEmptyOnNoMatchOrEmptyPrefix() {
        Set<String> custom = Set.of(":aga:", ":albin:");
        Set<String> standard = Set.of(":smile:");

        assertTrue(EmojiAutocomplete.matchShortcodes(custom, standard, null).isEmpty());
        assertTrue(EmojiAutocomplete.matchShortcodes(custom, standard, "").isEmpty());
        assertTrue(EmojiAutocomplete.matchShortcodes(custom, standard, ":xyz").isEmpty());
    }

    @Test
    void matchShortcodesCapsAtFifty() {
        Set<String> custom = new HashSet<>();
        for (int i = 0; i < 60; i++) {
            custom.add(String.format(":test%02d:", i));
        }

        List<String> matches = EmojiAutocomplete.matchShortcodes(custom, Set.of(), ":test");
        assertEquals(50, matches.size());
    }

    @Test
    void findAutocompletePrefixHandlesAdjacentColons() {
        // Direct adjacent colon with letters typed: "::aga"
        EmojiAutocomplete.AutocompletePrefix doubleColon = EmojiAutocomplete.findAutocompletePrefix("::aga");
        assertNotNull(doubleColon);
        assertEquals(1, doubleColon.startIndex());
        assertEquals(":aga", doubleColon.prefix());

        // Adjacent colon after completed emoji: ":cat::aga"
        EmojiAutocomplete.AutocompletePrefix afterEmoji = EmojiAutocomplete.findAutocompletePrefix(":cat::aga");
        assertNotNull(afterEmoji);
        assertEquals(5, afterEmoji.startIndex());
        assertEquals(":aga", afterEmoji.prefix());

        // Adjacent colon in command: "/p ::aga"
        EmojiAutocomplete.AutocompletePrefix inCommand = EmojiAutocomplete.findAutocompletePrefix("/p ::aga");
        assertNotNull(inCommand);
        assertEquals(4, inCommand.startIndex());
        assertEquals(":aga", inCommand.prefix());

        // Double colon with no letters yet: "::"
        EmojiAutocomplete.AutocompletePrefix doubleColonOnly = EmojiAutocomplete.findAutocompletePrefix("::");
        assertNotNull(doubleColonOnly);
        assertEquals(1, doubleColonOnly.startIndex());
        assertEquals(":", doubleColonOnly.prefix());

        // Adjacent colon after completed emoji with no letters yet: ":cat::"
        EmojiAutocomplete.AutocompletePrefix afterEmojiOnly = EmojiAutocomplete.findAutocompletePrefix(":cat::");
        assertNotNull(afterEmojiOnly);
        assertEquals(5, afterEmojiOnly.startIndex());
        assertEquals(":", afterEmojiOnly.prefix());

        // Triple colon: ":::"
        EmojiAutocomplete.AutocompletePrefix tripleColon = EmojiAutocomplete.findAutocompletePrefix(":::");
        assertNotNull(tripleColon);
        assertEquals(2, tripleColon.startIndex());
        assertEquals(":", tripleColon.prefix());
    }

    @Test
    void findAutocompletePrefixHandlesStandardTyping() {
        // Start of text
        EmojiAutocomplete.AutocompletePrefix start = EmojiAutocomplete.findAutocompletePrefix(":ag");
        assertNotNull(start);
        assertEquals(0, start.startIndex());
        assertEquals(":ag", start.prefix());

        // Start with only colon
        EmojiAutocomplete.AutocompletePrefix singleColon = EmojiAutocomplete.findAutocompletePrefix(":");
        assertNotNull(singleColon);
        assertEquals(0, singleColon.startIndex());
        assertEquals(":", singleColon.prefix());

        // Space before colon
        EmojiAutocomplete.AutocompletePrefix afterSpace = EmojiAutocomplete.findAutocompletePrefix("hello :ag");
        assertNotNull(afterSpace);
        assertEquals(6, afterSpace.startIndex());
        assertEquals(":ag", afterSpace.prefix());

        // Inside parenthesis
        EmojiAutocomplete.AutocompletePrefix afterParen = EmojiAutocomplete.findAutocompletePrefix("(:ag");
        assertNotNull(afterParen);
        assertEquals(1, afterParen.startIndex());
        assertEquals(":ag", afterParen.prefix());
    }

    @Test
    void findAutocompletePrefixIgnoresNonEmojiAndClosedEmoji() {
        // Closed emoji should not pop up suggestions
        assertNull(EmojiAutocomplete.findAutocompletePrefix(":cat:"));

        // Namespaced identifier (letter immediately before colon)
        assertNull(EmojiAutocomplete.findAutocompletePrefix("minecraft:stone"));

        // URL containing colons and slashes
        assertNull(EmojiAutocomplete.findAutocompletePrefix("http://website.com"));

        // Text with no colon
        assertNull(EmojiAutocomplete.findAutocompletePrefix("hello world"));
        assertNull(EmojiAutocomplete.findAutocompletePrefix(""));
        assertNull(EmojiAutocomplete.findAutocompletePrefix(null));
    }

    @Test
    void autocompleteWithAdjacentColonFindsMatchingShortcodes() {
        Set<String> custom = Set.of(":aga:", ":agabounce:", ":catwat:");
        Set<String> standard = Set.of(":agree:");

        // Simulate typing "::ag"
        EmojiAutocomplete.AutocompletePrefix prefixInfo = EmojiAutocomplete.findAutocompletePrefix("::ag");
        assertNotNull(prefixInfo);

        List<String> matches = EmojiAutocomplete.matchShortcodes(custom, standard, prefixInfo.prefix());
        assertEquals(List.of(":aga:", ":agabounce:", ":agree:"), matches);
    }

    @Test
    void autocompleteSupportsDisambiguatedTildeShortcodes() {
        Set<String> custom = Set.of(":huh:", ":huh~1:", ":huh~2:");

        EmojiAutocomplete.AutocompletePrefix tildePrefix = EmojiAutocomplete.findAutocompletePrefix("wait :huh~");
        assertNotNull(tildePrefix);
        assertEquals(5, tildePrefix.startIndex());
        assertEquals(":huh~", tildePrefix.prefix());
        assertEquals(List.of(":huh~1:", ":huh~2:"), EmojiAutocomplete.matchShortcodes(custom, Set.of(), tildePrefix.prefix()));

        EmojiAutocomplete.AutocompletePrefix fullNumber = EmojiAutocomplete.findAutocompletePrefix(":huh~1");
        assertNotNull(fullNumber);
        assertEquals(":huh~1", fullNumber.prefix());
        assertEquals(List.of(":huh~1:"), EmojiAutocomplete.matchShortcodes(custom, Set.of(), fullNumber.prefix()));

        // Closed disambiguated shortcode does not re-open autocomplete
        assertNull(EmojiAutocomplete.findAutocompletePrefix(":huh~1:"));

        // Typing another shortcode immediately after works
        EmojiAutocomplete.AutocompletePrefix adjacent = EmojiAutocomplete.findAutocompletePrefix(":huh~1::huh");
        assertNotNull(adjacent);
        assertEquals(7, adjacent.startIndex());
        assertEquals(":huh", adjacent.prefix());
    }
}

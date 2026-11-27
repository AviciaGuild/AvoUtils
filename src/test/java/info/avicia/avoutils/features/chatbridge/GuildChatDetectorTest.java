package info.avicia.avoutils.features.chatbridge;

import info.avicia.avoutils.testutil.TextFixtures;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuildChatDetectorTest {

    private static String sampleEncodedItem(int base) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            sb.appendCodePoint(0xF0000 + base + i);
        }
        return sb.toString();
    }

    @Test
    void detectsDirectAndNicknamedGuildChat() {
        GuildChatDetector.Result direct =
                GuildChatDetector.tryDetect("Steve: hello guild :wave:", Component.literal("Steve: hello guild :wave:"));
        assertNotNull(direct);
        assertEquals("Steve", direct.username());
        assertEquals("hello guild :wave:", direct.content());
        assertEquals("Steve\u0000hello guild", direct.dedupKey());
        assertFalse(direct.hasItems());

        Component nickComp = Component.empty()
                .append(TextFixtures.hoverText("avo ignis war dps", "'s real name is CupBoi"))
                .append(": lfg tna");
        GuildChatDetector.Result nicked =
                GuildChatDetector.tryDetect("<1> avo ignis war dps: lfg tna", nickComp);
        assertNotNull(nicked);
        assertEquals("CupBoi", nicked.username());
        assertEquals("lfg tna", nicked.content());
    }

    @Test
    void detectsItemOnlyAndMixedItemGuildChat() {
        String item = sampleEncodedItem(20);
        Component itemOnly = Component.literal("Steve: " + item);
        GuildChatDetector.Result onlyResult = GuildChatDetector.tryDetect("Steve:", itemOnly);
        assertNotNull(onlyResult);
        assertEquals("Steve", onlyResult.username());
        assertTrue(onlyResult.hasItems());
        assertEquals(List.of("", ""), onlyResult.itemParts());
        assertEquals(1, onlyResult.detectedItems().size());
        assertEquals(item, onlyResult.detectedItems().get(0).encodedData());

        Component mixed = Component.literal("Steve: look at " + item + " \"Cool Wand\"!");
        GuildChatDetector.Result mixedResult = GuildChatDetector.tryDetect("Steve: look at \"Cool Wand\"!", mixed);
        assertNotNull(mixedResult);
        assertEquals("Steve", mixedResult.username());
        assertTrue(mixedResult.hasItems());
        assertEquals(List.of("look at ", "!"), mixedResult.itemParts());
        assertEquals("Cool Wand", mixedResult.detectedItems().get(0).craftedName());

        // Real Wynncraft multi-line guild chat with nicknamed speaker, crafted item name, and soft-wrap prefix
        String wrapPrefix = new StringBuilder()
                .appendCodePoint(0xCFFFC)
                .append('\uE001')
                .appendCodePoint(0xD0006)
                .append(' ')
                .toString();
        Component wrappedCrafted = Component.empty()
                .append(TextFixtures.hoverText("avo ignis war dps", "'s real name is CupBoi"))
                .append(": " + item + " \"Pixel SUCKS\"\n" + wrapPrefix + "ancient history");
        GuildChatDetector.Result wrappedResult =
                GuildChatDetector.tryDetect("avo ignis war dps: \"Pixel SUCKS\" ancient history", wrappedCrafted);
        assertNotNull(wrappedResult);
        assertEquals("CupBoi", wrappedResult.username());
        assertTrue(wrappedResult.hasItems());
        assertEquals(List.of("", " ancient history"), wrappedResult.itemParts());
        assertEquals("Pixel SUCKS", wrappedResult.detectedItems().get(0).craftedName());
    }

    @Test
    void returnsNullForEmptyContentOrUnresolvedSpeaker() {
        assertNull(GuildChatDetector.tryDetect("Steve:   ", Component.literal("")));
        assertNull(GuildChatDetector.tryDetect("unresolvable nick: hello", Component.literal("")));
        assertNull(GuildChatDetector.tryDetect("system announcement without colon", Component.literal("")));
        assertNull(GuildChatDetector.tryDetect(null, Component.literal("")));
    }
}

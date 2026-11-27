package info.avicia.avoutils.features.chatbridge;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemEncodingDetectorTest {

    private static String makeItemData(int startOffset, int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) {
            sb.appendCodePoint(0xF0000 + startOffset + i);
        }
        return sb.toString();
    }

    @Test
    void returnsEmptyItemsWhenNoEncodedDataPresent() {
        ItemEncodingDetector.Extraction res = ItemEncodingDetector.extract("hello guild :wave:");
        assertFalse(res.hasItems());
        assertEquals(List.of("hello guild :wave:"), res.rawParts());
    }

    @Test
    void ignoresShortPuaRunsBelowMinLength() {
        String shortRun = makeItemData(0, 5);
        ItemEncodingDetector.Extraction res = ItemEncodingDetector.extract("prefix " + shortRun + " suffix");
        assertFalse(res.hasItems());
    }

    @Test
    void extractsSingleItemAndCraftedName() {
        String item1 = makeItemData(10, 8);
        ItemEncodingDetector.Extraction plain = ItemEncodingDetector.extract("check out " + item1 + "!");
        assertTrue(plain.hasItems());
        assertEquals(1, plain.items().size());
        assertEquals(List.of("check out ", "!"), plain.rawParts());
        assertEquals(item1, plain.items().get(0).encodedData());
        assertNull(plain.items().get(0).craftedName());
        assertEquals("[Shared Item]", plain.items().get(0).fallbackLabel());

        String item2 = makeItemData(50, 7) + Character.toString(0x1000EE);
        ItemEncodingDetector.Extraction crafted = ItemEncodingDetector.extract("my " + item2 + " \"Super Bow\" lol");
        assertTrue(crafted.hasItems());
        assertEquals(1, crafted.items().size());
        assertEquals(List.of("my ", " lol"), crafted.rawParts());
        assertEquals(item2, crafted.items().get(0).encodedData());
        assertEquals("Super Bow", crafted.items().get(0).craftedName());
        assertEquals("[Super Bow]", crafted.items().get(0).fallbackLabel());
    }

    @Test
    void extractsItemOnlyMessage() {
        String item = makeItemData(100, 10);
        ItemEncodingDetector.Extraction res = ItemEncodingDetector.extract(item);
        assertTrue(res.hasItems());
        assertEquals(1, res.items().size());
        assertEquals(List.of("", ""), res.rawParts());
        assertEquals(16, res.items().get(0).hash().length());
    }

    @Test
    void unwrapsSoftLineWrapInsideEncodedItemStream() {
        String partA = makeItemData(1, 5);
        String partB = makeItemData(20, 5);
        String wynnContinuation = "\n§b" + Character.toString(0xCFFFC) + "\uE001" + Character.toString(0xD0006) + " ";
        String raw = "look " + partA + wynnContinuation + partB + " nice";

        ItemEncodingDetector.Extraction res = ItemEncodingDetector.extract(raw);
        assertTrue(res.hasItems());
        assertEquals(1, res.items().size());
        assertEquals(partA + partB, res.items().get(0).encodedData());
        assertEquals(List.of("look ", " nice"), res.rawParts());
    }

    @Test
    void capsExtractedItemsAtMaxAndKeepsDeterministicHashes() {
        StringBuilder msg = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            if (i > 0) msg.append(' ');
            msg.append(makeItemData(i * 20, 8));
        }

        ItemEncodingDetector.Extraction res = ItemEncodingDetector.extract(msg.toString());
        assertEquals(ItemEncodingDetector.MAX_ITEMS, res.items().size());
        assertEquals(ItemEncodingDetector.MAX_ITEMS + 1, res.rawParts().size());
        assertTrue(res.rawParts().get(ItemEncodingDetector.MAX_ITEMS).contains("[Shared Item]"));

        // Different items produce different hashes; same item produces identical hash
        assertNotEquals(res.items().get(0).hash(), res.items().get(1).hash());
        ItemEncodingDetector.Extraction again = ItemEncodingDetector.extract(makeItemData(0, 8));
        assertEquals(res.items().get(0).hash(), again.items().get(0).hash());
    }
}

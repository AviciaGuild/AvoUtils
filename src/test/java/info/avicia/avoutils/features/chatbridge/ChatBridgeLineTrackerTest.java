package info.avicia.avoutils.features.chatbridge;

import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatBridgeLineTrackerTest {

    @BeforeEach
    void setUp() {
        ChatBridgeLineTracker.reset();
    }

    @AfterEach
    void tearDown() {
        ChatBridgeLineTracker.reset();
    }

    @Test
    void firstBridgeLineUsesShieldAndConsecutiveLinesUseContinuationRail() {
        assertTrue(ChatBridgeLineTracker.shouldUseShield());

        Component rail = Component.literal("rail");
        Component first = Component.literal("first");
        ChatBridgeLineTracker.displayBridgeLine(first, rail, true, () -> ChatBridgeLineTracker.onChatMessageAdded(first));

        assertFalse(ChatBridgeLineTracker.shouldUseShield());
        assertSame(rail, ChatBridgeLineTracker.continuationPrefixFor(first));

        Component second = Component.literal("second");
        ChatBridgeLineTracker.displayBridgeLine(second, rail, false, () -> ChatBridgeLineTracker.onChatMessageAdded(second));

        assertFalse(ChatBridgeLineTracker.shouldUseShield());
        assertSame(rail, ChatBridgeLineTracker.continuationPrefixFor(second));
    }

    @Test
    void nonBridgeMessageResetsBlockToShield() {
        Component rail = Component.literal("rail");
        Component bridge = Component.literal("bridge");
        ChatBridgeLineTracker.displayBridgeLine(bridge, rail, true, () -> ChatBridgeLineTracker.onChatMessageAdded(bridge));
        assertFalse(ChatBridgeLineTracker.shouldUseShield());

        ChatBridgeLineTracker.onChatMessageAdded(Component.literal("regular server chat"));
        assertTrue(ChatBridgeLineTracker.shouldUseShield());
        assertNull(ChatBridgeLineTracker.continuationPrefixFor(Component.literal("regular server chat")));
    }

    @Test
    void reAnchorsWithShieldAfterMaxBlockLines() {
        Component rail = Component.literal("rail");
        for (int i = 0; i < ChatBridgeLineTracker.MAX_BLOCK_LINES; i++) {
            boolean useShield = ChatBridgeLineTracker.shouldUseShield();
            assertEqualsBoolean(i == 0, useShield);
            Component line = Component.literal("line-" + i);
            ChatBridgeLineTracker.displayBridgeLine(line, rail, useShield, () -> ChatBridgeLineTracker.onChatMessageAdded(line));
        }

        assertTrue(ChatBridgeLineTracker.shouldUseShield(), "next line after MAX_BLOCK_LINES should show shield again");
    }

    @Test
    void bindsSynchronouslyRewrittenComponentAndRetainsAcrossEmojiReplacement() {
        Component rail = Component.literal("rail");
        Component original = Component.literal("bridge :wave:");
        Component timestampedByWynntils = Component.literal("[12:00] bridge :wave:");
        Component afterEmojis = Component.literal("[12:00] bridge \uF0000");

        ChatBridgeLineTracker.displayBridgeLine(original, rail, true, () -> {
            ChatBridgeLineTracker.onChatMessageAdded(timestampedByWynntils);
            ChatBridgeLineTracker.retain(timestampedByWynntils, afterEmojis);
        });

        assertFalse(ChatBridgeLineTracker.shouldUseShield());
        assertSame(rail, ChatBridgeLineTracker.continuationPrefixFor(original));
        assertSame(rail, ChatBridgeLineTracker.continuationPrefixFor(timestampedByWynntils));
        assertSame(rail, ChatBridgeLineTracker.continuationPrefixFor(afterEmojis));
    }

    @Test
    void resetClearsTrackedLinesAndRestoresShield() {
        Component rail = Component.literal("rail");
        Component bridge = Component.literal("bridge");
        ChatBridgeLineTracker.displayBridgeLine(bridge, rail, true, () -> ChatBridgeLineTracker.onChatMessageAdded(bridge));
        assertFalse(ChatBridgeLineTracker.shouldUseShield());

        ChatBridgeLineTracker.reset();

        assertTrue(ChatBridgeLineTracker.shouldUseShield());
        assertNull(ChatBridgeLineTracker.continuationPrefixFor(bridge));
    }

    private static void assertEqualsBoolean(boolean expected, boolean actual) {
        if (expected) {
            assertTrue(actual);
        } else {
            assertFalse(actual);
        }
    }
}

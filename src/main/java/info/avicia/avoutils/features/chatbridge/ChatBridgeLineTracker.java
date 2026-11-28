package info.avicia.avoutils.features.chatbridge;

import java.util.ArrayDeque;
import java.util.Iterator;
import net.minecraft.network.chat.Component;

/**
 * Tracks consecutive bridged Discord messages (for deciding between the leading shield emblem and
 * continuation rail) and maps displayed bridge {@link Component} instances to their exact styled
 * continuation prefix so {@code ChatComponent} can re-indent wrapped lines even across emoji
 * replacement, Wynntils item/timestamp decoration, and chat window resizes.
 */
public final class ChatBridgeLineTracker {

    static final int MAX_BLOCK_LINES = 18;
    private static final int MAX_REMEMBERED_LINES = 128;

    private record TrackedLine(Component message, Component continuationPrefix) {
    }

    private static final ArrayDeque<TrackedLine> RECENT_LINES = new ArrayDeque<>();
    private static int linesSinceShield = MAX_BLOCK_LINES;
    private static Component pendingContinuationPrefix;

    private ChatBridgeLineTracker() {
    }

    /** Whether the next bridge message should open with the guild shield instead of a rail. */
    public static synchronized boolean shouldUseShield() {
        return linesSinceShield >= MAX_BLOCK_LINES;
    }

    /**
     * Displays a bridge line while tracking its continuation rail so synchronous chat hooks
     * (including Wynntils timestamp or item rewrites) bind to the same rail without closing the
     * active bridge block.
     */
    public static void displayBridgeLine(
            Component line,
            Component continuationPrefix,
            boolean usedShield,
            Runnable display) {
        synchronized (ChatBridgeLineTracker.class) {
            remember(line, continuationPrefix);
            pendingContinuationPrefix = continuationPrefix;
        }
        try {
            display.run();
            synchronized (ChatBridgeLineTracker.class) {
                linesSinceShield = usedShield ? 1 : Math.min(MAX_BLOCK_LINES, linesSinceShield + 1);
            }
        } finally {
            synchronized (ChatBridgeLineTracker.class) {
                pendingContinuationPrefix = null;
            }
        }
    }

    /**
     * Called at the entry of {@code ChatComponent.addMessage}. Binds any synchronously rewritten
     * bridge component to its pending continuation rail, or closes the bridge block when an
     * unrelated chat line arrives.
     */
    public static synchronized void onChatMessageAdded(Component message) {
        if (message == null) {
            return;
        }
        if (pendingContinuationPrefix != null) {
            remember(message, pendingContinuationPrefix);
            return;
        }
        if (findContinuationPrefix(message) != null) {
            return;
        }
        linesSinceShield = MAX_BLOCK_LINES;
    }

    /** Carries a tracked continuation rail across a downstream component rewrite (e.g. emojis). */
    public static synchronized void retain(Component original, Component rewritten) {
        if (original == null || rewritten == null || original == rewritten) {
            return;
        }
        Component prefix = findContinuationPrefix(original);
        if (prefix != null) {
            remember(rewritten, prefix);
        }
    }

    /** Returns the continuation rail prefix for {@code message}, or {@code null} for ordinary chat. */
    public static synchronized Component continuationPrefixFor(Component message) {
        if (message == null) {
            return null;
        }
        return findContinuationPrefix(message);
    }

    /** Clears tracked bridge lines and forces the next bridge message to start with a fresh shield. */
    public static synchronized void reset() {
        RECENT_LINES.clear();
        linesSinceShield = MAX_BLOCK_LINES;
        pendingContinuationPrefix = null;
    }

    private static Component findContinuationPrefix(Component message) {
        Iterator<TrackedLine> it = RECENT_LINES.descendingIterator();
        while (it.hasNext()) {
            TrackedLine entry = it.next();
            if (entry.message() == message) {
                return entry.continuationPrefix();
            }
        }
        return null;
    }

    private static void remember(Component message, Component continuationPrefix) {
        if (message == null || continuationPrefix == null) {
            return;
        }
        if (findContinuationPrefix(message) != null) {
            return;
        }
        RECENT_LINES.addLast(new TrackedLine(message, continuationPrefix));
        while (RECENT_LINES.size() > MAX_REMEMBERED_LINES) {
            RECENT_LINES.removeFirst();
        }
    }
}

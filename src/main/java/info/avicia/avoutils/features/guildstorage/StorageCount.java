package info.avicia.avoutils.features.guildstorage;

import info.avicia.avoutils.features.guildstorage.GuildStorageFeature.StorageSnapshot;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * This client's count of the guild's storage. It starts from the first total it gets, and guild chat moves it from there.
 * <p>
 * Every member's client counts the same guild chat and shares its total through the bot. So a shared total that differs
 * from ours is usually the same count, a few chat lines earlier or later, and we stick to our own. Another total only
 * replaces it if they still differ once nothing has happened for {@link #SETTLE_MS}: then we missed something, or
 * someone's menu showed the real numbers. Until that's clear we don't share ours, so a wrong count doesn't spread.
 * <p>
 * Only does arithmetic, with the time passed in, so tests can run a whole guild of these.
 */
final class StorageCount {

    /** Guild chat, the menu and shared totals of the same moment arrive at most this far apart. */
    static final long SETTLE_MS = 5_000L;
    private static final long SHARE_INTERVAL_MS = 1_000L;

    private record PastTotal(StorageSnapshot total, long forgetAt) {
    }

    private StorageSnapshot total;
    /** What {@link #total} was in the last {@link #SETTLE_MS}, oldest first. */
    private final Deque<PastTotal> pastTotals = new ArrayDeque<>();

    /** The last total that was shared, by another client or by us. */
    private StorageSnapshot lastShared;
    /** Whether our count goes on from {@link #lastShared}: it's at that total, or was moments ago. */
    private boolean inStep;

    /** What the menu showed, as long as our count hasn't arrived at it; null otherwise. */
    private StorageSnapshot menuTotal;
    /** {@link #menuTotal} plus the chat lines since. */
    private StorageSnapshot countFromMenu;

    private long quietAt;
    private long nextShareAt;

    /** The current count; null until the first total. */
    StorageSnapshot total() {
        return total;
    }

    /** Guild chat showed this much being added, or removed if negative. */
    void addFromChat(long emeralds, long aspects, long now) {
        if (total == null || (emeralds == 0 && aspects == 0)) {
            return;
        }
        quietAt = now + SETTLE_MS;
        pastTotals.addLast(new PastTotal(total, now + SETTLE_MS));
        total = total.plus(emeralds, aspects);
        if (total.equals(lastShared)) {
            inStep = true;
        }
        if (menuTotal != null) {
            countFromMenu = countFromMenu.plus(emeralds, aspects);
            if (total.equals(menuTotal)) {
                agreeWithMenu();
            }
        }
    }

    /** The menu showed this total. It can be a moment ahead of guild chat, after a hand-out for example. */
    void readFromMenu(StorageSnapshot read, long now) {
        if (total == null) {
            total = read;
        }
        if (read.equals(total)) {
            agreeWithMenu();
            return;
        }
        quietAt = now + SETTLE_MS;
        menuTotal = read;
        countFromMenu = read;
    }

    /** The bot passed this total on, from another client or from us. */
    void receiveShared(StorageSnapshot received, long now) {
        if (received.equals(lastShared)) {
            return;
        }
        if (total == null) {
            total = received;
        }
        quietAt = now + SETTLE_MS;
        lastShared = received;
        inStep = received.equals(total) || pastTotals.stream().anyMatch(past -> past.total().equals(received));
    }

    /** Has to be called every tick: takes over a total that still differs from ours, once it has been quiet. */
    void settle(long now) {
        while (!pastTotals.isEmpty() && pastTotals.getFirst().forgetAt() <= now) {
            pastTotals.removeFirst();
        }
        if (now < quietAt) {
            return;
        }
        if (menuTotal != null) {
            total = countFromMenu;
            agreeWithMenu();
        } else if (!inStep && lastShared != null) {
            total = lastShared;
            inStep = true;
        }
    }

    /** The total to share now; null if there's nothing new, it's unclear whether ours is right, or we only just shared. */
    StorageSnapshot nextToShare(long now) {
        if (total == null || !inStep || menuTotal != null || total.equals(lastShared) || now < nextShareAt) {
            return null;
        }
        nextShareAt = now + SHARE_INTERVAL_MS;
        lastShared = total;
        return total;
    }

    void reset() {
        total = null;
        pastTotals.clear();
        lastShared = null;
        inStep = false;
        menuTotal = null;
        countFromMenu = null;
        quietAt = 0;
        nextShareAt = 0;
    }

    /** Our count is what the menu shows, so it's right, whatever the others shared. */
    private void agreeWithMenu() {
        menuTotal = null;
        countFromMenu = null;
        inStep = true;
    }
}

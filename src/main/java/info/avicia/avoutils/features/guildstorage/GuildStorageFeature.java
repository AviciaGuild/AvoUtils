package info.avicia.avoutils.features.guildstorage;

import com.google.gson.JsonObject;
import info.avicia.avoutils.AvoUtilsMod;
import info.avicia.avoutils.core.AvoFeature;
import info.avicia.avoutils.core.auth.AvoAuthService;
import info.avicia.avoutils.core.chat.GuildChat;
import info.avicia.avoutils.core.chat.RaidDetector;
import info.avicia.avoutils.core.chat.RewardDetector;
import info.avicia.avoutils.core.config.ModConfig;
import info.avicia.avoutils.core.util.Deduplicator;
import info.avicia.avoutils.core.util.ItemUtil;
import info.avicia.avoutils.core.util.PacketTextNormalizer;
import info.avicia.avoutils.core.util.PlayerUtil;
import info.avicia.avoutils.core.util.WynnPillUtil;
import info.avicia.avoutils.core.util.WynncraftServerPolicy.Scope;
import info.avicia.avoutils.core.websocket.AvoWebSocketManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import java.util.List;
import java.util.function.LongConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tracks guild emerald/aspect storage and notifies on configurable threshold
 * crossings. Receives data from three sources, which {@link StorageCount} makes one count of:
 *   Menu scanning: absolute counts from item lore on the member list menu, when the server sends its items
 *   Chat deltas: raid rewards (+emeralds/+aspects) and reward grants (-emeralds/-aspects)
 *   Remote snapshots: crowdsourced via AvoBot WebSocket relay
 */
public class GuildStorageFeature implements AvoFeature {

    private static final String EVT_GUILD_STORAGE = "guild_storage_snapshot";
    private static final long RAID_DEDUPE_MS = 5_000L;

    // ── Menu patterns ───────────────────────────────────────────────────
    /** The guild's own menus are titled "Avicia: Members", "Avicia: Diplomacy" and so on. */
    private static final String GUILD_MENU_PREFIX = "Avicia: ";
    private static final Pattern EMERALDS_PATTERN =
            Pattern.compile("(?i)^emeralds:\\s*([\\d, ]+)\\s*/\\s*([\\d, ]+)$");
    private static final Pattern ASPECTS_PATTERN =
            Pattern.compile("(?i)^aspects:\\s*([\\d, ]+)\\s*/\\s*([\\d, ]+)$");
    private static final String REWARDS_UNAVAILABLE = "rewards are unavailable";

    private ModConfig config;
    private final Deduplicator raidDeduper = new Deduplicator(RAID_DEDUPE_MS);

    // ── Tracked state ───────────────────────────────────────────────────
    private final StorageCount count = new StorageCount();
    private final MenuChangeDetector menuChanges = new MenuChangeDetector();

    // Kept by reset(), so storage that stays full alerts once per game session and not at every login
    private boolean emeraldNotified;
    private boolean aspectNotified;

    public boolean isGuildMember() {
        return AvoAuthService.getInstance().isGuildMember();
    }

    private boolean isActive() {
        return config != null && isGuildMember();
    }

    private boolean areNotifsEnabled() {
        return config != null && config.guildStorageNotifsEnabled;
    }

    @Override
    public void onServerScopeChanged(Scope newScope) {
        if (newScope != Scope.MAIN) {
            reset();
        }
    }

    @Override
    public void initialize(ModConfig config) {
        this.config = config;

        AvoWebSocketManager.getInstance().registerConnectionDemand("guildstorage", this::isActive);

        AvoWebSocketManager.getInstance().registerListener(EVT_GUILD_STORAGE, json -> {
            if (!isActive()) return;
            try {
                onRemoteSnapshot(new StorageSnapshot(
                        json.get("emerald_current").getAsLong(),
                        json.get("emerald_max").getAsLong(),
                        json.get("aspect_current").getAsLong(),
                        json.get("aspect_max").getAsLong()));
            } catch (Exception e) {
                AvoUtilsMod.LOGGER.warn("[AvoUtils] [GuildStorage] Malformed remote snapshot", e);
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());

        AvoUtilsMod.LOGGER.info("[AvoUtils] [GuildStorage] Initialized. Emerald threshold: {}%, Aspect threshold: {}%",
                config.guildStorageEmeraldThresholdPercent, config.guildStorageAspectThresholdPercent);
    }

    // ── Menu scanning (called from AbstractContainerScreenMixin) ────────

    public void onContainerRender(AbstractContainerMenu handler, Component title) {
        if (!isActive() || handler == null) return;
        if (Minecraft.getInstance().player == null) return;
        scanMenu(handler.slots, title);
    }

    /**
     * Runs every frame that a menu is open, and reading all its items takes milliseconds. So it only reads the guild's
     * own menus, and only when the server has sent items.
     */
    void scanMenu(List<Slot> slots, Component title) {
        if (!menuChanges.hasNewItems(slots) || !isGuildMenu(title)) return;

        StorageSnapshot snapshot = extractSnapshot(slots);
        if (snapshot == null) return;

        updateCount(now -> count.readFromMenu(snapshot, now));
    }

    static boolean isGuildMenu(Component title) {
        return title != null && PacketTextNormalizer.normalizeForParsing(title.getString())
                .regionMatches(true, 0, GUILD_MENU_PREFIX, 0, GUILD_MENU_PREFIX.length());
    }

    // ── Chat delta consumers ────────────────────────────────────────────

    public void onSystemChat(Component message) {
        if (message == null || !isActive() || !isSeeded()) return;
        if (!GuildChat.isGuildChat(message)) return;

        String cleaned = PacketTextNormalizer.normalizeForParsing(message.getString());
        if (cleaned.isEmpty()) return;

        RaidDetector.RaidResult raid = RaidDetector.tryDetect(cleaned, message);
        if (raid != null) {
            if (!raidDeduper.isDuplicate(raid.dedupKey())) {
                onRaidDelta(raid.emeralds(), raid.aspects());
            }
            return;
        }

        RewardDetector.RewardResult reward = RewardDetector.tryDetect(cleaned, message);
        if (reward != null && reward.tomeCount() == 0) {
            onRewardDelta(-reward.emeraldAmount(), -reward.aspectAmount());
        }
    }

    public void onRaidDelta(int emeralds, int aspects) {
        if (!isActive() || !isSeeded()) return;
        updateCount(now -> count.addFromChat(emeralds, aspects, now));
    }

    public void onRewardDelta(long emeraldDelta, long aspectDelta) {
        if (!isActive() || !isSeeded()) return;
        updateCount(now -> count.addFromChat(emeraldDelta, aspectDelta, now));
    }

    // ── State mutation ──────────────────────────────────────────────────

    void onRemoteSnapshot(StorageSnapshot snapshot) {
        if (!isActive()) return;
        updateCount(now -> count.receiveShared(snapshot, now));
        AvoUtilsMod.LOGGER.debug("[AvoUtils] [GuildStorage] Received {}, count is now {}", snapshot, count.total());
    }

    /** Every client tick. */
    void tick() {
        if (!isActive()) return;
        updateCount(count::settle);
        shareCount();
    }

    /** Runs {@code change} on the count with the current time, and alerts if that takes it over a threshold. */
    private void updateCount(LongConsumer change) {
        StorageSnapshot before = count.total();
        change.accept(System.currentTimeMillis());
        StorageSnapshot after = count.total();
        if (after != null && !after.equals(before)) {
            checkAndNotify(before, after);
        }
    }

    private boolean isSeeded() {
        return count.total() != null;
    }

    // ── Threshold checks ────────────────────────────────────────────────

    /** {@code before} is null for the first count after a login, which alerts too if it's over a threshold already. */
    private void checkAndNotify(StorageSnapshot before, StorageSnapshot after) {
        emeraldNotified = notifyIfReached("Emeralds", emeraldNotified, config.guildStorageEmeraldThresholdPercent,
                before != null ? fraction(before.emeraldCurrent, before.emeraldMax) : 0,
                fraction(after.emeraldCurrent, after.emeraldMax));
        aspectNotified = notifyIfReached("Aspects", aspectNotified, config.guildStorageAspectThresholdPercent,
                before != null ? fraction(before.aspectCurrent, before.aspectMax) : 0,
                fraction(after.aspectCurrent, after.aspectMax));
    }

    /** Alerts if the threshold was crossed and there was no alert yet. Returns whether there has been one since. */
    private boolean notifyIfReached(String resourceName, boolean notified, int thresholdPercent,
                                    double before, double after) {
        double threshold = thresholdPercent / 100.0;
        if (after < threshold) return false;
        if (notified || before >= threshold) return notified;
        notifyThreshold(resourceName, thresholdPercent);
        return true;
    }

    private static double fraction(long current, long max) {
        return max > 0 ? (double) current / max : 0;
    }

    // ── Sharing ─────────────────────────────────────────────────────────

    private void shareCount() {
        AvoWebSocketManager socket = AvoWebSocketManager.getInstance();
        if (!socket.isConnected()) return;
        StorageSnapshot total = count.nextToShare(System.currentTimeMillis());
        if (total == null) return;

        JsonObject payload = new JsonObject();
        payload.addProperty("emerald_current", total.emeraldCurrent);
        payload.addProperty("emerald_max", total.emeraldMax);
        payload.addProperty("aspect_current", total.aspectCurrent);
        payload.addProperty("aspect_max", total.aspectMax);
        socket.sendEvent(EVT_GUILD_STORAGE, payload);
    }

    // ── Notification ────────────────────────────────────────────────────

    private void notifyThreshold(String resourceName, int thresholdPercent) {
        if (!areNotifsEnabled()) return;
        Component message = WynnPillUtil.createPrefixedPill("AvoUtils", false)
                .append(Component.literal(resourceName).withStyle(ChatFormatting.GOLD))
                .append(Component.literal(" storage reached ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(thresholdPercent + "%").withStyle(ChatFormatting.GREEN));
        showAlert(message, config.guildStorageNotifSoundsEnabled);
    }

    /**
     * Shows a threshold message in chat, plus the same ping as Party Finder notifications when
     * {@code withSound} is set. Package-private so tests can capture alerts without a game client.
     */
    void showAlert(Component message, boolean withSound) {
        Minecraft.getInstance().execute(() -> {
            var player = Minecraft.getInstance().player;
            if (player != null) {
                player.sendSystemMessage(message);
                if (withSound) {
                    player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
                }
            }
        });
    }

    public void reset() {
        count.reset();
        menuChanges.reset();
    }

    // ── Menu snapshot extraction ────────────────────────────────────────

    static StorageSnapshot extractSnapshot(List<Slot> slots) {
        for (Slot slot : slots) {
            if (slot == null || slot.container instanceof Inventory || !slot.hasItem()) continue;
            StorageSnapshot snapshot = parseSnapshot(slot.getItem());
            if (snapshot != null) return snapshot;
        }
        return null;
    }

    static StorageSnapshot parseSnapshot(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        return parseSnapshotLines(ItemUtil.loreLines(stack));
    }

    static StorageSnapshot parseSnapshotLines(List<String> rawLines) {
        if (rawLines == null || rawLines.isEmpty()) return null;
        long emCur = -1, emMax = -1, asCur = -1, asMax = -1;
        for (String rawLine : rawLines) {
            String line = PacketTextNormalizer.normalizeForParsing(rawLine);
            if (line.isEmpty()) continue;
            if (PlayerUtil.containsIgnoreCase(line, REWARDS_UNAVAILABLE)) return null;
            Matcher em = EMERALDS_PATTERN.matcher(line);
            if (em.matches()) { emCur = parseNumber(em.group(1)); emMax = parseNumber(em.group(2)); continue; }
            Matcher as = ASPECTS_PATTERN.matcher(line);
            if (as.matches()) { asCur = parseNumber(as.group(1)); asMax = parseNumber(as.group(2)); }
        }
        if (emCur < 0 || emMax <= 0 || asCur < 0 || asMax <= 0) return null;
        return new StorageSnapshot(emCur, emMax, asCur, asMax);
    }

    private static long parseNumber(String raw) {
        if (raw == null) return -1;
        try {
            String stripped = raw.replace(",", "").replace(" ", "").trim();
            if (stripped.isEmpty()) return -1;
            return Long.parseLong(stripped);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    record StorageSnapshot(long emeraldCurrent, long emeraldMax, long aspectCurrent, long aspectMax) {

        /** The storage after adding this much, or removing it if negative. It can't be less than empty or more than full. */
        StorageSnapshot plus(long emeralds, long aspects) {
            return new StorageSnapshot(add(emeraldCurrent, emeralds, emeraldMax), emeraldMax,
                    add(aspectCurrent, aspects, aspectMax), aspectMax);
        }

        private static long add(long current, long amount, long max) {
            return Math.clamp(current + amount, 0, Math.max(current, max));
        }
    }
}

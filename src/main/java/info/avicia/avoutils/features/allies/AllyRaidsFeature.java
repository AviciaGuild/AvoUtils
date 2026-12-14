package info.avicia.avoutils.features.allies;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import info.avicia.avoutils.AvoUtilsMod;
import info.avicia.avoutils.core.AvoFeature;
import info.avicia.avoutils.core.auth.AvoAuthService;
import info.avicia.avoutils.core.chat.GuildChat;
import info.avicia.avoutils.core.chat.RaidDetector;
import info.avicia.avoutils.core.config.ModConfig;
import info.avicia.avoutils.core.party.InGamePartyTracker;
import info.avicia.avoutils.core.util.ClientThread;
import info.avicia.avoutils.core.util.Deduplicator;
import info.avicia.avoutils.core.util.PacketTextNormalizer;
import info.avicia.avoutils.core.util.PlayerUtil;
import info.avicia.avoutils.core.util.WynncraftServerPolicy;
import info.avicia.avoutils.core.util.WynncraftServerPolicy.Scope;
import info.avicia.avoutils.core.websocket.AvoWebSocketManager;
import info.avicia.avoutils.features.allies.gui.AllyRaidsPanel;
import info.avicia.avoutils.features.allies.gui.AllyRaidsPanelLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Guild raids with allied guilds: tells the backend about the ones the player is in, and shows beside the Diplomacy
 * menu when the last one with each ally was.
 */
public class AllyRaidsFeature implements AvoFeature {
    private static final String EVT_GUILD_RAID_PARTY = "guild_raid_party";
    private static final String EVT_GUILD_ALLIES = "guild_allies";
    private static final long RAID_DEDUPE_MS = 5_000;
    private static final int MAX_ALLIES = 16;
    private static final Comparator<AlliedGuild> LAST_RAIDED_FIRST = Comparator
            .comparing(AlliedGuild::lastGraidAt, Comparator.nullsLast(Comparator.<Long>reverseOrder()))
            .thenComparing(AlliedGuild::name, String.CASE_INSENSITIVE_ORDER);

    /**
     * An allied guild as the backend knows it, with times in seconds: since when it knows of the alliance, and when
     * the last guild raid with the guild was (null if it knows of none).
     */
    public record AlliedGuild(String name, String tag, long addedAt, Long lastGraidAt) {
        public String label() {
            return tag != null ? name + " [" + tag + "]" : name;
        }
    }

    private final AllyRaidReporter reporter;
    private final Deduplicator raidDeduper = new Deduplicator(RAID_DEDUPE_MS);
    /** Null until the backend sent them, which it only does to guild management. */
    private List<AlliedGuild> allies;
    private int version;
    private AllyRaidsPanel panel;

    public AllyRaidsFeature() {
        this(new MinecraftGame());
    }

    AllyRaidsFeature(AllyRaidReporter.Game game) {
        this.reporter = new AllyRaidReporter(game, System::currentTimeMillis);
    }

    @Override
    public void initialize(ModConfig config) {
        AvoWebSocketManager.getInstance().registerListener(EVT_GUILD_ALLIES, this::onAllies);
        InGamePartyTracker.getInstance().addPartyListAnswerListener(this::onPartyList);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            reporter.reset();
            ClientThread.run(this::forgetAllies);
        });
    }

    @Override
    public void onServerScopeChanged(Scope newScope) {
        if (newScope != Scope.MAIN) {
            reporter.reset();
        }
    }

    // ── Reporting the player's guild raids with other guilds ────────────

    /** Called from ClientPacketListenerMixin for every system chat message, on the client thread. */
    public void onSystemChat(Component message) {
        if (message == null || !GuildChat.isGuildChat(message)) {
            return;
        }
        RaidDetector.RaidResult raid = RaidDetector.tryDetect(
                PacketTextNormalizer.normalizeForParsing(message.getString()), message);
        if (raid != null && !raidDeduper.isDuplicate(raid.dedupKey())) {
            reporter.onRaid(raid.players());
        }
    }

    void onPartyList(List<String> members) {
        reporter.onPartyList(members);
    }

    // ── The allied guilds, for the panel ────────────────────────────────

    /** Changes whenever the panel's rows must be rebuilt. */
    public int version() {
        return version;
    }

    /** The allied guilds, the one last raided with first. Empty until the backend sent them. */
    public List<AlliedGuild> allies() {
        return allies != null ? allies : List.of();
    }

    void onAllies(JsonObject json) {
        List<AlliedGuild> parsed = parseAllies(json);
        if (parsed != null) {
            allies = parsed;
            version++;
        }
    }

    /** The backend sends them again on the next connection, if the player is still guild management. */
    void forgetAllies() {
        allies = null;
        version++;
    }

    /** The allied guilds of the backend's {@code guild_allies} message; null if it has none to read. */
    static List<AlliedGuild> parseAllies(JsonObject json) {
        if (json == null || !json.has("allies") || !json.get("allies").isJsonArray()) {
            return null;
        }
        List<AlliedGuild> parsed = new ArrayList<>();
        for (JsonElement element : json.getAsJsonArray("allies")) {
            if (parsed.size() == MAX_ALLIES) {
                break;
            }
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject entry = element.getAsJsonObject();
            String name = string(entry, "name");
            if (name == null || name.isBlank()) {
                continue;
            }
            Long addedAt = number(entry, "added_at");
            parsed.add(new AlliedGuild(name, string(entry, "tag"), addedAt != null ? addedAt : 0,
                    number(entry, "last_graid_at")));
        }
        parsed.sort(LAST_RAIDED_FIRST);
        return List.copyOf(parsed);
    }

    private static String string(JsonObject object, String key) {
        return object.get(key) instanceof JsonPrimitive value && value.isString() ? value.getAsString() : null;
    }

    private static Long number(JsonObject object, String key) {
        return object.get(key) instanceof JsonPrimitive value && value.isNumber() ? value.getAsLong() : null;
    }

    // ── Container screen hooks (AbstractContainerScreenMixin) ───────────

    public void renderPanel(AbstractContainerScreen<?> screen, GuiGraphics graphics, int mouseX, int mouseY,
                            int leftPos, int topPos, int imageHeight) {
        if (!showsPanel(screen)) {
            return;
        }
        if (panel == null) {
            panel = new AllyRaidsPanel(this);
        }
        panel.render(graphics, mouseX, mouseY,
                new AllyRaidsPanelLayout(screen.width, screen.height, leftPos, topPos, imageHeight));
    }

    /** True if the click was on the panel, so it doesn't reach the menu as a click outside it. */
    public boolean onMouseClicked(AbstractContainerScreen<?> screen, MouseButtonEvent click) {
        return panel != null && showsPanel(screen) && panel.contains(click.x(), click.y());
    }

    public boolean onMouseScrolled(AbstractContainerScreen<?> screen, double mouseX, double mouseY, double amount) {
        return panel != null && showsPanel(screen) && panel.mouseScrolled(mouseX, mouseY, amount);
    }

    /** The panel is for guild management, beside the Diplomacy menu, once the backend sent the allied guilds. */
    private boolean showsPanel(AbstractContainerScreen<?> screen) {
        return allies != null && DiplomacyMenu.isDiplomacyMenu(screen.getTitle().getString())
                && AvoAuthService.getInstance().isGuildMember() && WynncraftServerPolicy.isNetworkingAllowed();
    }

    private static final class MinecraftGame implements AllyRaidReporter.Game {
        @Override
        public boolean isSelf(String name) {
            return PlayerUtil.isSelf(name);
        }

        @Override
        public boolean canReport() {
            return AvoAuthService.getInstance().isGuildMember() && AvoWebSocketManager.getInstance().isConnected();
        }

        @Override
        public void requestPartyList() {
            InGamePartyTracker.getInstance().triggerPartyList();
        }

        @Override
        public void send(List<String> party) {
            JsonArray names = new JsonArray();
            party.forEach(names::add);
            JsonObject payload = new JsonObject();
            payload.add("party", names);
            AvoWebSocketManager.getInstance().sendEvent(EVT_GUILD_RAID_PARTY, payload);
            AvoUtilsMod.LOGGER.info("[AvoUtils] [Allies] Sent the party of a guild raid with other guilds: {}", party);
        }
    }
}

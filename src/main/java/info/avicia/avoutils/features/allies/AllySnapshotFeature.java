package info.avicia.avoutils.features.allies;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import info.avicia.avoutils.AvoUtilsMod;
import info.avicia.avoutils.core.AvoFeature;
import info.avicia.avoutils.core.auth.AvoAuthService;
import info.avicia.avoutils.core.config.ModConfig;
import info.avicia.avoutils.core.util.PacketTextNormalizer;
import info.avicia.avoutils.core.util.WynncraftServerPolicy.Scope;
import info.avicia.avoutils.core.websocket.AvoWebSocketManager;
import info.avicia.avoutils.features.allies.DiplomacyMenu.Ally;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.world.item.ItemStack;

/**
 * Tells the backend which guilds we're allied to each time we read the guild's ally menu.
 */
public class AllySnapshotFeature implements AvoFeature {

    private static final String EVT_GUILD_ALLY_SNAPSHOT = "guild_ally_snapshot";
    private static final int NO_MENU = -1;

    @FunctionalInterface
    interface Sender {
        /** Sends the allied guilds to the backend. False if that isn't possible right now. */
        boolean send(List<Ally> allies);
    }

    private final Sender sender;

    // The open ally menu's container, what was sent for it, and whether its items were reported as unreadable
    private int menuId = NO_MENU;
    private List<Ally> sentForMenu;
    private boolean warnedForMenu;

    public AllySnapshotFeature() {
        this(AllySnapshotFeature::sendToBackend);
    }

    AllySnapshotFeature(Sender sender) {
        this.sender = sender;
    }

    @Override
    public void initialize(ModConfig config) {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> forgetMenu());
    }

    @Override
    public void onServerScopeChanged(Scope newScope) {
        if (newScope != Scope.MAIN) {
            forgetMenu();
        }
    }

    /** The server opened a menu (called from MenuPacketMixin). */
    public void onMenuOpened(int containerId, String title) {
        forgetMenu();
        if (DiplomacyMenu.isDiplomacyMenu(title)) {
            menuId = containerId;
        }
    }

    /** The server sent a menu's items (called from MenuPacketMixin): the menu's own first, then the inventory's. */
    public void onMenuItems(int containerId, List<ItemStack> items) {
        if (containerId != menuId || items == null) {
            return;
        }
        int count = Math.min(items.size(), DiplomacyMenu.LAST_ALLY_SLOT + 1);
        List<String> names = new ArrayList<>(count);
        for (ItemStack stack : items.subList(0, count)) {
            names.add(stack == null || stack.isEmpty() ? null : stack.getHoverName().getString());
        }
        onMenuItemNames(containerId, names);
    }

    /** {@link #onMenuItems} with the items' names by slot: null for an empty slot. */
    void onMenuItemNames(int containerId, List<String> itemNames) {
        if (containerId != menuId) {
            return;
        }
        List<Ally> allies = DiplomacyMenu.parseAllies(itemNames);
        if (allies == null) {
            warnUnreadable(itemNames);
            return;
        }
        if (allies.equals(sentForMenu)) {
            return;
        }
        if (sender.send(allies)) {
            sentForMenu = allies;
            AvoUtilsMod.LOGGER.info("[AvoUtils] [Allies] Sent the {} allied guilds of the Diplomacy menu", allies.size());
        }
    }

    /** Says once per menu which items couldn't be read, when the menu is complete: its layout may have changed. */
    private void warnUnreadable(List<String> itemNames) {
        if (warnedForMenu || itemNames == null || itemNames.size() <= DiplomacyMenu.LAST_ALLY_SLOT) {
            return;
        }
        warnedForMenu = true;
        List<String> shown = new ArrayList<>();
        for (String name : itemNames.subList(DiplomacyMenu.FIRST_ALLY_SLOT, DiplomacyMenu.LAST_ALLY_SLOT + 1)) {
            shown.add(PacketTextNormalizer.normalizeForParsing(name));
        }
        AvoUtilsMod.LOGGER.warn("[AvoUtils] [Allies] Can't read the allied guilds from the Diplomacy menu: {}", shown);
    }

    private void forgetMenu() {
        menuId = NO_MENU;
        sentForMenu = null;
        warnedForMenu = false;
    }

    /** Only guild members report the allied guilds, and only while the gateway is connected. */
    private static boolean sendToBackend(List<Ally> allies) {
        AvoWebSocketManager ws = AvoWebSocketManager.getInstance();
        if (!AvoAuthService.getInstance().isGuildMember() || !ws.isConnected()) {
            AvoUtilsMod.LOGGER.info("[AvoUtils] [Allies] Not sending the allied guilds: not connected as a guild member");
            return false;
        }
        JsonArray guilds = new JsonArray();
        for (Ally ally : allies) {
            JsonObject guild = new JsonObject();
            guild.addProperty("name", ally.name());
            guild.addProperty("tag", ally.tag());
            guilds.add(guild);
        }
        JsonObject payload = new JsonObject();
        payload.add("guilds", guilds);
        ws.sendEvent(EVT_GUILD_ALLY_SNAPSHOT, payload);
        return true;
    }
}

package info.avicia.avoutils;

import info.avicia.avoutils.core.AvoFeature;
import info.avicia.avoutils.core.config.ModConfig;
import info.avicia.avoutils.features.allies.AllyRaidsFeature;
import info.avicia.avoutils.features.allies.AllySnapshotFeature;
import info.avicia.avoutils.features.anniparty.AnniPartyFeature;
import info.avicia.avoutils.features.emojis.EmojiFeature;
import info.avicia.avoutils.features.partyfinder.PartyFinderFeature;
import info.avicia.avoutils.core.command.AvoCommands;
import info.avicia.avoutils.core.gui.ContainerScreenScroll;
import info.avicia.avoutils.features.chatbridge.ChatBridgeFeature;
import info.avicia.avoutils.features.guildstorage.GuildStorageFeature;
import info.avicia.avoutils.features.rewards.RewardsFeature;
import info.avicia.avoutils.features.updater.UpdateFeature;
import info.avicia.avoutils.features.wardetector.WarDetectorFeature;
import info.avicia.avoutils.core.auth.AvoAuthService;
import info.avicia.avoutils.core.websocket.AvoWebSocketManager;
import info.avicia.avoutils.core.party.InGamePartyTracker;
import info.avicia.avoutils.core.util.WynncraftServerPolicy;
import info.avicia.avoutils.core.util.WynncraftServerPolicy.Scope;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public class AvoUtilsMod implements ClientModInitializer {
    public static final String MOD_ID = "avoutils";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static AvoUtilsMod instance;

    private ModConfig config;
    private final List<AvoFeature> features = new ArrayList<>();

    @Override
    public void onInitializeClient() {
        instance = this;

        // Load configs
        config = ModConfig.load();

        // Initialize core services
        AvoAuthService.initialize(config);
        AvoWebSocketManager.initialize(config);

        // Register mod features
        registerFeature(new PartyFinderFeature());
        registerFeature(new AnniPartyFeature());
        registerFeature(new EmojiFeature());
        registerFeature(new ChatBridgeFeature());
        registerFeature(new WarDetectorFeature());
        registerFeature(new GuildStorageFeature());
        registerFeature(new RewardsFeature());
        registerFeature(new AllySnapshotFeature());
        registerFeature(new AllyRaidsFeature());
        registerFeature(new UpdateFeature());

        // Initialize all registered features
        for (AvoFeature feature : features) {
            feature.initialize(config);
        }

        // Initialize server policy tracking
        WynncraftServerPolicy.initialize();
        WynncraftServerPolicy.addScopeChangeListener(this::onServerScopeChanged);
        ClientTickEvents.END_CLIENT_TICK.register(InGamePartyTracker.getInstance()::tick);
        ContainerScreenScroll.register();

        // Register commands
        AvoCommands.register(features);

        LOGGER.info("[AvoUtils] Mod initialized.");
    }

    private void onServerScopeChanged(Scope newScope) {
        if (newScope != Scope.MAIN) {
            AvoWebSocketManager.getInstance().disconnect();
        }
        if (newScope == Scope.BLOCKED) {
            InGamePartyTracker.getInstance().reset();
        }
        for (AvoFeature feature : features) {
            feature.onServerScopeChanged(newScope);
        }
    }

    private void registerFeature(AvoFeature feature) {
        features.add(feature);
    }

    public static AvoUtilsMod getInstance() {
        return instance;
    }

    public ModConfig getConfig() {
        return config;
    }

    public <T extends AvoFeature> T getFeature(Class<T> featureClass) {
        int size = features.size();
        for (int i = 0; i < size; i++) {
            AvoFeature feature = features.get(i);
            if (featureClass.isInstance(feature)) {
                return featureClass.cast(feature);
            }
        }
        return null;
    }
}

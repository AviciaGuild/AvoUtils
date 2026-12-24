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
import java.util.function.Consumer;
import java.util.function.Supplier;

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

        // Start the mod features
        startFeature(PartyFinderFeature::new);
        startFeature(AnniPartyFeature::new);
        startFeature(EmojiFeature::new);
        startFeature(ChatBridgeFeature::new);
        startFeature(WarDetectorFeature::new);
        startFeature(GuildStorageFeature::new);
        startFeature(RewardsFeature::new);
        startFeature(AllySnapshotFeature::new);
        startFeature(AllyRaidsFeature::new);
        startFeature(UpdateFeature::new);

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
            runSafely(feature, f -> f.onServerScopeChanged(newScope));
        }
    }

    /** Creates and initializes a feature. One that fails is left out, so the game and the other features still start. */
    void startFeature(Supplier<AvoFeature> constructor) {
        try {
            AvoFeature feature = constructor.get();
            feature.initialize(config);
            features.add(feature);
        } catch (Exception | LinkageError e) {
            LOGGER.error("[AvoUtils] A feature couldn't start, so it's off", e);
        }
    }

    /** Runs {@code action} for one feature and logs its error, so the game and the other features go on. */
    private static <T extends AvoFeature> void runSafely(T feature, Consumer<T> action) {
        try {
            action.accept(feature);
        } catch (Exception | LinkageError e) {
            LOGGER.error("[AvoUtils] Error in {}", feature.getClass().getSimpleName(), e);
        }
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

    /** Runs {@code action} with a feature, if it's there. Its error is logged and goes no further. */
    public <T extends AvoFeature> void withFeature(Class<T> featureClass, Consumer<T> action) {
        T feature = getFeature(featureClass);
        if (feature != null) {
            runSafely(feature, action);
        }
    }
}

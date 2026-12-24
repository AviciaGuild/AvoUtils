package info.avicia.avoutils.features.guildstorage;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import info.avicia.avoutils.core.auth.AvoAuthService;
import info.avicia.avoutils.core.config.ModConfig;
import info.avicia.avoutils.core.websocket.AvoWebSocketManager;
import info.avicia.avoutils.core.util.WynncraftServerPolicy;
import info.avicia.avoutils.features.guildstorage.GuildStorageFeature.StorageSnapshot;
import info.avicia.avoutils.testutil.ItemFixtures;
import info.avicia.avoutils.testutil.TestReflection;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.Slot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GuildStorageFeatureTest {

    @BeforeEach
    void setUp() {
        WynncraftServerPolicy.setScopeOverride(() -> WynncraftServerPolicy.Scope.MAIN);
    }

    @AfterEach
    void tearDown() {
        WynncraftServerPolicy.setScopeOverride(null);
    }

    @Test
    void parseSnapshotLinesParsesEmeraldsAndAspects() {
        GuildStorageFeature.StorageSnapshot snapshot = GuildStorageFeature.parseSnapshotLines(
                List.of("Emeralds: 1,000 / 5,000", "Aspects: 500 / 1,000"));

        assertNotNull(snapshot);
        assertEquals(1000L, snapshot.emeraldCurrent());
        assertEquals(5000L, snapshot.emeraldMax());
        assertEquals(500L, snapshot.aspectCurrent());
        assertEquals(1000L, snapshot.aspectMax());
    }

    @Test
    void onServerScopeChangedResetsStateWhenNotMain() {
        GuildStorageFeature notifier = seededNotifier();
        notifier.onServerScopeChanged(WynncraftServerPolicy.Scope.BETA);
        assertNull(total(notifier));

        notifier = seededNotifier();
        notifier.onServerScopeChanged(WynncraftServerPolicy.Scope.BLOCKED);
        assertNull(total(notifier));

        notifier = seededNotifier();
        notifier.onServerScopeChanged(WynncraftServerPolicy.Scope.MAIN);
        assertEquals(10L, total(notifier).emeraldCurrent());
    }

    @Test
    void parseSnapshotLinesReturnsNullForUnavailableRewards() {
        assertNull(GuildStorageFeature.parseSnapshotLines(
                List.of("Emeralds: 1,000 / 5,000", "Rewards are unavailable for this rank")));
    }

    @Test
    void parseSnapshotLinesReturnsNullForIncompleteData() {
        assertNull(GuildStorageFeature.parseSnapshotLines(List.of("Emeralds: 1,000 / 5,000")));
        assertNull(GuildStorageFeature.parseSnapshotLines(null));
        assertNull(GuildStorageFeature.parseSnapshotLines(List.of()));
    }

    @Test
    void parseSnapshotLinesHandlesMalformedNumbers() {
        assertNull(GuildStorageFeature.parseSnapshotLines(
                List.of("Emeralds: , / ,", "Aspects: 100 / 200")));
    }

    private void withMockedAuth(boolean guildMember, Consumer<AvoAuthService> testBody) {
        try (MockedStatic<AvoAuthService> auth = mockStatic(AvoAuthService.class);
             MockedStatic<AvoWebSocketManager> ws = mockStatic(AvoWebSocketManager.class)) {

            AvoAuthService authService = mock(AvoAuthService.class);
            AvoWebSocketManager manager = mock(AvoWebSocketManager.class);

            auth.when(AvoAuthService::getInstance).thenReturn(authService);
            ws.when(AvoWebSocketManager::getInstance).thenReturn(manager);

            when(authService.isGuildMember()).thenReturn(guildMember);

            testBody.accept(authService);
        }
    }

    @Test
    void onRaidDeltaIncreasesCounts() {
        withMockedAuth(true, authService -> {
            GuildStorageFeature notifier = seededNotifier();
            notifier.onRaidDelta(10, 5);

            assertEquals(20L, total(notifier).emeraldCurrent());
            assertEquals(25L, total(notifier).aspectCurrent());
        });
    }

    @Test
    void onRewardDeltaClampsAtZero() {
        withMockedAuth(true, authService -> {
            GuildStorageFeature notifier = seededNotifier();
            notifier.onRewardDelta(-200, -200);

            assertEquals(0L, total(notifier).emeraldCurrent());
            assertEquals(0L, total(notifier).aspectCurrent());
        });
    }

    @Test
    void crossingAThresholdAlertsWithASound() {
        withMockedAuth(true, authService -> {
            RecordingNotifier notifier = seed(new RecordingNotifier(), new ModConfig());

            notifier.onRaidDelta(85, 0); // emeralds 10% → 95%, past the default 90% threshold

            assertEquals(1, notifier.alerts.size());
            assertTrue(notifier.alerts.getFirst().text().endsWith("Emeralds storage reached 90%"));
            assertTrue(notifier.alerts.getFirst().withSound());
        });
    }

    @Test
    void alertsAreSilentWhenStorageSoundsAreOff() {
        withMockedAuth(true, authService -> {
            ModConfig config = new ModConfig();
            config.guildStorageNotifSoundsEnabled = false;
            RecordingNotifier notifier = seed(new RecordingNotifier(), config);

            notifier.onRaidDelta(85, 0);

            assertEquals(1, notifier.alerts.size());
            assertFalse(notifier.alerts.getFirst().withSound());
        });
    }

    @Test
    void noAlertWhenStorageNotificationsAreOff() {
        withMockedAuth(true, authService -> {
            ModConfig config = new ModConfig();
            config.guildStorageNotifsEnabled = false;
            RecordingNotifier notifier = seed(new RecordingNotifier(), config);

            notifier.onRaidDelta(85, 0);

            assertTrue(notifier.alerts.isEmpty());
        });
    }

    @Test
    void onSystemChatAppliesRaidAndRewardDeltasIndependentlyOfChatBridge() {
        withMockedAuth(true, authService -> {
            ModConfig config = new ModConfig();
            config.chatBridgeEnabled = false;
            GuildStorageFeature notifier = seed(new GuildStorageFeature(), config);

            notifier.onSystemChat(info.avicia.avoutils.testutil.TextFixtures.coloredText(
                    "Steve finished NOL and claimed 5x Emeralds, 3x Aspects and +100000m Guild Experience",
                    0x55FFFF));
            assertEquals(15L, total(notifier).emeraldCurrent());
            assertEquals(23L, total(notifier).aspectCurrent());

            notifier.onSystemChat(info.avicia.avoutils.testutil.TextFixtures.coloredText(
                    "Steve rewarded 4 Emeralds to Alex", 0x55FFFF));
            assertEquals(11L, total(notifier).emeraldCurrent());

            notifier.onSystemChat(info.avicia.avoutils.testutil.TextFixtures.coloredText(
                    "Steve rewarded a Guild Tome to Alex", 0x55FFFF));
            assertEquals(11L, total(notifier).emeraldCurrent());
            assertEquals(23L, total(notifier).aspectCurrent());
        });
    }

    @Test
    void storageThatIsAlreadyFullAlertsOncePerGameSession() {
        withMockedAuth(true, authService -> {
            RecordingNotifier notifier = new RecordingNotifier();
            TestReflection.set(notifier, "config", new ModConfig());
            StorageSnapshot almostFull = new StorageSnapshot(4_990, 5_000, 10, 100);

            notifier.onRemoteSnapshot(almostFull);
            assertEquals(1, notifier.alerts.size());

            notifier.reset(); // logging in again
            notifier.onRemoteSnapshot(almostFull);
            assertEquals(1, notifier.alerts.size());

            notifier.onRewardDelta(-2_000, 0);
            notifier.onRaidDelta(2_000, 0);
            assertEquals(2, notifier.alerts.size());
        });
    }

    @Test
    void sharesItsCountOnceTheSocketIsOpen() {
        withMockedAuth(true, authService -> {
            AvoWebSocketManager socket = AvoWebSocketManager.getInstance();
            GuildStorageFeature notifier = seededNotifier();

            notifier.tick();
            verify(socket, never()).sendEvent(any(), any());

            when(socket.isConnected()).thenReturn(true);
            notifier.tick();
            notifier.tick();

            ArgumentCaptor<JsonObject> sent = ArgumentCaptor.forClass(JsonObject.class);
            verify(socket).sendEvent(eq("guild_storage_snapshot"), sent.capture());
            assertEquals(JsonParser.parseString(
                    "{\"emerald_current\":10,\"emerald_max\":100,\"aspect_current\":20,\"aspect_max\":100}"),
                    sent.getValue());
        });
    }

    @Test
    void aMenuIsOnlyReadWhenTheServerSendsItsItems() {
        withMockedAuth(true, authService -> {
            GuildStorageFeature notifier = new GuildStorageFeature();
            TestReflection.set(notifier, "config", new ModConfig());
            SimpleContainer items = new SimpleContainer(1);
            Slot slot = spy(ItemFixtures.slots(items).getFirst());

            items.setItem(0, ItemFixtures.itemWithLore(List.of("Emeralds: 1,000 / 5,000", "Aspects: 10 / 100")));
            for (int frame = 0; frame < 100; frame++) {
                notifier.scanMenu(List.of(slot), Component.literal("Avicia: Members"));
            }
            assertEquals(new StorageSnapshot(1_000, 5_000, 10, 100), total(notifier));
            verify(slot, times(1)).hasItem();

            items.setItem(0, ItemFixtures.itemWithLore(List.of("Emeralds: 2,000 / 5,000", "Aspects: 10 / 100")));
            notifier.scanMenu(List.of(slot), Component.literal("Avicia: Members"));
            verify(slot, times(2)).hasItem();
        });
    }

    @Test
    void onlyTheGuildsOwnMenusAreRead() {
        assertTrue(GuildStorageFeature.isGuildMenu(Component.literal("Avicia: Members")));
        assertTrue(GuildStorageFeature.isGuildMenu(Component.literal("§8avicia: Manage")));
        assertFalse(GuildStorageFeature.isGuildMenu(Component.literal("Bank (1/21)")));
        assertFalse(GuildStorageFeature.isGuildMenu(Component.literal("Other Guild: Members")));
        assertFalse(GuildStorageFeature.isGuildMenu(null));
    }

    private static GuildStorageFeature seededNotifier() {
        return seed(new GuildStorageFeature(), new ModConfig());
    }

    private static <T extends GuildStorageFeature> T seed(T notifier, ModConfig config) {
        TestReflection.set(notifier, "config", config);
        TestReflection.<StorageCount>get(notifier, "count").readFromMenu(new StorageSnapshot(10, 100, 20, 100), 0);
        return notifier;
    }

    private static StorageSnapshot total(GuildStorageFeature notifier) {
        return TestReflection.<StorageCount>get(notifier, "count").total();
    }

    private record Alert(String text, boolean withSound) {
    }

    /** Records alerts instead of showing them, since tests have no game client. */
    private static final class RecordingNotifier extends GuildStorageFeature {
        final List<Alert> alerts = new ArrayList<>();

        @Override
        void showAlert(Component message, boolean withSound) {
            alerts.add(new Alert(message.getString(), withSound));
        }
    }
}

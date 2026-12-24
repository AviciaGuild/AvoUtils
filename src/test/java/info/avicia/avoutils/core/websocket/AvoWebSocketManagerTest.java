package info.avicia.avoutils.core.websocket;

import com.google.gson.JsonObject;
import info.avicia.avoutils.core.config.ModConfig;
import info.avicia.avoutils.core.util.WynncraftServerPolicy;
import info.avicia.avoutils.core.util.WynncraftServerPolicy.Scope;
import info.avicia.avoutils.testutil.TestReflection;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Constructor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AvoWebSocketManagerTest {

    private static final int NEVER_CONNECTED = -1;
    private static final int CONNECTION_LOST = 1006;

    @Test
    void initializeThenDisconnectedByDefault() {
        AvoWebSocketManager.initialize(new ModConfig());
        AvoWebSocketManager manager = AvoWebSocketManager.getInstance();

        assertFalse(manager.isConnected());
        // No client attached: sending must not throw.
        manager.sendEvent("test", new JsonObject());
    }

    @Test
    void registerAndUnregisterConnectionDemand() {
        AvoWebSocketManager.initialize(new ModConfig());
        AvoWebSocketManager manager = AvoWebSocketManager.getInstance();

        manager.registerConnectionDemand("feature", () -> true);
        manager.unregisterConnectionDemand("feature");
    }

    @AfterEach
    void tearDown() {
        WynncraftServerPolicy.setScopeOverride(null);
    }

    @Test
    void sendEventForwardsToOpenClientWhenAllowed() {
        WynncraftServerPolicy.setScopeOverride(() -> Scope.MAIN);
        AvoWebSocketManager.initialize(new ModConfig());
        AvoWebSocketManager manager = AvoWebSocketManager.getInstance();

        AvoWebSocketClient client = mock(AvoWebSocketClient.class);
        when(client.isOpen()).thenReturn(true);
        TestReflection.set(manager, "client", client);

        JsonObject payload = new JsonObject();
        manager.sendEvent("guild_chat", payload);

        verify(client).sendEvent("guild_chat", payload);
    }

    @Test
    void sendEventBlockedWhenNetworkingNotAllowed() {
        WynncraftServerPolicy.setScopeOverride(() -> Scope.BLOCKED);
        AvoWebSocketManager.initialize(new ModConfig());
        AvoWebSocketManager manager = AvoWebSocketManager.getInstance();

        AvoWebSocketClient client = mock(AvoWebSocketClient.class);
        when(client.isOpen()).thenReturn(true);
        TestReflection.set(manager, "client", client);

        JsonObject payload = new JsonObject();
        manager.sendEvent("guild_chat", payload);

        verifyNoInteractions(client);
    }

    @Test
    void handleIncomingEventDispatchesToListeners() {
        try (MockedStatic<Minecraft> mc = mockStatic(Minecraft.class)) {
            Minecraft client = mock(Minecraft.class);
            mc.when(Minecraft::getInstance).thenReturn(client);
            doAnswer(inv -> {
                ((Runnable) inv.getArgument(0)).run();
                return null;
            }).when(client).execute(any(Runnable.class));

            AvoWebSocketManager.initialize(new ModConfig());
            AvoWebSocketManager manager = AvoWebSocketManager.getInstance();

            AtomicReference<JsonObject> captured = new AtomicReference<>();
            Consumer<JsonObject> listener = captured::set;
            manager.registerListener("guild_chat", listener);

            invokeHandleIncomingEvent(manager, "guild_chat", new JsonObject());

            assertNotNull(captured.get());
            manager.unregisterListener("guild_chat", listener);
        }
    }

    @Test
    void wsUriForConvertsHttpsToWss() throws Exception {
        assertEquals("wss://auth.avicia.info:8443/ws",
                AvoWebSocketManager.wsUriFor("https://auth.avicia.info:8443").toString());
    }

    @Test
    void wsUriForConvertsHttpToWsWithoutPort() throws Exception {
        assertEquals("ws://localhost/ws",
                AvoWebSocketManager.wsUriFor("http://localhost").toString());
    }

    @Test
    void baseBackoffDoublesAndCaps() {
        assertEquals(5_000L, AvoWebSocketManager.baseBackoffForFailures(0));
        assertEquals(10_000L, AvoWebSocketManager.baseBackoffForFailures(1));
        assertEquals(80_000L, AvoWebSocketManager.baseBackoffForFailures(4));
        assertEquals(120_000L, AvoWebSocketManager.baseBackoffForFailures(5));
        assertEquals(120_000L, AvoWebSocketManager.baseBackoffForFailures(100));
    }

    @Test
    void waitsLongerAfterEveryFailedAttempt() throws Exception {
        AvoWebSocketManager manager = newManager();

        for (int failures = 1; failures <= 3; failures++) {
            manager.onClosed(0, NEVER_CONNECTED, false);
            assertEquals(failures, failuresOf(manager));
        }
    }

    @Test
    void onlyAConnectionThatLastedStartsTheWaitOver() throws Exception {
        AvoWebSocketManager manager = newManager();
        manager.onClosed(0, NEVER_CONNECTED, false);

        manager.onOpened(0);
        manager.onClosed(0, CONNECTION_LOST, false);
        assertEquals(2, failuresOf(manager));

        manager.onOpened(0);
        TestReflection.set(manager, "openedAt", System.currentTimeMillis() - 60_000);
        manager.onClosed(0, CONNECTION_LOST, false);
        assertEquals(1, failuresOf(manager));
    }

    @Test
    void aRefusedSessionLogsInAgainSoonButOnlyOnce() throws Exception {
        AvoWebSocketManager manager = newManager();
        manager.onClosed(0, NEVER_CONNECTED, false);

        manager.onClosed(0, 1002, true);
        assertEquals(0, failuresOf(manager));

        manager.onClosed(0, 1002, true);
        manager.onClosed(0, 1002, true);
        assertEquals(2, failuresOf(manager));
    }

    @Test
    void aClientThatWasGivenUpDoesntAffectTheNextAttempt() throws Exception {
        AvoWebSocketManager manager = newManager();
        manager.disconnect();
        AtomicBoolean isConnecting = TestReflection.get(manager, "isConnecting");
        isConnecting.set(true);

        manager.onOpened(0);
        manager.onClosed(0, NEVER_CONNECTED, false);

        assertTrue(isConnecting.get());
        assertEquals(0, failuresOf(manager));
    }

    private static AvoWebSocketManager newManager() throws ReflectiveOperationException {
        Constructor<AvoWebSocketManager> constructor = AvoWebSocketManager.class.getDeclaredConstructor(ModConfig.class);
        constructor.setAccessible(true);
        return constructor.newInstance(new ModConfig());
    }

    private static int failuresOf(AvoWebSocketManager manager) {
        return TestReflection.<Integer>get(manager, "consecutiveFailures");
    }

    @Test
    void versionUnsupportedSuppressesTickConnection() {
        AvoWebSocketManager.initialize(new ModConfig());
        AvoWebSocketManager manager = AvoWebSocketManager.getInstance();

        assertFalse(manager.isVersionUnsupported());
        manager.setVersionUnsupported(true);
        assertTrue(manager.isVersionUnsupported());

        TestReflection.invoke(manager, "tickConnection", new Class[]{});

        assertFalse(manager.isConnected());
        manager.setVersionUnsupported(false);
    }

    private static void invokeHandleIncomingEvent(AvoWebSocketManager manager, String type, JsonObject json) {
        TestReflection.invoke(manager, "handleIncomingEvent", new Class[]{String.class, JsonObject.class}, type, json);
    }
}

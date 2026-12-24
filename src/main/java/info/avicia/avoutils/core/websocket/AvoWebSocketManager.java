package info.avicia.avoutils.core.websocket;

import com.google.gson.JsonObject;
import info.avicia.avoutils.AvoUtilsMod;
import info.avicia.avoutils.core.config.ModConfig;
import info.avicia.avoutils.core.auth.AvoAuthService;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import info.avicia.avoutils.core.util.ClientVersion;
import info.avicia.avoutils.core.util.WynnPillUtil;
import info.avicia.avoutils.core.util.WynncraftServerPolicy;
import org.java_websocket.framing.CloseFrame;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Shared manager that coordinates the mod gateway WebSocket connection and
 * multiplexes events to subscribing features
 */
public class AvoWebSocketManager {
    private static AvoWebSocketManager instance;

    private final ModConfig config;
    private final Map<String, List<Consumer<JsonObject>>> listeners = new ConcurrentHashMap<>();
    private final Map<String, BooleanSupplier> connectionDemands = new ConcurrentHashMap<>();

    private volatile AvoWebSocketClient client;
    private final AtomicBoolean isConnecting = new AtomicBoolean(false);
    private volatile boolean versionUnsupported = false;
    private volatile long lastConnectAttempt = 0;
    private int tickCounter = 0;
    private volatile int consecutiveFailures = 0;
    /** Changes with every attempt and disconnect, so a client that was given up can't affect the next one. */
    private final AtomicInteger currentAttempt = new AtomicInteger();
    private volatile long openedAt = 0;
    private volatile boolean loggedInAgain = false;
    private static final int TICK_INTERVAL = 20;
    private static final long BASE_RETRY_MS = 5_000;
    private static final long MAX_RETRY_MS = 120_000;
    /** A connection that lasted this long worked, so the next failure is the first again. */
    private static final long STABLE_CONNECTION_MS = 60_000;

    private AvoWebSocketManager(ModConfig config) {
        this.config = config;
    }

    public static synchronized void initialize(ModConfig config) {
        if (instance == null) {
            instance = new AvoWebSocketManager(config);
            instance.setupLifecycle();
        }
    }

    public static synchronized AvoWebSocketManager getInstance() {
        if (instance == null) {
            throw new IllegalStateException("AvoWebSocketManager not initialized.");
        }
        return instance;
    }

    private void setupLifecycle() {
        // Tick connection check when player is in-game
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++tickCounter >= TICK_INTERVAL) {
                tickCounter = 0;
                if (Minecraft.getInstance().player != null) {
                    tickConnection();
                }
            }
        });

        // Close socket resources on client exit or server disconnect
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            disconnect();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            disconnect();
        });
    }

    public void registerConnectionDemand(String featureKey, BooleanSupplier demandCheck) {
        connectionDemands.put(featureKey, demandCheck);
    }

    public void unregisterConnectionDemand(String featureKey) {
        connectionDemands.remove(featureKey);
    }

    public void registerListener(String eventType, Consumer<JsonObject> listener) {
        listeners.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>()).add(listener);
    }

    public void unregisterListener(String eventType, Consumer<JsonObject> listener) {
        List<Consumer<JsonObject>> list = listeners.get(eventType);
        if (list != null) {
            list.remove(listener);
        }
    }

    public void sendEvent(String eventType, JsonObject payload) {
        if (!WynncraftServerPolicy.isNetworkingAllowed()) {
            return;
        }
        AvoWebSocketClient activeClient = client;
        if (activeClient != null && activeClient.isOpen()) {
            activeClient.sendEvent(eventType, payload);
        } else {
            AvoUtilsMod.LOGGER.warn("[AvoUtils] [WebSocket] Cannot send event. Socket not open: {}", eventType);
        }
    }

    public boolean isConnected() {
        AvoWebSocketClient activeClient = client;
        return activeClient != null && activeClient.isOpen();
    }

    private void tickConnection() {
        if (versionUnsupported) {
            return;
        }

        if (!WynncraftServerPolicy.isNetworkingAllowed()) {
            if (client != null) {
                disconnect();
            }
            return;
        }

        // Connect if any registered feature demands a connection
        if (connectionDemands.values().stream().noneMatch(BooleanSupplier::getAsBoolean)) {
            disconnect();
            return;
        }

        AvoWebSocketClient activeClient = client;
        if (activeClient != null && activeClient.isOpen()) {
            return;
        }
        if (isConnecting.get()) {
            return;
        }
        long now = System.currentTimeMillis();
        long baseBackoff = baseBackoffForFailures(consecutiveFailures);
        long jitter = (long)(ThreadLocalRandom.current().nextDouble() * baseBackoff * 0.3);
        long backoff = baseBackoff + jitter;
        if (now - lastConnectAttempt < backoff) {
            return;
        }

        triggerConnect();
    }

    private void triggerConnect() {
        if (!isConnecting.compareAndSet(false, true)) {
            return;
        }
        lastConnectAttempt = System.currentTimeMillis();
        int attempt = currentAttempt.incrementAndGet();

        AvoUtilsMod.LOGGER.info("[AvoUtils] [WebSocket] Requesting authentication token...");
        AvoAuthService.getInstance().getSessionToken().whenComplete((token, throwable) -> {
            if (throwable != null) {
                String msg = throwable.getCause() != null ? throwable.getCause().getMessage() : throwable.getMessage();
                AvoUtilsMod.LOGGER.error("[AvoUtils] [WebSocket] Failed to retrieve session token: {}", msg);
                onClosed(attempt, CloseFrame.NEVER_CONNECTED, false);
                return;
            }

            Minecraft.getInstance().execute(() -> {
                if (attempt == currentAttempt.get()) {
                    connectWithToken(token, attempt);
                }
            });
        });
    }

    private void connectWithToken(String token, int attempt) {
        try {
            if (client != null) {
                try {
                    client.close();
                } catch (Exception e) {
                    AvoUtilsMod.LOGGER.warn("[AvoUtils] [WebSocket] Error closing previous client", e);
                }
            }

            URI wsUri = wsUriFor(config.getApiBaseUrl());

            AvoUtilsMod.LOGGER.info("[AvoUtils] [WebSocket] Connecting to: {}", wsUri);

            Map<String, String> headers = new HashMap<>();
            headers.put("Authorization", "Bearer " + token);
            headers.put(ClientVersion.MOD_VERSION_HEADER, ClientVersion.resolveInstalledVersion());

            client = new AvoWebSocketClient(wsUri, headers,
                    this::handleIncomingEvent,
                    () -> onOpened(attempt),
                    (code, sessionRefused) -> onClosed(attempt, code, sessionRefused)
            );
            client.connect();
        } catch (Exception e) {
            AvoUtilsMod.LOGGER.error("[AvoUtils] [WebSocket] Error connecting", e);
            onClosed(attempt, CloseFrame.NEVER_CONNECTED, false);
        }
    }

    void onOpened(int attempt) {
        if (attempt != currentAttempt.get()) {
            return;
        }
        openedAt = System.currentTimeMillis();
        isConnecting.set(false);
        AvoUtilsMod.LOGGER.info("[AvoUtils] [WebSocket] Connected successfully.");
    }

    /** The connection ended, or couldn't be made: decides how long to wait before the next attempt. */
    void onClosed(int attempt, int code, boolean sessionRefused) {
        if (attempt != currentAttempt.get()) {
            return;
        }
        if (openedAt != 0 && System.currentTimeMillis() - openedAt >= STABLE_CONNECTION_MS) {
            consecutiveFailures = 0;
            loggedInAgain = false;
        }
        openedAt = 0;

        if (code == AvoWebSocketClient.UNSUPPORTED_VERSION_CLOSE_CODE) {
            versionUnsupported = true;
            notifyVersionUnsupported();
        } else if (code == 1000 || code == 1001) {
            consecutiveFailures = 0;
        } else if (sessionRefused && !loggedInAgain) {
            // Most likely the bot restarted, which ends all sessions: a new login fixes that
            loggedInAgain = true;
            consecutiveFailures = 0;
        } else {
            consecutiveFailures++;
        }
        AvoUtilsMod.LOGGER.info("[AvoUtils] [WebSocket] No connection (code={}). {}", code, versionUnsupported
                ? "Not trying again with this version."
                : "Trying again in about " + secondsToNextAttempt() + " s.");
        isConnecting.set(false);
    }

    private long secondsToNextAttempt() {
        long nextAttempt = lastConnectAttempt + baseBackoffForFailures(consecutiveFailures);
        return Math.max(1, Math.ceilDiv(nextAttempt - System.currentTimeMillis(), 1_000));
    }

    private void handleIncomingEvent(String type, JsonObject json) {
        Minecraft.getInstance().execute(() -> {
            List<Consumer<JsonObject>> list = listeners.get(type);
            if (list != null) {
                for (Consumer<JsonObject> listener : list) {
                    try {
                        listener.accept(json);
                    } catch (Exception e) {
                        AvoUtilsMod.LOGGER.error("[AvoUtils] [WebSocket] Error invoking listener for event: {}", type, e);
                    }
                }
            }
        });
    }

    private void notifyVersionUnsupported() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.execute(() -> {
                    try {
                        if (mc.player != null) {
                            MutableComponent warning = WynnPillUtil.createPrefixedPill("AvoUtils", true)
                                    .append(Component.literal("WARNING: ").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD))
                                    .append(Component.literal("Your AvoUtils mod is outdated! Please update to use online features.")
                                            .withStyle(ChatFormatting.RED));
                            mc.player.sendSystemMessage(warning);
                        }
                    } catch (Throwable ignored) {
                    }
                });
            }
        } catch (Throwable ignored) {
        }
    }

    public boolean isVersionUnsupported() {
        return versionUnsupported;
    }

    public void setVersionUnsupported(boolean unsupported) {
        this.versionUnsupported = unsupported;
    }

    public void disconnect() {
        currentAttempt.incrementAndGet();
        if (client != null) {
            try {
                client.close();
            } catch (Exception e) {
                AvoUtilsMod.LOGGER.error("[AvoUtils] [WebSocket] Error during disconnect", e);
            }
            client = null;
        }
        openedAt = 0;
        loggedInAgain = false;
        consecutiveFailures = 0;
        isConnecting.set(false);
    }

    // Builds the gateway WebSocket URI from the HTTP API base URL
    static URI wsUriFor(String apiBaseUrl) throws Exception {
        URI base = new URI(apiBaseUrl);
        String wsScheme = "https".equalsIgnoreCase(base.getScheme()) ? "wss" : "ws";
        return new URI(wsScheme, null, base.getHost(), base.getPort(), "/ws", null, null);
    }

    // Exponential backoff base (before jitter) for the given consecutive failure count
    static long baseBackoffForFailures(int failures) {
        return Math.min(BASE_RETRY_MS * (1L << Math.min(failures, 5)), MAX_RETRY_MS);
    }
}

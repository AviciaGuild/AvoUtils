package info.avicia.avoutils.core.websocket;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import info.avicia.avoutils.AvoUtilsMod;
import info.avicia.avoutils.core.auth.AvoAuthService;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * WebSocket client connecting to the AvoUtils API gateway
 */
public class AvoWebSocketClient extends WebSocketClient {
    private static final Gson GSON = new Gson();
    private static final int MAX_MESSAGE_SIZE = 256 * 1024; // 256 KB
    private static final int PROTOCOL_ERROR_CLOSE_CODE = 1002;
    public static final int AUTH_FAILURE_CLOSE_CODE = 4001;
    public static final int UNSUPPORTED_VERSION_CLOSE_CODE = 4026;
    /** The close reason when the server answers the handshake with another HTTP status than 101. */
    private static final Pattern REFUSED_HANDSHAKE = Pattern.compile("Invalid status code received: (\\d{3})");

    public interface CloseListener {
        /** {@code sessionRefused}: the backend didn't accept the session token, so it takes a new login. */
        void onClose(int code, boolean sessionRefused);
    }

    private final BiConsumer<String, JsonObject> eventHandler;
    private final Runnable onOpenCallback;
    private final CloseListener onCloseCallback;

    public AvoWebSocketClient(URI serverUri, Map<String, String> httpHeaders,
                              BiConsumer<String, JsonObject> eventHandler,
                              Runnable onOpenCallback, CloseListener onCloseCallback) {
        super(serverUri, httpHeaders);
        setDaemon(true);
        setConnectionLostTimeout(30);
        this.eventHandler = eventHandler;
        this.onOpenCallback = onOpenCallback;
        this.onCloseCallback = onCloseCallback;
    }

    @Override
    public void onOpen(ServerHandshake handshakedata) {
        AvoUtilsMod.LOGGER.info("[AvoUtils] [WebSocket] Connection opened. Status: {}", handshakedata.getHttpStatus());
        if (onOpenCallback != null) {
            onOpenCallback.run();
        }
    }

    @Override
    public void onMessage(String message) {
        if (message.length() > MAX_MESSAGE_SIZE) {
            AvoUtilsMod.LOGGER.warn("[AvoUtils] [WebSocket] Dropping oversized message: {} bytes", message.length());
            return;
        }
        try {
            JsonObject json = GSON.fromJson(message, JsonObject.class);
            if (json != null && json.has("type")) {
                String type = json.get("type").getAsString();
                eventHandler.accept(type, json);
            }
        } catch (Exception e) {
            AvoUtilsMod.LOGGER.error("[AvoUtils] [WebSocket] Error processing incoming message", e);
        }
    }

    @Override
    public void onClose(int code, String reason, boolean remote) {
        AvoUtilsMod.LOGGER.info("[AvoUtils] [WebSocket] Connection closed. Code: {}, Reason: {}, Remote: {}", code, reason, remote);
        boolean sessionRefused = isSessionRefused(code, reason);
        if (sessionRefused) {
            AvoUtilsMod.LOGGER.warn("[AvoUtils] [WebSocket] Auth failure or protocol error (code={}). Invalidating session token.", code);
            AvoAuthService.getInstance().invalidateToken();
        }
        if (onCloseCallback != null) {
            onCloseCallback.onClose(code, sessionRefused);
        }
    }

    /** A refused handshake is only about the session if its status is 401: the backend can also be starting or busy. */
    private static boolean isSessionRefused(int code, String reason) {
        if (code != PROTOCOL_ERROR_CLOSE_CODE) {
            return code == AUTH_FAILURE_CLOSE_CODE;
        }
        Matcher status = REFUSED_HANDSHAKE.matcher(reason != null ? reason : "");
        return !status.find() || status.group(1).equals("401");
    }

    @Override
    public void onError(Exception ex) {
        AvoUtilsMod.LOGGER.error("[AvoUtils] [WebSocket] Socket error occurred", ex);
    }

    public void sendEvent(String type, JsonObject payload) {
        if (isOpen()) {
            JsonObject envelope = payload != null ? payload.deepCopy() : new JsonObject();
            envelope.addProperty("type", type);
            send(GSON.toJson(envelope));
        } else {
            AvoUtilsMod.LOGGER.warn("[AvoUtils] [WebSocket] Cannot send event. Connection not open: {}", type);
        }
    }
}

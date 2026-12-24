package info.avicia.avoutils.core.websocket;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import info.avicia.avoutils.core.auth.AvoAuthService;
import info.avicia.avoutils.core.config.ModConfig;
import info.avicia.avoutils.core.websocket.AvoWebSocketClient.CloseListener;
import org.java_websocket.handshake.ServerHandshake;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AvoWebSocketClientTest {

    @Test
    void onMessageDispatchesTypedEnvelope() {
        @SuppressWarnings("unchecked")
        BiConsumer<String, JsonObject> handler = mock(BiConsumer.class);
        AvoWebSocketClient client = client(handler, () -> { }, (code, sessionRefused) -> { });

        client.onMessage("{\"type\":\"guild_chat\",\"message\":\"hi\"}");

        verify(handler).accept(eq("guild_chat"), any(JsonObject.class));
    }

    @Test
    void onMessageIgnoresMalformedJson() {
        @SuppressWarnings("unchecked")
        BiConsumer<String, JsonObject> handler = mock(BiConsumer.class);
        AvoWebSocketClient client = client(handler, () -> { }, (code, sessionRefused) -> { });

        client.onMessage("not json {");

        verify(handler, never()).accept(anyString(), any(JsonObject.class));
    }

    @Test
    void onMessageIgnoresEnvelopeWithoutType() {
        @SuppressWarnings("unchecked")
        BiConsumer<String, JsonObject> handler = mock(BiConsumer.class);
        AvoWebSocketClient client = client(handler, () -> { }, (code, sessionRefused) -> { });

        client.onMessage("{\"message\":\"hi\"}");

        verify(handler, never()).accept(anyString(), any(JsonObject.class));
    }

    @Test
    void onCloseInvalidatesTokenOnAuthFailure() {
        try (MockedStatic<AvoAuthService> auth = mockStatic(AvoAuthService.class)) {
            AvoAuthService authService = mock(AvoAuthService.class);
            auth.when(AvoAuthService::getInstance).thenReturn(authService);

            CloseListener onClose = mock(CloseListener.class);
            AvoWebSocketClient client = client((t, j) -> { }, () -> { }, onClose);

            client.onClose(AvoWebSocketClient.AUTH_FAILURE_CLOSE_CODE, "unauthorized", true);

            verify(authService).invalidateToken();
            verify(onClose).onClose(AvoWebSocketClient.AUTH_FAILURE_CLOSE_CODE, true);
        }
    }

    @Test
    void onOpenRunsCallback() {
        Runnable onOpen = mock(Runnable.class);
        AvoWebSocketClient client = client((t, j) -> { }, onOpen, (code, sessionRefused) -> { });

        ServerHandshake handshake = mock(ServerHandshake.class);
        when(handshake.getHttpStatus()).thenReturn((short) 101);

        client.onOpen(handshake);

        verify(onOpen).run();
    }

    @Test
    void onMessageDropsOversizedMessages() {
        @SuppressWarnings("unchecked")
        BiConsumer<String, JsonObject> handler = mock(BiConsumer.class);
        AvoWebSocketClient client = client(handler, () -> { }, (code, sessionRefused) -> { });

        client.onMessage("x".repeat(300_000));

        verify(handler, never()).accept(anyString(), any(JsonObject.class));
    }

    @Test
    void onCloseInvalidatesTokenOnProtocolError() {
        try (MockedStatic<AvoAuthService> auth = mockStatic(AvoAuthService.class)) {
            AvoAuthService authService = mock(AvoAuthService.class);
            auth.when(AvoAuthService::getInstance).thenReturn(authService);

            CloseListener onClose = mock(CloseListener.class);
            AvoWebSocketClient client = client((t, j) -> { }, () -> { }, onClose);

            client.onClose(1002, "protocol error", true);

            verify(authService).invalidateToken();
        }
    }

    @Test
    void onCloseDoesNotInvalidateTokenOnUnsupportedVersion() {
        try (MockedStatic<AvoAuthService> auth = mockStatic(AvoAuthService.class)) {
            AvoAuthService authService = mock(AvoAuthService.class);
            auth.when(AvoAuthService::getInstance).thenReturn(authService);

            CloseListener onClose = mock(CloseListener.class);
            AvoWebSocketClient client = client((t, j) -> { }, () -> { }, onClose);

            client.onClose(AvoWebSocketClient.UNSUPPORTED_VERSION_CLOSE_CODE, "Upgrade Required", true);

            verify(authService, never()).invalidateToken();
            verify(onClose).onClose(AvoWebSocketClient.UNSUPPORTED_VERSION_CLOSE_CODE, false);
        }
    }

    /** With a real server, because the status only reaches us in the WebSocket library's close reason. */
    @ParameterizedTest
    @CsvSource({"401, true", "429, false", "503, false"})
    void onlyAnUnauthorizedHandshakeRefusesTheSession(int status, boolean refused) throws Exception {
        AvoAuthService.initialize(new ModConfig());
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/ws", exchange -> {
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
        try {
            assertEquals(new Closed(1002, refused), connectTo(server.getAddress().getPort()));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void anUnreachableServerDoesntRefuseTheSession() throws Exception {
        int unusedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            unusedPort = socket.getLocalPort();
        }

        assertEquals(new Closed(-1, false), connectTo(unusedPort));
    }

    private record Closed(int code, boolean sessionRefused) {
    }

    private static Closed connectTo(int port) throws Exception {
        CompletableFuture<Closed> closed = new CompletableFuture<>();
        AvoWebSocketClient client = new AvoWebSocketClient(URI.create("ws://127.0.0.1:" + port + "/ws"), Map.of(),
                (t, j) -> { }, () -> { }, (code, sessionRefused) -> closed.complete(new Closed(code, sessionRefused)));
        client.connect();
        return closed.get(10, TimeUnit.SECONDS);
    }

    @Test
    void onErrorLogsWithoutThrowing() {
        AvoWebSocketClient client = client((t, j) -> { }, () -> { }, (code, sessionRefused) -> { });

        client.onError(new RuntimeException("boom"));
    }

    private static AvoWebSocketClient client(BiConsumer<String, JsonObject> handler,
                                             Runnable onOpen,
                                             CloseListener onClose) {
        return new AvoWebSocketClient(URI.create("ws://localhost/ws"), Map.of(), handler, onOpen, onClose);
    }
}

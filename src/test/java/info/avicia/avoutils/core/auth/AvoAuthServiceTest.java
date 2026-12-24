package info.avicia.avoutils.core.auth;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.minecraft.SessionService;
import info.avicia.avoutils.core.config.ModConfig;
import info.avicia.avoutils.testutil.TestReflection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.server.Services;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Constructor;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class AvoAuthServiceTest {

    private AvoAuthService service;

    @BeforeEach
    void setUp() {
        AvoAuthService.initialize(new ModConfig());
        this.service = AvoAuthService.getInstance();
    }

    @Test
    void cachedGuildMemberTracksMembership() {
        assertFalse(service.isGuildMember());
        service.setCachedGuildMember(true);

        assertTrue(service.isGuildMember());
        assertTrue(service.getCachedGuildMember());
    }

    @Test
    void invalidateTokenClearsCachedMembership() {
        service.setCachedGuildMember(true);
        service.invalidateToken();

        assertNull(service.getCachedGuildMember());
        assertFalse(service.isGuildMember());
    }

    @Test
    void getSessionTokenReturnsCachedTokenWithoutNetwork() {
        TestReflection.set(service, "sessionToken", "test-token");
        TestReflection.set(service, "sessionTokenExpiry", System.currentTimeMillis() + 60_000L);

        CompletableFuture<String> future = service.getSessionToken();

        assertEquals("test-token", future.join());
    }

    @Test
    void resolveGuildMembershipReturnsCachedValueImmediately() {
        service.setCachedGuildMember(true);
        assertTrue(service.resolveGuildMembership().join());

        service.setCachedGuildMember(false);
        assertFalse(service.resolveGuildMembership().join());
    }

    @Test
    void resolveGuildMembershipFailsWhenTheLoginDoes() {
        service.invalidateToken();
        // mc session is null in tests, so fetchSessionTokenAsync fails
        assertThrows(CompletionException.class, () -> service.resolveGuildMembership().join());
    }

    @Test
    void runIfGuildMemberRunsAuthorizedImmediatelyWhenCachedTrue() {
        service.setCachedGuildMember(true);

        boolean[] flags = new boolean[2];
        service.runIfGuildMember(() -> flags[0] = true, () -> flags[1] = true, Assertions::fail);

        assertTrue(flags[0]);
        assertFalse(flags[1]);
    }

    @Test
    void runIfGuildMemberRunsDeniedImmediatelyWhenCachedFalse() {
        service.setCachedGuildMember(false);

        boolean[] flags = new boolean[2];
        service.runIfGuildMember(() -> flags[0] = true, () -> flags[1] = true, Assertions::fail);

        assertFalse(flags[0]);
        assertTrue(flags[1]);
    }

    @Test
    void runIfGuildMemberSaysWhyWhenTheLoginFails() throws Exception {
        service.invalidateToken();
        CompletableFuture<String> reason = new CompletableFuture<>();

        service.runIfGuildMember(Assertions::fail, Assertions::fail, reason::complete);

        assertEquals("Not logged into Minecraft.", reason.get(5, TimeUnit.SECONDS));
    }

    @Test
    void initializeIsIdempotent() {
        AvoAuthService.initialize(new ModConfig());
        AvoAuthService.initialize(new ModConfig());

        assertNotNull(AvoAuthService.getInstance());
    }

    @Test
    void deriveServerIdMatchesTheBackend() {
        // auth_api_test.py in AvoBot has the same values: both sides must derive the same ID
        assertEquals("ef2dbf1226bf8acb17422ec6b8169b96058a1337",
                AvoAuthService.deriveServerId("0123456789abcdef0123456789abcdef", "fedcba9876543210fedcba9876543210"));
    }

    @Test
    void deriveServerIdDependsOnChallengeAndNonce() {
        String serverId = AvoAuthService.deriveServerId("challenge", "nonce");

        assertTrue(serverId.matches("[0-9a-f]{40}"));
        assertNotEquals(serverId, AvoAuthService.deriveServerId("other-challenge", "nonce"));
        assertNotEquals(serverId, AvoAuthService.deriveServerId("challenge", "other-nonce"));
    }

    @Test
    void newClientNonceIsRandomHex() {
        String nonce = AvoAuthService.newClientNonce();

        assertTrue(nonce.matches("[0-9a-f]{32}"));
        assertNotEquals(nonce, AvoAuthService.newClientNonce());
    }

    @Test
    void loginJoinsMojangWithDerivedServerId() throws Exception {
        String challenge = "0123456789abcdef0123456789abcdef";
        UUID profileId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        // Not the shared instance, which would keep this login
        AvoAuthService fresh = newService();
        String challengeReply = "{\"ok\":true,\"challenge\":\"" + challenge + "\"}";
        String loginReply = "{\"ok\":true,\"token\":\"session-token\",\"guild_member\":true}";
        HttpClient httpClient = mock(HttpClient.class);
        doReturn(CompletableFuture.completedFuture(response(challengeReply)),
                CompletableFuture.completedFuture(response(loginReply)))
                .when(httpClient).sendAsync(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        TestReflection.set(fresh, "httpClient", httpClient);
        // Join on this thread: the Minecraft mock below only exists here
        ExecutorService sameThread = mock(ExecutorService.class);
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(sameThread).execute(any(Runnable.class));
        TestReflection.set(fresh, "authExecutor", sameThread);
        SessionService sessionService = mock(SessionService.class);

        try (MockedStatic<Minecraft> mc = mockStatic(Minecraft.class)) {
            Minecraft client = mock(Minecraft.class);
            mc.when(Minecraft::getInstance).thenReturn(client);
            User session = mock(User.class);
            when(client.getUser()).thenReturn(session);
            when(session.getProfileId()).thenReturn(profileId);
            when(session.getAccessToken()).thenReturn("access-token");
            when(session.getName()).thenReturn("Steve");
            Services services = mock(Services.class);
            when(client.services()).thenReturn(services);
            when(services.sessionService()).thenReturn(sessionService);

            assertEquals("session-token", fresh.getSessionToken().join());
        }

        // Challenge, then the join, then the login
        ArgumentCaptor<HttpRequest> requests = ArgumentCaptor.forClass(HttpRequest.class);
        ArgumentCaptor<String> serverId = ArgumentCaptor.forClass(String.class);
        InOrder order = inOrder(httpClient, sessionService);
        order.verify(httpClient).sendAsync(requests.capture(), any(HttpResponse.BodyHandler.class));
        order.verify(sessionService).joinServer(eq(profileId), eq("access-token"), serverId.capture());
        order.verify(httpClient).sendAsync(requests.capture(), any(HttpResponse.BodyHandler.class));
        HttpRequest challengeRequest = requests.getAllValues().get(0);
        JsonObject loginBody = JsonParser.parseString(bodyOf(requests.getAllValues().get(1))).getAsJsonObject();
        String clientNonce = loginBody.get("client_nonce").getAsString();

        assertEquals(challenge, loginBody.get("challenge").getAsString());
        assertTrue(clientNonce.matches("[0-9a-f]{32}"));
        // The backend only learns the nonce after the join
        assertFalse(challengeRequest.uri().toString().contains(clientNonce));
        // Mojang is told the derived ID, never the challenge itself
        assertEquals(AvoAuthService.deriveServerId(challenge, clientNonce), serverId.getValue());
        assertNotEquals(challenge, serverId.getValue());
    }

    private static AvoAuthService newService() throws ReflectiveOperationException {
        Constructor<AvoAuthService> constructor = AvoAuthService.class.getDeclaredConstructor(ModConfig.class);
        constructor.setAccessible(true);
        return constructor.newInstance(new ModConfig());
    }

    @SuppressWarnings("unchecked")
    private static HttpResponse<String> response(String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(body);
        return response;
    }

    private static String bodyOf(HttpRequest request) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>() {
            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(ByteBuffer item) {
                byte[] bytes = new byte[item.remaining()];
                item.get(bytes);
                body.writeBytes(bytes);
            }

            @Override
            public void onError(Throwable throwable) {
                throw new IllegalStateException(throwable);
            }

            @Override
            public void onComplete() {
            }
        });
        return body.toString(StandardCharsets.UTF_8);
    }
}

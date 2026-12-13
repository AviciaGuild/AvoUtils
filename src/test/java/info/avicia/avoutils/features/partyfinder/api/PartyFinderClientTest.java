package info.avicia.avoutils.features.partyfinder.api;

import info.avicia.avoutils.core.auth.AvoAuthService;
import info.avicia.avoutils.core.config.ModConfig;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class PartyFinderClientTest {

    private final PartyFinderClient client = new PartyFinderClient(new ModConfig());

    @Test
    void parseResponseParsesValidJson() throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn("{\"ok\":true,\"error\":null}");

        ApiResponse parsed = parseResponse(response);
        assertTrue(parsed.ok);
    }

    @Test
    void parseResponseHandlesMalformedJson() throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn("not json");

        ApiResponse parsed = parseResponse(response);
        assertFalse(parsed.ok);
        assertTrue(parsed.error.contains("Failed to parse response"));
    }

    @Test
    void parseResponseReadsWhichInGameMembersWereListedAndLeftOut() throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);

        when(response.body()).thenReturn("{\"ok\":true,\"data\":{\"party_id\":42,\"ingame_members\":[\"Alice\"]}}");
        ApiResponse created = parseResponse(response);
        assertEquals(42L, created.data.partyId);
        assertEquals(List.of("Alice"), created.data.ingameMembers);
        assertNull(created.data.excluded);

        when(response.body()).thenReturn("{\"ok\":true,\"message\":\"Left out.\",\"data\":{\"excluded\":true}}");
        ApiResponse leftOut = parseResponse(response);
        assertTrue(leftOut.ok);
        assertEquals(Boolean.TRUE, leftOut.data.excluded);

        // A backend from before members were left out sends neither
        when(response.body()).thenReturn("{\"ok\":true,\"data\":{\"party_id\":42}}");
        ApiResponse older = parseResponse(response);
        assertNull(older.data.ingameMembers);
        assertNull(older.data.excluded);

        when(response.body()).thenReturn("{\"ok\":true,\"message\":\"Bob is already in the party.\",\"data\":null}");
        assertNull(parseResponse(response).data);
    }

    @Test
    void throwOnErrorThrowsWithBackendErrorMessage() throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(500);
        when(response.body()).thenReturn("{\"error\":\"boom\"}");

        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> throwOnError(response, "listParties", "Failed to fetch parties"));
        assertEquals("boom", exception.getMessage());
    }

    @Test
    void throwOnErrorDoesNotThrowFor200() throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn("{}");

        throwOnError(response, "listParties", "Failed");
    }

    @Test
    void listPartiesUsesInjectedHttpClient() {
        HttpClient httpClient = mock(HttpClient.class);
        PartyFinderClient client = new PartyFinderClient(new ModConfig(), httpClient);

        try (MockedStatic<AvoAuthService> auth = mockStatic(AvoAuthService.class)) {
            AvoAuthService authService = mock(AvoAuthService.class);
            auth.when(AvoAuthService::getInstance).thenReturn(authService);
            when(authService.getSessionToken()).thenReturn(CompletableFuture.completedFuture("tok"));

            @SuppressWarnings("unchecked")
            HttpResponse<String> response = (HttpResponse<String>) mock(HttpResponse.class);
            when(response.statusCode()).thenReturn(200);
            when(response.body()).thenReturn("{\"parties\":[{\"party_id\":1,\"leader_name\":\"Steve\"}]}");

            doReturn(CompletableFuture.completedFuture(response))
                    .when(httpClient).sendAsync(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));

            List<PartyData> parties = client.listParties().join();

            assertEquals(1, parties.size());
            assertEquals(1L, parties.get(0).partyId);
        }
    }

    @Test
    void listPartiesReturnsEmptyListWhenPartiesFieldMissingOrEmpty() {
        HttpClient httpClient = mock(HttpClient.class);
        PartyFinderClient client = new PartyFinderClient(new ModConfig(), httpClient);

        try (MockedStatic<AvoAuthService> auth = mockStatic(AvoAuthService.class)) {
            AvoAuthService authService = mock(AvoAuthService.class);
            auth.when(AvoAuthService::getInstance).thenReturn(authService);
            when(authService.getSessionToken()).thenReturn(CompletableFuture.completedFuture("tok"));

            @SuppressWarnings("unchecked")
            HttpResponse<String> response = (HttpResponse<String>) mock(HttpResponse.class);
            when(response.statusCode()).thenReturn(200);
            when(response.body()).thenReturn("{}");

            doReturn(CompletableFuture.completedFuture(response))
                    .when(httpClient).sendAsync(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));

            List<PartyData> parties = client.listParties().join();
            assertTrue(parties.isEmpty());
        }
    }

    @Test
    void createPartySerializesIngameMembersAndReservedSlots() {
        HttpClient httpClient = mock(HttpClient.class);
        PartyFinderClient injectedClient = new PartyFinderClient(new ModConfig(), httpClient);

        try (MockedStatic<AvoAuthService> auth = mockStatic(AvoAuthService.class)) {
            AvoAuthService authService = mock(AvoAuthService.class);
            auth.when(AvoAuthService::getInstance).thenReturn(authService);
            when(authService.getSessionToken()).thenReturn(CompletableFuture.completedFuture("tok"));

            @SuppressWarnings("unchecked")
            HttpResponse<String> response = (HttpResponse<String>) mock(HttpResponse.class);
            when(response.statusCode()).thenReturn(200);
            when(response.body()).thenReturn("{\"ok\":true,\"data\":{\"party_id\":42}}");

            java.util.concurrent.atomic.AtomicReference<String> capturedBody = new java.util.concurrent.atomic.AtomicReference<>();
            org.mockito.Mockito.doAnswer(invocation -> {
                HttpRequest req = invocation.getArgument(0);
                req.bodyPublisher().ifPresent(pub -> {
                    java.nio.ByteBuffer[] holder = new java.nio.ByteBuffer[1];
                    pub.subscribe(new java.util.concurrent.Flow.Subscriber<>() {
                        @Override
                        public void onSubscribe(java.util.concurrent.Flow.Subscription s) {
                            s.request(Long.MAX_VALUE);
                        }

                        @Override
                        public void onNext(java.nio.ByteBuffer item) {
                            holder[0] = item;
                        }

                        @Override
                        public void onError(Throwable t) {}

                        @Override
                        public void onComplete() {}
                    });
                    if (holder[0] != null) {
                        byte[] bytes = new byte[holder[0].remaining()];
                        holder[0].get(bytes);
                        capturedBody.set(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
                    }
                });
                return CompletableFuture.completedFuture(response);
            }).when(httpClient).sendAsync(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));

            ApiResponse resp = injectedClient.createParty(
                    "dps", List.of("NOTG"), "NA", "chill", 1, List.of("Alice", "Bob"), true).join();

            assertTrue(resp.ok);
            assertEquals(42L, resp.data.partyId);
            String json = capturedBody.get();
            assertTrue(json.contains("\"reserved_slots\":1"));
            assertTrue(json.contains("\"ingame_members\":[\"Alice\",\"Bob\"]"));
        }
    }

    private ApiResponse parseResponse(HttpResponse<String> response) throws Exception {
        Method method = PartyFinderClient.class.getDeclaredMethod("parseResponse", HttpResponse.class);
        method.setAccessible(true);
        return (ApiResponse) method.invoke(client, response);
    }

    private void throwOnError(HttpResponse<String> response, String actionName, String prefix) throws Exception {
        Method method = PartyFinderClient.class.getDeclaredMethod(
                "throwOnError", HttpResponse.class, String.class, String.class);
        method.setAccessible(true);
        try {
            method.invoke(client, response, actionName, prefix);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw e;
        }
    }
}

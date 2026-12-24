package info.avicia.avoutils.core.auth;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import info.avicia.avoutils.core.api.AvoApiClient;
import info.avicia.avoutils.core.config.ModConfig;
import info.avicia.avoutils.core.util.ErrorText;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;

/**
 * Shared core authentication service. Coordinates Mojang join-server authentication
 * and caches the session token for backend requests.
 */
public class AvoAuthService {
    private static final Gson GSON = AvoApiClient.GSON;

    private static AvoAuthService instance;

    private final ModConfig config;
    private final HttpClient httpClient;
    private final ExecutorService authExecutor =
            Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "AvoAuth-Worker");
                t.setDaemon(true);
                return t;
            });

    private static final long TOKEN_TTL_MS = 23 * 60 * 60 * 1000L; // 23 hours

    private static final String SERVER_ID_DOMAIN = "avoutils-auth-v1";
    private static final int SERVER_ID_BYTES = 20;
    private static final int CLIENT_NONCE_BYTES = 16;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final Object authLock = new Object();
    private volatile String sessionToken = null;
    private volatile long sessionTokenExpiry = 0;
    private volatile long invalidatedGeneration = 0;
    private volatile Boolean cachedGuildMember = null;
    private volatile Boolean pendingGuildMember = null;
    private CompletableFuture<String> activeAuthFuture = null;

    private AvoAuthService(ModConfig config) {
        this.config = config;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        Runtime.getRuntime().addShutdownHook(new Thread(authExecutor::shutdownNow, "AvoAuth-Shutdown"));
    }

    public static synchronized void initialize(ModConfig config) {
        if (instance == null) {
            instance = new AvoAuthService(config);
        }
    }

    public static synchronized AvoAuthService getInstance() {
        if (instance == null) {
            throw new IllegalStateException("AvoAuthService not initialized.");
        }
        return instance;
    }

    public void invalidateToken() {
        synchronized (authLock) {
            sessionToken = null;
            sessionTokenExpiry = 0;
            cachedGuildMember = null;
            invalidatedGeneration++;
        }
    }

    public Boolean getCachedGuildMember() {
        return cachedGuildMember;
    }

    public void setCachedGuildMember(Boolean guildMember) {
        cachedGuildMember = guildMember;
    }

    /**
     * Whether the linked account is currently a member of the Avicia guild.
     */
    public boolean isGuildMember() {
        return cachedGuildMember != null && cachedGuildMember;
    }

    /**
     * Resolves guild membership status, returning immediately if cached,
     * or logging in asynchronously to check membership. If that doesn't work,
     * the future fails: then it isn't known, which is not the same as no.
     */
    public CompletableFuture<Boolean> resolveGuildMembership() {
        synchronized (authLock) {
            if (cachedGuildMember != null) {
                return CompletableFuture.completedFuture(cachedGuildMember);
            }
        }
        return getSessionToken().thenApply(token -> {
            Boolean guildMember = cachedGuildMember;
            if (guildMember == null) {
                throw new IllegalStateException("the login was interrupted, try again");
            }
            return guildMember;
        });
    }

    /**
     * Executes the appropriate callback based on guild membership; {@code onUnknown}
     * gets the reason if it can't be checked.
     * If cached, runs immediately on the calling thread.
     * If not cached, asynchronously resolves membership and dispatches the callback
     * on the Minecraft client thread (if available) or the async completion thread.
     */
    public void runIfGuildMember(Runnable onAuthorized, Runnable onDenied, Consumer<String> onUnknown) {
        Boolean known = getCachedGuildMember();
        if (known != null) {
            (known ? onAuthorized : onDenied).run();
            return;
        }
        resolveGuildMembership().whenComplete((isMember, error) -> {
            Runnable action = error != null ? () -> onUnknown.accept(ErrorText.of(error))
                    : isMember ? onAuthorized : onDenied;
            Minecraft client = Minecraft.getInstance();
            if (client != null) {
                client.execute(action);
            } else {
                action.run();
            }
        });
    }

    public CompletableFuture<String> getSessionToken() {
        synchronized (authLock) {
            if (sessionToken != null && System.currentTimeMillis() < sessionTokenExpiry) {
                return CompletableFuture.completedFuture(sessionToken);
            }
            if (sessionToken != null) {
                sessionToken = null;
                sessionTokenExpiry = 0;
            }
            if (activeAuthFuture != null) {
                return activeAuthFuture;
            }
            long genAtStart = invalidatedGeneration;
            activeAuthFuture = fetchSessionTokenAsync().thenApply(token -> {
                synchronized (authLock) {
                    // Discard token if invalidateToken() was called during auth
                    if (genAtStart == invalidatedGeneration) {
                        sessionToken = token;
                        sessionTokenExpiry = System.currentTimeMillis() + TOKEN_TTL_MS;
                        cachedGuildMember = pendingGuildMember;
                    }
                    pendingGuildMember = null;
                    activeAuthFuture = null;
                }
                return token;
            }).exceptionally(ex -> {
                synchronized (authLock) {
                    activeAuthFuture = null;
                }
                throw new RuntimeException(ErrorText.of(ex), ex);
            });
            return activeAuthFuture;
        }
    }

    private CompletableFuture<String> fetchSessionTokenAsync() {
        Minecraft mc = Minecraft.getInstance();
        User session = mc != null ? mc.getUser() : null;
        if (session == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("Not logged into Minecraft."));
        }
        UUID uuid = session.getProfileId();
        if (uuid == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("Not logged into Minecraft."));
        }
        String uuidStr = uuid.toString();
        String clientNonce = newClientNonce();

        // Get challenge
        HttpRequest challengeReq = HttpRequest.newBuilder()
                .uri(URI.create(config.getApiBaseUrl() + "/api/auth/challenge?uuid=" + uuidStr))
                .GET()
                .timeout(Duration.ofSeconds(10))
                .build();

        return httpClient.sendAsync(challengeReq, HttpResponse.BodyHandlers.ofString())
                .thenCompose(response -> {
                    if (response.statusCode() != 200) {
                        throw new RuntimeException("Failed to get challenge (HTTP " + response.statusCode() + ")");
                    }
                    AuthApiResponse apiResp = GSON.fromJson(response.body(), AuthApiResponse.class);
                    if (apiResp == null || apiResp.challenge == null) {
                        throw new RuntimeException("Invalid challenge response");
                    }
                    return CompletableFuture.completedFuture(apiResp.challenge);
                })
                .thenCompose(challenge -> {
                    // Join server via Mojang SessionService
                    String serverId = deriveServerId(challenge, clientNonce);
                    return CompletableFuture.runAsync(() -> {
                        try {
                            Minecraft client = Minecraft.getInstance();
                            if (client == null || client.services() == null || client.services().sessionService() == null) {
                                throw new IllegalStateException("Minecraft session service unavailable.");
                            }
                            client.services().sessionService().joinServer(
                                    session.getProfileId(),
                                    session.getAccessToken(),
                                    serverId
                            );
                        } catch (Exception e) {
                            throw new RuntimeException("Mojang authentication failed: " + e.getMessage(), e);
                        }
                    }, authExecutor).thenApply(v -> challenge);
                })
                .thenCompose(challenge -> {
                    // Post to login
                    JsonObject body = new JsonObject();
                    body.addProperty("uuid", uuidStr);
                    body.addProperty("username", session.getName());
                    body.addProperty("challenge", challenge);
                    body.addProperty("client_nonce", clientNonce);

                    HttpRequest loginReq = HttpRequest.newBuilder()
                            .uri(URI.create(config.getApiBaseUrl() + "/api/auth/login"))
                            .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body)))
                            .header("Content-Type", "application/json")
                            .timeout(Duration.ofSeconds(10))
                            .build();

                    return httpClient.sendAsync(loginReq, HttpResponse.BodyHandlers.ofString());
                })
                .thenApply(response -> {
                    if (response.statusCode() != 200) {
                        String errorMsg = AvoApiClient.errorMessage(response.body());
                        throw new RuntimeException(errorMsg != null ? errorMsg : "Login failed (HTTP " + response.statusCode() + ")");
                    }
                    AuthApiResponse apiResp = GSON.fromJson(response.body(), AuthApiResponse.class);
                    if (apiResp == null || apiResp.token == null) {
                        throw new RuntimeException("Invalid login response: missing token");
                    }
                    pendingGuildMember = apiResp.guildMember;
                    return apiResp.token;
                });
    }

    /**
     * A random value for one login. The backend only learns it with the login request, after the join at Mojang.
     */
    static String newClientNonce() {
        byte[] nonce = new byte[CLIENT_NONCE_BYTES];
        SECURE_RANDOM.nextBytes(nonce);
        return HexFormat.of().formatHex(nonce);
    }

    /**
     * The server ID to join with at Mojang: a hash of the backend's challenge and our own nonce.
     */
    static String deriveServerId(String challenge, String clientNonce) {
        String material = SERVER_ID_DOMAIN + ":" + challenge + ":" + clientNonce;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(material.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, SERVER_ID_BYTES);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available.", e);
        }
    }

    private static class AuthApiResponse {
        public String challenge;
        public String token;
        public Boolean guildMember;
    }
}

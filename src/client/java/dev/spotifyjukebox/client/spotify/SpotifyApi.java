package dev.spotifyjukebox.client.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.spotifyjukebox.core.Pkce;
import dev.spotifyjukebox.core.SpotifyLink;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

/**
 * Minimal Spotify Web API client. Every call is asynchronous, so nothing here ever blocks the game.
 * The audio itself plays in the user's Spotify app; this class only sends commands to it.
 */
public final class SpotifyApi {
    public static final String SCOPES = "user-read-playback-state user-modify-playback-state playlist-read-private";
    private static final String API = "https://api.spotify.com/v1";
    private static final String TOKEN_URL = "https://accounts.spotify.com/api/token";
    private static final SpotifyApi INSTANCE = new SpotifyApi();

    public record PlayerState(boolean playing, int volume, boolean supportsVolume, String title,
                              Track track, long progressMs, long fetchedAt) {}
    /** What is playing: name, artists, length and a small album cover URL ("" when unknown). */
    public record Track(String id, String name, String artists, long durationMs, String coverUrl) {}
    public record Playlist(String name, String uri) {}

    /** A failure with a message that can be shown to the player as is. */
    public static final class SpotifyException extends RuntimeException {
        public SpotifyException(String message) { super(message, null, false, false); }
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private String accessToken = "";
    private long expiresAt = 0;
    private CompletableFuture<String> refreshing;

    public static SpotifyApi get() { return INSTANCE; }

    private SpotifyApi() {}

    public boolean isLoggedIn() {
        return !ClientConfig.get().refreshToken.isEmpty();
    }

    public boolean hasClientId() {
        return !ClientConfig.get().clientId.isBlank();
    }

    /** Turns any nested exception into a message the player can read. */
    public static String describe(Throwable t) {
        while ((t instanceof CompletionException || t instanceof java.util.concurrent.ExecutionException) && t.getCause() != null) t = t.getCause();
        if (t instanceof SpotifyException) return t.getMessage();
        if (t instanceof java.net.ConnectException || t instanceof java.net.http.HttpTimeoutException)
            return "Sem conexão com o Spotify. Confira sua internet.";
        if (t instanceof java.util.concurrent.TimeoutException)
            return "O login demorou demais. Clique em Entrar no Spotify de novo.";
        if (t instanceof java.net.BindException)
            return "A porta " + AuthServer.PORT + " já está em uso. Feche o outro programa e tente de novo.";
        return "Erro inesperado: " + t.getClass().getSimpleName() + (t.getMessage() == null ? "" : " - " + t.getMessage());
    }

    // ---------------------------------------------------------------- login

    /**
     * Starts the PKCE login in the browser. {@code openUrl} receives the local setup page, where the
     * player pastes the Client ID and continues to Spotify's own login.
     */
    public CompletableFuture<Void> login(Consumer<String> openUrl) {
        String verifier = Pkce.verifier();
        String state = UUID.randomUUID().toString();
        CompletableFuture<AuthServer.Result> done;
        try {
            done = AuthServer.start(ClientConfig.get().clientId, state, clientId -> "https://accounts.spotify.com/authorize?" + form(Map.of(
                    "client_id", clientId,
                    "response_type", "code",
                    "redirect_uri", AuthServer.REDIRECT_URI,
                    "code_challenge_method", "S256",
                    "code_challenge", Pkce.challenge(verifier),
                    "scope", SCOPES,
                    "state", state)));
        } catch (Exception e) {
            return CompletableFuture.failedFuture(e);
        }
        openUrl.accept(AuthServer.HOME_URL);
        return done.thenCompose(r -> {
            ClientConfig cfg = ClientConfig.get();
            cfg.clientId = r.clientId();
            cfg.save();
            return tokenRequest(Map.of(
                    "grant_type", "authorization_code",
                    "code", r.code(),
                    "redirect_uri", AuthServer.REDIRECT_URI,
                    "client_id", r.clientId(),
                    "code_verifier", verifier));
        }).thenAccept(t -> { });
    }

    public void logout() {
        ClientConfig cfg = ClientConfig.get();
        cfg.refreshToken = "";
        cfg.save();
        synchronized (this) { accessToken = ""; expiresAt = 0; }
    }

    private CompletableFuture<String> tokenRequest(Map<String, String> params) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(TOKEN_URL))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(params)))
                .build();
        return http.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenApply(resp -> {
            JsonObject json = parseObject(resp.body());
            if (resp.statusCode() != 200) {
                String err = json.has("error") ? json.get("error").getAsString() : String.valueOf(resp.statusCode());
                if ("invalid_grant".equals(err) && "refresh_token".equals(params.get("grant_type"))) {
                    logout();
                    throw new SpotifyException("Seu login no Spotify expirou. Entre de novo pela tela do mod (tecla J).");
                }
                if ("invalid_client".equals(err))
                    throw new SpotifyException("Client ID inválido. Confira o código colado na tela do mod.");
                throw new SpotifyException("O Spotify recusou o login (" + err + ").");
            }
            String token = json.get("access_token").getAsString();
            int expiresIn = json.has("expires_in") ? json.get("expires_in").getAsInt() : 3600;
            synchronized (this) {
                accessToken = token;
                expiresAt = System.currentTimeMillis() + expiresIn * 1000L;
            }
            if (json.has("refresh_token")) {
                ClientConfig cfg = ClientConfig.get();
                cfg.refreshToken = json.get("refresh_token").getAsString();
                cfg.save();
            }
            return token;
        });
    }

    private synchronized CompletableFuture<String> token(boolean forceRefresh) {
        if (!forceRefresh && !accessToken.isEmpty() && System.currentTimeMillis() < expiresAt - 30_000)
            return CompletableFuture.completedFuture(accessToken);
        if (!isLoggedIn())
            return CompletableFuture.failedFuture(new SpotifyException("Você ainda não entrou no Spotify. Aperte J e clique em \"Entrar no Spotify\"."));
        if (refreshing == null || refreshing.isDone()) {
            ClientConfig cfg = ClientConfig.get();
            refreshing = tokenRequest(Map.of(
                    "grant_type", "refresh_token",
                    "refresh_token", cfg.refreshToken,
                    "client_id", cfg.clientId.trim()));
        }
        return refreshing;
    }

    // ---------------------------------------------------------------- player

    /** Plays a spotify: URI (track, album, playlist, artist), or resumes when uri is null. */
    public CompletableFuture<Void> play(String uri) {
        JsonObject body = null;
        if (uri != null && !uri.isBlank()) {
            body = new JsonObject();
            if (SpotifyLink.isTrack(uri)) {
                JsonArray uris = new JsonArray();
                uris.add(uri);
                body.add("uris", uris);
            } else {
                body.addProperty("context_uri", uri);
            }
        }
        String payload = body == null ? "" : body.toString();
        return call("PUT", "/me/player/play", payload, true).thenAccept(r -> { });
    }

    public CompletableFuture<Void> pause() {
        return call("PUT", "/me/player/pause", "", false).thenAccept(r -> { });
    }

    public CompletableFuture<Void> next() {
        return call("POST", "/me/player/next", "", false).thenAccept(r -> { });
    }

    public CompletableFuture<Void> previous() {
        return call("POST", "/me/player/previous", "", false).thenAccept(r -> { });
    }

    public CompletableFuture<Void> setVolume(int percent) {
        int p = Math.max(0, Math.min(100, percent));
        return call("PUT", "/me/player/volume?volume_percent=" + p, "", false).thenAccept(r -> { });
    }

    /** Current playback; completes with null when nothing is playing anywhere. */
    public CompletableFuture<PlayerState> state() {
        return call("GET", "/me/player?additional_types=track,episode", null, false).thenApply(body -> {
            if (body == null || body.isBlank()) return null;
            JsonObject o = parseObject(body);
            boolean playing = o.has("is_playing") && o.get("is_playing").getAsBoolean();
            int volume = 100;
            boolean supports = true;
            if (o.has("device") && o.get("device").isJsonObject()) {
                JsonObject d = o.getAsJsonObject("device");
                if (d.has("volume_percent") && !d.get("volume_percent").isJsonNull()) volume = d.get("volume_percent").getAsInt();
                if (d.has("supports_volume")) supports = d.get("supports_volume").getAsBoolean();
            }
            Track track = null;
            if (o.has("item") && o.get("item").isJsonObject()) {
                JsonObject item = o.getAsJsonObject("item");
                String name = str(item, "name");
                StringJoiner sj = new StringJoiner(", ");
                if (item.has("artists") && item.get("artists").isJsonArray()) {
                    for (JsonElement a : item.getAsJsonArray("artists"))
                        if (a.isJsonObject()) sj.add(str(a.getAsJsonObject(), "name"));
                } else if (item.has("show") && item.get("show").isJsonObject()) {
                    sj.add(str(item.getAsJsonObject("show"), "name")); // podcasts
                }
                long duration = item.has("duration_ms") ? item.get("duration_ms").getAsLong() : 0;
                JsonObject images = item.has("album") && item.get("album").isJsonObject() ? item.getAsJsonObject("album") : item;
                track = new Track(str(item, "id").isEmpty() ? str(item, "uri") : str(item, "id"), name, sj.toString(), duration, smallestCover(images));
            }
            long progress = o.has("progress_ms") && !o.get("progress_ms").isJsonNull() ? o.get("progress_ms").getAsLong() : 0;
            String title = track == null ? "" : track.name() + (track.artists().isEmpty() ? "" : " - " + track.artists());
            return new PlayerState(playing, volume, supports, title, track, progress, System.currentTimeMillis());
        });
    }

    public CompletableFuture<List<Playlist>> playlists() {
        return call("GET", "/me/playlists?limit=50", null, false).thenApply(body -> {
            List<Playlist> out = new ArrayList<>();
            JsonObject o = parseObject(body);
            if (o.has("items") && o.get("items").isJsonArray()) {
                for (JsonElement e : o.getAsJsonArray("items")) {
                    if (!e.isJsonObject()) continue;
                    JsonObject p = e.getAsJsonObject();
                    if (p.has("uri") && p.has("name")) out.add(new Playlist(p.get("name").getAsString(), p.get("uri").getAsString()));
                }
            }
            return out;
        });
    }

    // ---------------------------------------------------------------- plumbing

    private CompletableFuture<String> call(String method, String path, String body, boolean pickDevice) {
        return token(false)
                .thenCompose(t -> send(method, path, body, t))
                .thenCompose(resp -> resp.statusCode() == 401
                        ? token(true).thenCompose(t -> send(method, path, body, t))
                        : CompletableFuture.completedFuture(resp))
                .thenCompose(resp -> {
                    int code = resp.statusCode();
                    String text = resp.body() == null ? "" : resp.body();
                    if (code >= 200 && code < 300) return CompletableFuture.completedFuture(text);
                    if (code == 404 && pickDevice && !path.contains("device_id=")) {
                        return findDevice().thenCompose(id -> call(method, path + (path.contains("?") ? "&" : "?") + "device_id=" + id, body, false));
                    }
                    throw failure(code, text);
                });
    }

    private CompletableFuture<String> findDevice() {
        return call("GET", "/me/player/devices", null, false).thenApply(body -> {
            JsonObject o = parseObject(body);
            String first = null, computer = null;
            if (o.has("devices") && o.get("devices").isJsonArray()) {
                for (JsonElement e : o.getAsJsonArray("devices")) {
                    JsonObject d = e.getAsJsonObject();
                    if (!d.has("id") || d.get("id").isJsonNull()) continue;
                    String id = d.get("id").getAsString();
                    if (d.has("is_active") && d.get("is_active").getAsBoolean()) return id;
                    if (first == null) first = id;
                    if (computer == null && d.has("type") && "Computer".equalsIgnoreCase(d.get("type").getAsString())) computer = id;
                }
            }
            if (computer != null) return computer;
            if (first != null) return first;
            throw new SpotifyException("Nenhum Spotify aberto. Abra o app do Spotify no PC (ou no celular) e tente de novo.");
        });
    }

    private static SpotifyException failure(int code, String body) {
        String reason = "";
        try {
            JsonObject err = parseObject(body).getAsJsonObject("error");
            if (err != null && err.has("reason")) reason = err.get("reason").getAsString();
            else if (err != null && err.has("message")) reason = err.get("message").getAsString();
        } catch (Exception ignored) { }
        if (reason.contains("PREMIUM")) return new SpotifyException("Para controlar o Spotify é preciso ter Spotify Premium.");
        if (reason.contains("NO_ACTIVE_DEVICE") || code == 404)
            return new SpotifyException("Nenhum Spotify aberto. Abra o app do Spotify no PC (ou no celular) e tente de novo.");
        if (code == 429) return new SpotifyException("O Spotify pediu para ir mais devagar. Espere alguns segundos.");
        if (code == 403) return new SpotifyException("O Spotify não deixou fazer isso agora" + (reason.isEmpty() ? "." : " (" + reason + ")."));
        return new SpotifyException("Erro do Spotify (" + code + (reason.isEmpty() ? "" : ": " + reason) + ").");
    }

    private CompletableFuture<HttpResponse<String>> send(String method, String path, String body, String token) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(API + path))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token);
        if (body == null) {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            b.header("Content-Type", "application/json");
            b.method(method, HttpRequest.BodyPublishers.ofString(body));
        }
        return http.sendAsync(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    /** Spotify lists covers largest first (640, 300, 64 px); the 64 px one is enough for the HUD. */
    private static String smallestCover(JsonObject holder) {
        if (!holder.has("images") || !holder.get("images").isJsonArray()) return "";
        String best = "";
        for (JsonElement e : holder.getAsJsonArray("images"))
            if (e.isJsonObject()) best = str(e.getAsJsonObject(), "url");
        return best;
    }

    /** Downloads raw bytes (album covers). */
    public CompletableFuture<byte[]> download(String url) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15)).GET().build();
        return http.sendAsync(req, HttpResponse.BodyHandlers.ofByteArray()).thenApply(r -> {
            if (r.statusCode() != 200) throw new SpotifyException("capa indisponível");
            return r.body();
        });
    }

    private static JsonObject parseObject(String s) {
        try {
            JsonElement e = JsonParser.parseString(s == null ? "" : s);
            return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
        } catch (Exception e) {
            return new JsonObject();
        }
    }

    private static String form(Map<String, String> params) {
        StringJoiner sj = new StringJoiner("&");
        params.forEach((k, v) -> sj.add(URLEncoder.encode(k, StandardCharsets.UTF_8) + "=" + URLEncoder.encode(v, StandardCharsets.UTF_8)));
        return sj.toString();
    }
}

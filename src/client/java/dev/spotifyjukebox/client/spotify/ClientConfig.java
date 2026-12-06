package dev.spotifyjukebox.client.spotify;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Saved in config/spotify_jukebox.json. */
public final class ClientConfig {
    public enum Mode { JUKEBOX, GLOBAL }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("spotify_jukebox.json");
    private static ClientConfig instance;

    public String clientId = "";
    public String refreshToken = "";
    public Mode mode = Mode.JUKEBOX;
    public String selectedPlaylistUri = "";
    public String selectedPlaylistName = "";
    public boolean hudEnabled = true;
    /** HUD size (0.5 to 2.0) and position as fractions of the free screen space (1, 0 = top-right). */
    public float hudScale = 1.0f;
    public float hudX = 1.0f;
    public float hudY = 0.0f;
    public dev.spotifyjukebox.client.hud.HudPalette hudPalette = new dev.spotifyjukebox.client.hud.HudPalette();

    public static synchronized ClientConfig get() {
        if (instance == null) {
            instance = new ClientConfig();
            try {
                if (Files.exists(FILE)) {
                    ClientConfig loaded = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), ClientConfig.class);
                    if (loaded != null) instance = loaded;
                }
            } catch (Exception ignored) {
                // corrupted file: start fresh
            }
            if (instance.mode == null) instance.mode = Mode.JUKEBOX;
            if (instance.clientId == null) instance.clientId = "";
            if (instance.refreshToken == null) instance.refreshToken = "";
            if (instance.hudPalette == null) instance.hudPalette = new dev.spotifyjukebox.client.hud.HudPalette();
        }
        return instance;
    }

    public synchronized void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }
}

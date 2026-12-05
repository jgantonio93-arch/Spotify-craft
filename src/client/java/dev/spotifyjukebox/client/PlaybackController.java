package dev.spotifyjukebox.client;

import dev.spotifyjukebox.ModItems;
import dev.spotifyjukebox.client.hud.NowPlaying;
import dev.spotifyjukebox.client.spotify.ClientConfig;
import dev.spotifyjukebox.client.spotify.SpotifyApi;
import dev.spotifyjukebox.core.VolumeCurve;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Decides when Spotify plays, pauses and how loud it is.
 * Jukebox mode: music comes "from" the jukebox and fades with distance.
 * Global mode: music plays at the normal volume everywhere and Minecraft's own music is muted.
 */
public final class PlaybackController {
    private static final int LEVEL_EVENT_JUKEBOX_PLAY = 1010;
    private static final int LEVEL_EVENT_JUKEBOX_STOP = 1011;
    private static final long VOLUME_INTERVAL_MS = 1000;
    private static final int VOLUME_STEP = 5;
    private static final PlaybackController INSTANCE = new PlaybackController();

    private final SpotifyApi api = SpotifyApi.get();

    private volatile BlockPos activePos;
    private volatile ResourceKey<Level> activeDim;
    /** The user's own Spotify volume before we started fading it; restored when the jukebox stops. */
    private volatile Integer savedVolume;
    private volatile boolean playing;
    private volatile boolean startedOnce;
    private volatile BlockPos lastSpotifyJukeboxEvent;
    private int lastSentVolume = -1;
    private long lastSentAt;

    public static PlaybackController get() { return INSTANCE; }

    private PlaybackController() {}

    public boolean isPlaying() { return playing; }

    public boolean jukeboxActive() { return activePos != null; }

    /** Last jukebox that started a Spotify disc (diagnostics and tests). */
    public BlockPos lastSpotifyJukeboxEvent() { return lastSpotifyJukeboxEvent; }

    public boolean shouldMuteVanillaMusic() {
        return playing && ClientConfig.get().mode == ClientConfig.Mode.GLOBAL;
    }

    // ---------------------------------------------------------------- events

    /** Called on the client thread for every level event (see ClientLevelMixin). */
    public void onLevelEvent(int type, BlockPos pos, int data) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (type == LEVEL_EVENT_JUKEBOX_PLAY) {
            boolean ours = mc.level.registryAccess().lookupOrThrow(Registries.JUKEBOX_SONG).get(data)
                    .map(h -> h.is(ModItems.SPOTIFY_SONG)).orElse(false);
            if (ours) {
                lastSpotifyJukeboxEvent = pos.immutable();
                startJukebox(pos.immutable(), mc.level.dimension());
            }
        } else if (type == LEVEL_EVENT_JUKEBOX_STOP) {
            if (pos.equals(activePos)) stopJukebox();
        }
    }

    public void onDisconnect() {
        if (activePos != null) stopJukebox();
    }

    /** Game closing: pause a jukebox song and give the user their volume back, waiting up to 2 s. */
    public void onGameClosing() {
        if (activePos == null) return;
        activePos = null;
        try {
            stopAndRestore().get(2, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }

    public void tick(Minecraft mc) {
        BlockPos pos = activePos;
        if (pos == null || mc.level == null || mc.player == null) return;
        boolean sameDim = mc.level.dimension().equals(activeDim);
        if (sameDim && mc.level.isLoaded(pos)) {
            BlockState state = mc.level.getBlockState(pos);
            if (!state.is(Blocks.JUKEBOX) || !state.getValue(JukeboxBlock.HAS_RECORD)) {
                stopJukebox();
                return;
            }
        }
        Integer max = savedVolume;
        if (!playing || max == null || ClientConfig.get().mode != ClientConfig.Mode.JUKEBOX) return;
        double distance = sameDim ? Math.sqrt(mc.player.distanceToSqr(Vec3.atCenterOf(pos))) : Double.MAX_VALUE;
        int target = VolumeCurve.percentAt(distance, max);
        long now = System.currentTimeMillis();
        if (target == lastSentVolume || now - lastSentAt < VOLUME_INTERVAL_MS) return;
        boolean edge = target == 0 || target == max;
        if (Math.abs(target - lastSentVolume) < VOLUME_STEP && !edge) return;
        lastSentVolume = target;
        lastSentAt = now;
        api.setVolume(target).exceptionally(e -> null); // some devices (phones) refuse volume changes; not worth a message
    }

    // ---------------------------------------------------------------- jukebox

    private void startJukebox(BlockPos pos, ResourceKey<Level> dim) {
        if (!api.isLoggedIn()) {
            message("Entre no Spotify primeiro: aperte J e clique em \"Entrar no Spotify\".");
            return;
        }
        activePos = pos;
        activeDim = dim;
        lastSentVolume = -1;
        readDiscUri(pos, dim)
                .thenCompose(uri -> {
                    String chosen = uri.isEmpty() ? ClientConfig.get().selectedPlaylistUri : uri;
                    if (uri.isEmpty() && chosen.isEmpty())
                        message("Disco sem link: tocando o que estava no seu Spotify. Grave um link com /spotify disco <link>.");
                    return rememberVolume().thenCompose(v -> api.play(chosen.isEmpty() ? null : chosen));
                })
                .thenRun(this::markPlaying)
                .exceptionally(this::report);
    }

    private void stopJukebox() {
        activePos = null;
        stopAndRestore().exceptionally(e -> null);
    }

    private CompletableFuture<Void> stopAndRestore() {
        boolean wasPlaying = playing;
        playing = false;
        CompletableFuture<Void> paused = wasPlaying ? api.pause().exceptionally(e -> null) : CompletableFuture.completedFuture(null);
        return paused.thenCompose(v -> restoreVolume());
    }

    private CompletableFuture<Void> rememberVolume() {
        if (savedVolume != null) return CompletableFuture.completedFuture(null);
        return api.state().handle((s, e) -> {
            savedVolume = (s == null || !s.supportsVolume()) ? 100 : Math.max(s.volume(), 10);
            return null;
        });
    }

    private CompletableFuture<Void> restoreVolume() {
        Integer v = savedVolume;
        savedVolume = null;
        lastSentVolume = -1;
        return v == null ? CompletableFuture.completedFuture(null) : api.setVolume(v).exceptionally(e -> null);
    }

    /** Reads the link recorded on the disc in the jukebox (single player: straight from the integrated server). */
    public static CompletableFuture<String> readDiscUri(BlockPos pos, ResourceKey<Level> dim) {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return CompletableFuture.completedFuture("");
        return CompletableFuture.supplyAsync(() -> {
            ServerLevel level = server.getLevel(dim);
            if (level != null && level.getBlockEntity(pos) instanceof JukeboxBlockEntity jukebox)
                return ModItems.uriOf(jukebox.getTheItem());
            return "";
        }, server).completeOnTimeout("", 2, TimeUnit.SECONDS);
    }

    // ---------------------------------------------------------------- controls (screen)

    public void togglePlayPause() {
        if (playing) {
            api.pause().thenRun(() -> { playing = false; NowPlaying.get().refreshSoon(); }).exceptionally(this::report);
            return;
        }
        if (ClientConfig.get().mode == ClientConfig.Mode.JUKEBOX && activePos == null) {
            message("No modo Jukebox a música sai da Jukebox: coloque um Disco do Spotify nela, ou mude para o modo Global.");
            return;
        }
        String playlist = ClientConfig.get().selectedPlaylistUri;
        boolean fresh = !startedOnce && !playlist.isEmpty();
        api.play(fresh ? playlist : null).thenRun(this::markPlaying).exceptionally(this::report);
    }

    public void playPlaylist(String uri, String name) {
        ClientConfig cfg = ClientConfig.get();
        cfg.selectedPlaylistUri = uri;
        cfg.selectedPlaylistName = name;
        cfg.save();
        if (cfg.mode == ClientConfig.Mode.JUKEBOX && activePos == null) {
            message("Playlist escolhida: " + name + ". Ela toca quando você colocar um Disco do Spotify sem link na Jukebox.");
            return;
        }
        api.play(uri).thenRun(this::markPlaying).exceptionally(this::report);
    }

    public void next() { api.next().thenRun(NowPlaying.get()::refreshSoon).exceptionally(this::report); }

    public void previous() { api.previous().thenRun(NowPlaying.get()::refreshSoon).exceptionally(this::report); }

    public void toggleMode() {
        ClientConfig cfg = ClientConfig.get();
        cfg.mode = cfg.mode == ClientConfig.Mode.JUKEBOX ? ClientConfig.Mode.GLOBAL : ClientConfig.Mode.JUKEBOX;
        cfg.save();
        if (cfg.mode == ClientConfig.Mode.GLOBAL) {
            restoreVolume(); // full volume everywhere
            if (playing) stopVanillaMusic();
        } else if (activePos == null && playing) {
            api.pause().thenRun(() -> playing = false).exceptionally(this::report);
        } else if (activePos != null) {
            rememberVolume(); // fade again from the current volume
        }
    }

    // ---------------------------------------------------------------- helpers

    private void markPlaying() {
        NowPlaying.get().refreshSoon();
        playing = true;
        startedOnce = true;
        if (ClientConfig.get().mode == ClientConfig.Mode.GLOBAL) stopVanillaMusic();
    }

    private static void stopVanillaMusic() {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.getMusicManager().stopPlaying());
    }

    private Void report(Throwable t) {
        message(SpotifyApi.describe(t));
        return null;
    }

    public static void message(String text) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.gui == null) return;
            mc.gui.getChat().addMessage(Component.literal("[Spotify] ").withStyle(ChatFormatting.GREEN)
                    .append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
        });
    }
}

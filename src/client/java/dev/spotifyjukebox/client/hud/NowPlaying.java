package dev.spotifyjukebox.client.hud;

import com.mojang.blaze3d.platform.NativeImage;
import dev.spotifyjukebox.ModItems;
import dev.spotifyjukebox.client.spotify.ClientConfig;
import dev.spotifyjukebox.client.spotify.SpotifyApi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

/**
 * Keeps track of what Spotify is playing for the HUD: polls the player every few seconds,
 * interpolates the progress between polls and turns the album cover into a texture.
 */
public final class NowPlaying {
    public static final Identifier COVER = ModItems.id("hud/cover");
    static final int COVER_PX = 64;
    private static final long POLL_PLAYING_MS = 3000;
    private static final long POLL_IDLE_MS = 8000;
    private static final NowPlaying INSTANCE = new NowPlaying();

    private volatile SpotifyApi.PlayerState state;
    private volatile boolean hasCover;
    private volatile long trackChangedAt;
    private volatile boolean testMode;
    private String coverFor = "";
    private long lastPoll;
    private boolean inFlight;

    public static NowPlaying get() { return INSTANCE; }

    private NowPlaying() {}

    public SpotifyApi.PlayerState state() { return state; }

    public boolean hasCover() { return hasCover; }

    public long trackChangedAt() { return trackChangedAt; }

    /** Progress in ms right now, moving forward between polls while playing. */
    public long progressNow() {
        SpotifyApi.PlayerState s = state;
        if (s == null || s.track() == null) return 0;
        long p = s.progressMs() + (s.playing() ? System.currentTimeMillis() - s.fetchedAt() : 0);
        long d = s.track().durationMs();
        return d > 0 ? Math.min(p, d) : p;
    }

    /** Asks for a fresh state soon (after play/pause/skip). */
    public void refreshSoon() {
        lastPoll = System.currentTimeMillis() - POLL_PLAYING_MS + 700;
    }

    public void tick(Minecraft mc) {
        if (testMode) return;
        SpotifyApi api = SpotifyApi.get();
        if (!api.isLoggedIn() || !ClientConfig.get().hudEnabled) {
            state = null;
            return;
        }
        long now = System.currentTimeMillis();
        SpotifyApi.PlayerState s = state;
        long interval = s != null && s.playing() ? POLL_PLAYING_MS : POLL_IDLE_MS;
        if (inFlight || now - lastPoll < interval) return;
        inFlight = true;
        lastPoll = now;
        api.state().whenComplete((fresh, err) -> mc.execute(() -> {
            inFlight = false;
            if (err != null) return; // keep the last state; errors are reported by the controls, not the HUD
            accept(mc, fresh);
        }));
    }

    private void accept(Minecraft mc, SpotifyApi.PlayerState fresh) {
        SpotifyApi.PlayerState old = state;
        state = fresh;
        String newId = fresh == null || fresh.track() == null ? "" : fresh.track().id();
        String oldId = old == null || old.track() == null ? "" : old.track().id();
        if (!newId.equals(oldId) && !newId.isEmpty()) trackChangedAt = System.currentTimeMillis();
        String url = fresh == null || fresh.track() == null ? "" : fresh.track().coverUrl();
        if (!url.equals(coverFor)) {
            coverFor = url;
            if (url.isEmpty()) {
                hasCover = false;
            } else {
                SpotifyApi.get().download(url)
                        .thenApply(NowPlaying::decode)
                        .whenComplete((img, e) -> mc.execute(() -> {
                            if (e != null || img == null || !url.equals(coverFor)) {
                                if (img != null) img.close();
                                if (url.equals(coverFor)) hasCover = false;
                                return;
                            }
                            upload(mc, img);
                        }));
            }
        }
    }

    private void upload(Minecraft mc, NativeImage img) {
        mc.getTextureManager().register(COVER, new DynamicTexture(() -> "Spotify album cover", img));
        hasCover = true;
    }

    /** Spotify covers are JPEG, which Minecraft cannot read, so Java's ImageIO decodes them. */
    static NativeImage decode(byte[] bytes) {
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(bytes));
            if (src == null) return null;
            return fromBuffered(src);
        } catch (Exception e) {
            return null;
        }
    }

    static NativeImage fromBuffered(BufferedImage src) {
        BufferedImage scaled = new BufferedImage(COVER_PX, COVER_PX, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = scaled.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, COVER_PX, COVER_PX, null);
        g.dispose();
        NativeImage img = new NativeImage(COVER_PX, COVER_PX, false);
        for (int y = 0; y < COVER_PX; y++)
            for (int x = 0; x < COVER_PX; x++)
                img.setPixel(x, y, scaled.getRGB(x, y) | 0xFF000000);
        return img;
    }

    /** Shows fixed data without Spotify (used by the automated in-game test for screenshots). */
    public void showForTest(Minecraft mc, SpotifyApi.PlayerState fake, BufferedImage cover) {
        testMode = true;
        state = fake;
        trackChangedAt = System.currentTimeMillis();
        coverFor = "test";
        if (cover != null) upload(mc, fromBuffered(cover));
        else hasCover = false;
    }
}

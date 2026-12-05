package dev.spotifyjukebox.client.hud;

import dev.spotifyjukebox.client.spotify.ClientConfig;
import dev.spotifyjukebox.client.spotify.SpotifyApi;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.ARGB;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * Minimal "now playing" card in the top-right corner, purple theme.
 * Cover, title (scrolls when long), artist, time / duration, gradient progress bar and a small
 * equalizer that dances while playing. Slides in and out, and glows briefly when the song changes.
 */
public final class NowPlayingHud implements HudElement {
    static final int W = 176;
    static final int H = 50;
    static final int MARGIN = 6;
    private static final int COVER = 38;

    // palette
    private static final int BG = 0xE6140C22;
    private static final int BG_SOFT = 0xFF2B1A4A;
    private static final int TITLE = 0xFFF5F0FF;
    private static final int ARTIST = 0xFFC4B5FD;
    private static final int TIME = 0xFF9A88C4;
    private static final int TRACK = 0x33FFFFFF;
    static final int ACCENT = 0xFFA855F7;
    private static final int GRAD_FROM = 0xFF7C3AED;
    private static final int GRAD_TO = 0xFFE879F9;

    private float shown;
    private long lastFrame = System.nanoTime();

    public static final float MIN_SCALE = 0.5f;
    public static final float MAX_SCALE = 2.0f;

    @Override
    public void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof HudEditScreen) return; // the editor draws its own preview
        NowPlaying np = NowPlaying.get();
        SpotifyApi.PlayerState s = np.state();
        ClientConfig cfg = ClientConfig.get();
        boolean want = cfg.hudEnabled && !mc.options.hideGui && s != null && s.track() != null;

        long nowNs = System.nanoTime();
        float dt = Math.min(0.1f, (nowNs - lastFrame) / 1_000_000_000f);
        lastFrame = nowNs;
        shown = Math.max(0f, Math.min(1f, shown + (want ? dt : -dt) / 0.35f));
        if (shown <= 0f || s == null || s.track() == null) return;
        float ease = 1f - (float) Math.pow(1f - shown, 3);

        float scale = clampScale(cfg.hudScale);
        int[] pos = place(g.guiWidth(), g.guiHeight(), scale, cfg.hudX, cfg.hudY);
        int x = pos[0], y = pos[1];
        int cw = Math.round(W * scale);
        // keep clear of the potion icons vanilla draws in the top-right corner
        if (x + cw > g.guiWidth() - 150 && y < 53) y = Math.max(y, topOffset(mc));
        // slide in from the nearest side
        float slide = (1f - ease) * (cw + MARGIN + 2);
        float dx = cfg.hudX >= 0.5f ? slide : -slide;

        g.pose().pushMatrix();
        g.pose().translate(x + dx, y);
        g.pose().scale(scale, scale);
        drawCard(g, mc.font, s, np.progressNow(), np.hasCover(), np.trackChangedAt(), ease);
        g.pose().popMatrix();
    }

    public static float clampScale(float s) {
        return Float.isNaN(s) ? 1f : Math.max(MIN_SCALE, Math.min(MAX_SCALE, s));
    }

    /** Top-left corner of the card for a position given as fractions (0..1) of the free space. */
    public static int[] place(int screenW, int screenH, float scale, float fx, float fy) {
        int cw = Math.round(W * scale), ch = Math.round(H * scale);
        int freeW = Math.max(0, screenW - 2 * MARGIN - cw), freeH = Math.max(0, screenH - 2 * MARGIN - ch);
        float cx = Math.max(0f, Math.min(1f, fx)), cy = Math.max(0f, Math.min(1f, fy));
        return new int[] {MARGIN + Math.round(cx * freeW), MARGIN + Math.round(cy * freeH)};
    }

    /** Inverse of {@link #place}: fractions for a top-left corner. */
    public static float[] fractions(int screenW, int screenH, float scale, int x, int y) {
        int cw = Math.round(W * scale), ch = Math.round(H * scale);
        int freeW = screenW - 2 * MARGIN - cw, freeH = screenH - 2 * MARGIN - ch;
        float fx = freeW <= 0 ? 1f : (x - MARGIN) / (float) freeW;
        float fy = freeH <= 0 ? 0f : (y - MARGIN) / (float) freeH;
        return new float[] {Math.max(0f, Math.min(1f, fx)), Math.max(0f, Math.min(1f, fy))};
    }

    /** Draws the whole card with its top-left corner at (0, 0), unscaled. */
    static void drawCard(GuiGraphics g, Font font, SpotifyApi.PlayerState s, long progress, boolean hasCover, long changedAt, float ease) {
        int x0 = 0, y0 = 0, x1 = W, y1 = H;
        long now = System.currentTimeMillis();

        // glow when the song changes
        long age = now - changedAt;
        if (age < 1500) glowRing(g, x0, y0, x1, y1, ARGB.multiplyAlpha(ACCENT, ease * 0.85f * (1f - age / 1500f)));
        roundedRect(g, x0, y0, x1, y1, ARGB.multiplyAlpha(BG, ease));

        // cover
        int cx = x0 + 6, cy = y0 + 6;
        if (hasCover) {
            g.blit(RenderPipelines.GUI_TEXTURED, NowPlaying.COVER, cx, cy, 0f, 0f, COVER, COVER,
                    NowPlaying.COVER_PX, NowPlaying.COVER_PX, NowPlaying.COVER_PX, NowPlaying.COVER_PX);
        } else {
            roundedRect(g, cx, cy, cx + COVER, cy + COVER, ARGB.multiplyAlpha(BG_SOFT, ease));
            text(g, font, "♪", cx + (COVER - font.width("♪")) / 2, cy + (COVER - 8) / 2, ARTIST, ease);
        }

        SpotifyApi.Track t = s.track();
        int tx = x0 + 50;
        int right = x1 - 8;

        // title (marquee) + equalizer
        int titleW = right - 12 - tx;
        marquee(g, font, t.name(), tx, y0 + 7, titleW, TITLE, ease, now - changedAt);
        equalizer(g, right - 8, y0 + 15, s.playing(), now, ease);

        // artist
        text(g, font, ellipsize(font, t.artists(), right - tx), tx, y0 + 18, ARTIST, ease);

        // time / duration
        String cur = time(progress);
        String dur = t.durationMs() > 0 ? time(t.durationMs()) : "--:--";
        text(g, font, cur, tx, y0 + 29, TIME, ease);
        text(g, font, dur, right - font.width(dur), y0 + 29, TIME, ease);

        // progress bar with gradient fill and a small knob
        int by = y0 + 41;
        g.fill(tx, by, right, by + 2, ARGB.multiplyAlpha(TRACK, ease));
        float frac = t.durationMs() > 0 ? Math.min(1f, progress / (float) t.durationMs()) : 0f;
        int filled = Math.round((right - tx) * frac);
        for (int i = 0; i < filled; i++) {
            int c = lerp(i / (float) Math.max(1, right - tx - 1), GRAD_FROM, GRAD_TO);
            g.fill(tx + i, by, tx + i + 1, by + 2, ARGB.multiplyAlpha(c, ease));
        }
        int kx = tx + filled;
        g.fill(kx - 1, by - 1, kx + 1, by + 3, ARGB.multiplyAlpha(0xFFFFFFFF, ease));
    }

    /** Sits below the potion effect icons, which vanilla also draws in the top-right corner. */
    private static int topOffset(Minecraft mc) {
        if (mc.player == null) return MARGIN;
        boolean good = false, bad = false;
        for (MobEffectInstance e : mc.player.getActiveEffects()) {
            if (!e.showIcon()) continue;
            if (e.getEffect().value().isBeneficial()) good = true; else bad = true;
        }
        if (bad) return 53;
        if (good) return 28;
        return MARGIN;
    }

    private static void equalizer(GuiGraphics g, int x, int baseY, boolean playing, long now, float a) {
        if (playing) {
            double sec = now / 1000.0;
            double[] speed = {7.1, 9.3, 5.7};
            double[] phase = {0.0, 1.7, 3.1};
            for (int i = 0; i < 3; i++) {
                int h = 2 + (int) Math.round(6 * (0.5 + 0.5 * Math.sin(sec * speed[i] + phase[i])));
                int c = lerp(i / 2f, GRAD_FROM, GRAD_TO);
                g.fill(x + i * 3, baseY - h, x + i * 3 + 2, baseY, ARGB.multiplyAlpha(c, a));
            }
        } else { // pause icon
            g.fill(x, baseY - 7, x + 2, baseY, ARGB.multiplyAlpha(ARTIST, a));
            g.fill(x + 5, baseY - 7, x + 7, baseY, ARGB.multiplyAlpha(ARTIST, a));
        }
    }

    /** Long titles wait 2 s, then scroll smoothly in a loop. */
    private static void marquee(GuiGraphics g, Font font, String s, int x, int y, int width, int color, float a, long sinceChange) {
        int w = font.width(s);
        if (w <= width) {
            text(g, font, s, x, y, color, a);
            return;
        }
        int gap = 24;
        double pxPerMs = 0.025;
        long pause = 2000;
        long period = pause + Math.round((w + gap) / pxPerMs);
        long phase = Math.floorMod(Math.max(0, sinceChange), period);
        int offset = phase < pause ? 0 : (int) Math.round((phase - pause) * pxPerMs);
        g.enableScissor(x, y - 1, x + width, y + 9);
        text(g, font, s, x - offset, y, color, a);
        text(g, font, s, x - offset + w + gap, y, color, a);
        g.disableScissor();
    }

    private static void text(GuiGraphics g, Font font, String s, int x, int y, int color, float a) {
        if (a < 0.1f || s.isEmpty()) return; // very low alpha text renders opaque in vanilla
        g.drawString(font, s, x, y, ARGB.multiplyAlpha(color, a), false);
    }

    static String ellipsize(Font font, String s, int width) {
        if (font.width(s) <= width) return s;
        String dots = "…";
        int end = s.length();
        while (end > 0 && font.width(s.substring(0, end) + dots) > width) end--;
        return s.substring(0, end).stripTrailing() + dots;
    }

    static String time(long ms) {
        long total = ms / 1000;
        long h = total / 3600, m = (total % 3600) / 60, sec = total % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, sec) : String.format("%d:%02d", m, sec);
    }

    private static int lerp(float t, int a, int b) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = Math.round(ar + (br - ar) * t), gg = Math.round(ag + (bg - ag) * t), bl = Math.round(ab + (bb - ab) * t);
        return 0xFF000000 | (r << 16) | (gg << 8) | bl;
    }

    /** 1 px rounded ring just outside the card. */
    private static void glowRing(GuiGraphics g, int x0, int y0, int x1, int y1, int c) {
        g.fill(x0 + 2, y0 - 1, x1 - 2, y0, c);
        g.fill(x0 + 2, y1, x1 - 2, y1 + 1, c);
        g.fill(x0 - 1, y0 + 2, x0, y1 - 2, c);
        g.fill(x1, y0 + 2, x1 + 1, y1 - 2, c);
        g.fill(x0, y0 + 1, x0 + 2, y0 + 2, c);
        g.fill(x0 + 1, y0, x0 + 2, y0 + 1, c);
        g.fill(x1 - 2, y0 + 1, x1, y0 + 2, c);
        g.fill(x1 - 2, y0, x1 - 1, y0 + 1, c);
        g.fill(x0, y1 - 2, x0 + 2, y1 - 1, c);
        g.fill(x0 + 1, y1 - 1, x0 + 2, y1, c);
        g.fill(x1 - 2, y1 - 2, x1, y1 - 1, c);
        g.fill(x1 - 2, y1 - 1, x1 - 1, y1, c);
    }

    private static void roundedRect(GuiGraphics g, int x0, int y0, int x1, int y1, int c) {
        g.fill(x0 + 2, y0, x1 - 2, y0 + 1, c);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, c);
        g.fill(x0, y0 + 2, x1, y1 - 2, c);
        g.fill(x0 + 1, y1 - 2, x1 - 1, y1 - 1, c);
        g.fill(x0 + 2, y1 - 1, x1 - 2, y1, c);
    }
}

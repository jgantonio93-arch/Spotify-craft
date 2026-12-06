package dev.spotifyjukebox.client.hud;

import dev.spotifyjukebox.client.spotify.ClientConfig;
import dev.spotifyjukebox.client.spotify.SpotifyApi;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Drag the card to move it, scroll (or use - / +) to resize. Snaps to the screen edges and center.
 */
public class HudEditScreen extends Screen {
    private static final float STEP = 0.1f;
    private static final int SNAP = 6;
    private static final SpotifyApi.Track SAMPLE = new SpotifyApi.Track("sample", "Nome da música", "Artista", 200_000, "");

    private final Screen parent;
    private final float startScale, startX, startY;
    private float scale, fx, fy;
    private boolean dragging;
    private double grabX, grabY;
    private boolean snappedX, snappedY;

    public HudEditScreen(Screen parent) {
        super(Component.literal("Editar HUD"));
        this.parent = parent;
        ClientConfig cfg = ClientConfig.get();
        startScale = scale = NowPlayingHud.clampScale(cfg.hudScale);
        startX = fx = cfg.hudX;
        startY = fy = cfg.hudY;
    }

    @Override
    protected void init() {
        int cx = this.width / 2, y = this.height - 28;
        addRenderableWidget(Button.builder(Component.literal("-"), b -> resize(-STEP)).bounds(cx - 154, y, 20, 20).build());
        addRenderableWidget(Button.builder(Component.literal("+"), b -> resize(STEP)).bounds(cx - 130, y, 20, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Padrão"), b -> {
            scale = 1f;
            fx = 1f;
            fy = 0f;
        }).bounds(cx - 104, y, 64, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancelar"), b -> {
            scale = startScale;
            fx = startX;
            fy = startY;
            close(false);
        }).bounds(cx - 34, y, 90, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Salvar"), b -> close(true)).bounds(cx + 62, y, 92, 20).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, this.width, this.height, 0x66000000);
        // faint center guides, brighter while snapped
        int cx = this.width / 2, cy = this.height / 2;
        g.fill(cx, 0, cx + 1, this.height, dragging && snappedX ? 0x99A855F7 : 0x22FFFFFF);
        g.fill(0, cy, this.width, cy + 1, dragging && snappedY ? 0x99A855F7 : 0x22FFFFFF);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int[] p = NowPlayingHud.place(this.width, this.height, scale, fx, fy);
        int w = Math.round(NowPlayingHud.W * scale), h = Math.round(NowPlayingHud.H * scale);

        NowPlaying np = NowPlaying.get();
        SpotifyApi.PlayerState real = np.state();
        boolean live = real != null && real.track() != null;
        SpotifyApi.PlayerState shown = live ? real
                : new SpotifyApi.PlayerState(true, 100, true, SAMPLE.name(), SAMPLE, 72_000, System.currentTimeMillis());

        g.pose().pushMatrix();
        g.pose().translate(p[0], p[1]);
        g.pose().scale(scale, scale);
        NowPlayingHud.drawCard(g, this.font, ClientConfig.get().hudPalette, shown, live ? np.progressNow() : 72_000, live && np.hasCover(), 0, 1f);
        g.pose().popMatrix();

        // dashed selection frame
        boolean hover = inside(mouseX, mouseY, p, w, h);
        int c = dragging || hover ? NowPlayingHud.ACCENT : 0x99FFFFFF;
        dashed(g, p[0] - 2, p[1] - 2, p[0] + w + 2, p[1] + h + 2, c);

        g.drawCenteredString(this.font, "Arraste o card para mover  •  role o mouse para mudar o tamanho", this.width / 2, this.height / 2 - 30, 0xFFFFFFFF);
        g.drawCenteredString(this.font, "Tamanho: " + Math.round(scale * 100) + "%", this.width / 2, this.height / 2 - 18, 0xFFC4B5FD);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        int[] p = NowPlayingHud.place(this.width, this.height, scale, fx, fy);
        int w = Math.round(NowPlayingHud.W * scale), h = Math.round(NowPlayingHud.H * scale);
        if (event.button() == 0 && inside(event.x(), event.y(), p, w, h)) {
            dragging = true;
            grabX = event.x() - p[0];
            grabY = event.y() - p[1];
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!dragging) return super.mouseDragged(event, dx, dy);
        moveTo(event.x() - grabX, event.y() - grabY);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) {
            resize(scrollY > 0 ? STEP : -STEP);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        close(true);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Moves the card so its top-left corner is at (x, y), snapping to edges and center lines. */
    private void moveTo(double x, double y) {
        int w = Math.round(NowPlayingHud.W * scale), h = Math.round(NowPlayingHud.H * scale);
        int m = NowPlayingHud.MARGIN;
        int ix = (int) Math.round(x), iy = (int) Math.round(y);
        snappedX = snappedY = false;
        int centerX = (this.width - w) / 2, centerY = (this.height - h) / 2;
        if (Math.abs(ix - centerX) <= SNAP) { ix = centerX; snappedX = true; }
        if (Math.abs(iy - centerY) <= SNAP) { iy = centerY; snappedY = true; }
        if (ix - m <= SNAP) ix = m;
        if (this.width - m - w - ix <= SNAP) ix = this.width - m - w;
        if (iy - m <= SNAP) iy = m;
        if (this.height - m - h - iy <= SNAP) iy = this.height - m - h;
        float[] f = NowPlayingHud.fractions(this.width, this.height, scale, ix, iy);
        fx = f[0];
        fy = f[1];
    }

    private void resize(float delta) {
        scale = NowPlayingHud.clampScale(Math.round((scale + delta) * 10f) / 10f);
    }

    private void close(boolean save) {
        if (save) {
            ClientConfig cfg = ClientConfig.get();
            cfg.hudScale = scale;
            cfg.hudX = fx;
            cfg.hudY = fy;
            cfg.save();
        }
        this.minecraft.setScreen(parent);
    }

    private static boolean inside(double mx, double my, int[] p, int w, int h) {
        return mx >= p[0] && mx < p[0] + w && my >= p[1] && my < p[1] + h;
    }

    private static void dashed(GuiGraphics g, int x0, int y0, int x1, int y1, int c) {
        for (int x = x0; x < x1; x += 4) {
            g.fill(x, y0, Math.min(x + 2, x1), y0 + 1, c);
            g.fill(x, y1 - 1, Math.min(x + 2, x1), y1, c);
        }
        for (int y = y0; y < y1; y += 4) {
            g.fill(x0, y, x0 + 1, Math.min(y + 2, y1), c);
            g.fill(x1 - 1, y, x1, Math.min(y + 2, y1), c);
        }
    }
}

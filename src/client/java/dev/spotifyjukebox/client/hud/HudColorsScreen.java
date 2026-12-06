package dev.spotifyjukebox.client.hud;

import dev.spotifyjukebox.client.spotify.ClientConfig;
import dev.spotifyjukebox.client.spotify.SpotifyApi;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.Map;

/**
 * Color picker for the HUD: pick a ready-made theme, or choose the part to color and drag in the
 * color square (saturation / brightness) and the rainbow bar (hue). Opacity slider and hex code too.
 * A live preview of the card sits at the top.
 */
public class HudColorsScreen extends Screen {
    private static final SpotifyApi.Track SAMPLE = new SpotifyApi.Track("sample", "Nome da música", "Artista", 200_000, "");
    private static final int SQ_W = 150, SQ_H = 60, HUE_W = 12, PICK_Y = 134;

    private final Screen parent;
    private final HudPalette original;
    private final HudPalette pal;
    private HudPalette.Slot slot = HudPalette.Slot.BG;
    private float hue, sat, val;
    private int alphaByte;
    private Opacity opacity;
    private EditBox hex;
    private boolean syncing;
    private int dragging; // 0 none, 1 square, 2 hue bar

    public HudColorsScreen(Screen parent) {
        super(Component.literal("Cores do HUD"));
        this.parent = parent;
        this.pal = ClientConfig.get().hudPalette;
        this.original = pal.copy();
    }

    private int left() { return this.width / 2 - 155; }

    private int hueX() { return left() + SQ_W + 6; }

    @Override
    protected void init() {
        int cx = this.width / 2, left = left();

        // themes: buttons sized to their names, spread over the full row
        int total = 0, n = HudPalette.PRESETS.size();
        for (String name : HudPalette.PRESETS.keySet()) total += this.font.width(name) + 8;
        float gap = Math.max(1f, (310f - total) / (n - 1));
        float px = left;
        for (Map.Entry<String, HudPalette> e : HudPalette.PRESETS.entrySet()) {
            HudPalette preset = e.getValue();
            int w = this.font.width(e.getKey()) + 8;
            addRenderableWidget(Button.builder(Component.literal(e.getKey()), b -> {
                pal.setFrom(preset.copy());
                loadSlot();
            }).bounds(Math.round(px), 62, w, 20).build());
            px += w + gap;
        }

        // which part of the card
        HudPalette.Slot[] slots = HudPalette.Slot.values();
        for (int k = 0; k < slots.length; k++) {
            HudPalette.Slot s = slots[k];
            boolean firstRow = k < 4;
            int w = firstRow ? 75 : 101;
            int x = firstRow ? left + k * 78 : left + (k - 4) * 104;
            addRenderableWidget(Button.builder(Component.literal((s == slot ? "> " : "") + s.label), b -> {
                slot = s;
                rebuildWidgets();
            }).bounds(x, firstRow ? 88 : 110, w, 20).build());
        }

        // opacity + hex, to the right of the picker
        int rx = hueX() + HUE_W + 10, rw = cx + 155 - rx;
        opacity = addRenderableWidget(new Opacity(rx, PICK_Y, rw));
        hex = new EditBox(this.font, rx, PICK_Y + 42, rw, 18, Component.literal("Hex"));
        hex.setMaxLength(9);
        hex.setResponder(text -> {
            if (syncing) return;
            Integer v = HudPalette.tryParse(text);
            if (v != null) {
                pal.set(slot, v);
                readHsv(v);
                syncing = true;
                opacity.setAlpha(alphaByte);
                syncing = false;
            }
        });
        addRenderableWidget(hex);

        int by = this.height - 26;
        addRenderableWidget(Button.builder(Component.literal("Padrão"), b -> {
            pal.setFrom(new HudPalette());
            loadSlot();
        }).bounds(left, by, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancelar"), b -> {
            pal.setFrom(original);
            close();
        }).bounds(left + 105, by, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Salvar"), b -> {
            ClientConfig.get().save();
            close();
        }).bounds(left + 210, by, 100, 20).build());

        loadSlot();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);

        // live preview
        NowPlaying np = NowPlaying.get();
        SpotifyApi.PlayerState real = np.state();
        boolean live = real != null && real.track() != null;
        SpotifyApi.PlayerState shown = live ? real
                : new SpotifyApi.PlayerState(true, 100, true, SAMPLE.name(), SAMPLE, 72_000, System.currentTimeMillis());
        g.pose().pushMatrix();
        g.pose().translate((this.width - NowPlayingHud.W) / 2f, 6);
        NowPlayingHud.drawCard(g, this.font, pal, shown, live ? np.progressNow() : 72_000, live && np.hasCover(), 0, 1f);
        g.pose().popMatrix();

        int left = left(), hx = hueX();

        // color square: each column fades from full brightness (top) to black (bottom)
        g.fill(left - 1, PICK_Y - 1, left + SQ_W + 1, PICK_Y + SQ_H + 1, 0xFF000000);
        for (int x = 0; x < SQ_W; x++) {
            int top = hsv(hue, x / (float) (SQ_W - 1), 1f);
            g.fillGradient(left + x, PICK_Y, left + x + 1, PICK_Y + SQ_H, top, 0xFF000000);
        }
        int mx = left + Math.round(sat * (SQ_W - 1)), my = PICK_Y + Math.round((1f - val) * (SQ_H - 1));
        ring(g, mx, my, val > 0.5f && sat < 0.4f ? 0xFF000000 : 0xFFFFFFFF);

        // hue bar
        g.fill(hx - 1, PICK_Y - 1, hx + HUE_W + 1, PICK_Y + SQ_H + 1, 0xFF000000);
        for (int y = 0; y < SQ_H; y++) g.fill(hx, PICK_Y + y, hx + HUE_W, PICK_Y + y + 1, hsv(y / (float) SQ_H, 1f, 1f));
        int hy = PICK_Y + Math.round(hue * (SQ_H - 1));
        g.fill(hx - 2, hy - 1, hx + HUE_W + 2, hy + 1, 0xFFFFFFFF);

        // swatch on a checkerboard so transparency shows, and labels
        int rx = hx + HUE_W + 10;
        int sy = PICK_Y + 24;
        for (int yy = 0; yy < 14; yy += 7)
            for (int xx = 0; xx < 28; xx += 7)
                g.fill(rx + xx, sy + yy, rx + xx + 7, sy + yy + 7, ((xx + yy) / 7) % 2 == 0 ? 0xFF9E9E9E : 0xFF6A6A6A);
        g.fill(rx, sy, rx + 28, sy + 14, pal.get(slot));
        g.drawString(this.font, "Cor: " + slot.label, rx + 34, sy + 3, 0xFFFFFFFF);
        g.drawString(this.font, "Arraste no quadrado e na barra para escolher a cor", left, PICK_Y + SQ_H + 6, 0xFFA0A0A0);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0) {
            int area = areaAt(event.x(), event.y());
            if (area != 0) {
                dragging = area;
                pick(event.x(), event.y());
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging != 0) {
            pick(event.x(), event.y());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = 0;
        return super.mouseReleased(event);
    }

    @Override
    public void onClose() {
        ClientConfig.get().save();
        close();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void close() {
        this.minecraft.setScreen(parent);
    }

    private int areaAt(double x, double y) {
        int left = left(), hx = hueX();
        if (y < PICK_Y - 2 || y > PICK_Y + SQ_H + 2) return 0;
        if (x >= left - 2 && x <= left + SQ_W + 2) return 1;
        if (x >= hx - 3 && x <= hx + HUE_W + 3) return 2;
        return 0;
    }

    private void pick(double x, double y) {
        float fy = clamp01((float) (y - PICK_Y) / (SQ_H - 1));
        if (dragging == 1) {
            sat = clamp01((float) (x - left()) / (SQ_W - 1));
            val = 1f - fy;
        } else {
            hue = Math.min(fy, 0.999f);
        }
        apply();
    }

    /** Writes the picked color (with the current opacity) into the palette. */
    private void apply() {
        int c = (alphaByte << 24) | (hsv(hue, sat, val) & 0xFFFFFF);
        pal.set(slot, c);
        syncing = true;
        hex.setValue(HudPalette.format(c));
        syncing = false;
    }

    private void loadSlot() {
        int c = pal.get(slot);
        readHsv(c);
        syncing = true;
        opacity.setAlpha(alphaByte);
        hex.setValue(HudPalette.format(c));
        syncing = false;
    }

    private void readHsv(int c) {
        alphaByte = c >>> 24;
        float r = ((c >> 16) & 0xFF) / 255f, gr = ((c >> 8) & 0xFF) / 255f, b = (c & 0xFF) / 255f;
        float max = Math.max(r, Math.max(gr, b)), min = Math.min(r, Math.min(gr, b)), d = max - min;
        val = max;
        sat = max == 0 ? 0 : d / max;
        if (d > 0) { // keep the previous hue for grays, so the bar doesn't jump
            float h;
            if (max == r) h = ((gr - b) / d) % 6f;
            else if (max == gr) h = (b - r) / d + 2f;
            else h = (r - gr) / d + 4f;
            h /= 6f;
            hue = h < 0 ? h + 1f : h;
        }
    }

    public static int hsv(float h, float s, float v) {
        float hh = (h % 1f) * 6f;
        int i = (int) Math.floor(hh);
        float f = hh - i, p = v * (1 - s), q = v * (1 - s * f), t = v * (1 - s * (1 - f));
        float r, g, b;
        switch (i) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return 0xFF000000 | (Math.round(r * 255) << 16) | (Math.round(g * 255) << 8) | Math.round(b * 255);
    }

    private static float clamp01(float f) {
        return Math.max(0f, Math.min(1f, f));
    }

    private static void ring(GuiGraphics g, int x, int y, int c) {
        g.fill(x - 2, y - 3, x + 3, y - 2, c);
        g.fill(x - 2, y + 2, x + 3, y + 3, c);
        g.fill(x - 3, y - 2, x - 2, y + 2, c);
        g.fill(x + 2, y - 2, x + 3, y + 2, c);
    }

    /** Opacity slider, 0-100%. */
    private final class Opacity extends AbstractSliderButton {
        Opacity(int x, int y, int w) {
            super(x, y, w, 20, Component.empty(), 1.0);
            updateMessage();
        }

        void setAlpha(int a) {
            this.value = a / 255.0;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal("Opacidade: " + Math.round(this.value * 100) + "%"));
        }

        @Override
        protected void applyValue() {
            if (syncing) return;
            alphaByte = (int) Math.round(this.value * 255);
            apply();
        }
    }
}

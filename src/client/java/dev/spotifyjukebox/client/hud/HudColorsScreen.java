package dev.spotifyjukebox.client.hud;

import dev.spotifyjukebox.client.spotify.ClientConfig;
import dev.spotifyjukebox.client.spotify.SpotifyApi;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Map;
import java.util.function.IntConsumer;

/**
 * Pick a ready-made theme, or tune each HUD color: red, green, blue and opacity, or paste a hex code.
 * A live preview of the card sits at the top.
 */
public class HudColorsScreen extends Screen {
    private static final SpotifyApi.Track SAMPLE = new SpotifyApi.Track("sample", "Nome da música", "Artista", 200_000, "");

    private final Screen parent;
    private final HudPalette original;
    private final HudPalette pal;
    private HudPalette.Slot slot = HudPalette.Slot.BG;
    private Channel red, green, blue, alpha;
    private EditBox hex;
    private boolean syncing;

    public HudColorsScreen(Screen parent) {
        super(Component.literal("Cores do HUD"));
        this.parent = parent;
        this.pal = ClientConfig.get().hudPalette;
        this.original = pal.copy();
    }

    @Override
    protected void init() {
        int cx = this.width / 2, left = cx - 155;

        // themes
        // buttons sized to their names, spread over the full row
        int y = 62, total = 0, n = HudPalette.PRESETS.size();
        for (String name : HudPalette.PRESETS.keySet()) total += this.font.width(name) + 8;
        float gap = Math.max(1f, (310f - total) / (n - 1));
        float px = left;
        for (Map.Entry<String, HudPalette> e : HudPalette.PRESETS.entrySet()) {
            HudPalette preset = e.getValue();
            int w = this.font.width(e.getKey()) + 8;
            addRenderableWidget(Button.builder(Component.literal(e.getKey()), b -> {
                pal.setFrom(preset.copy());
                syncFromColor();
            }).bounds(Math.round(px), y, w, 20).build());
            px += w + gap;
        }

        // which color
        HudPalette.Slot[] slots = HudPalette.Slot.values();
        for (int k = 0; k < slots.length; k++) {
            HudPalette.Slot s = slots[k];
            boolean firstRow = k < 4;
            int w = firstRow ? 75 : 101;
            int x = firstRow ? left + k * 78 : left + (k - 4) * 104;
            String label = (s == slot ? "> " : "") + s.label;
            addRenderableWidget(Button.builder(Component.literal(label), b -> {
                slot = s;
                rebuildWidgets();
            }).bounds(x, firstRow ? 88 : 110, w, 20).build());
        }

        // channels
        int c = pal.get(slot);
        red = addRenderableWidget(new Channel(left, 136, "Vermelho", (c >> 16) & 0xFF, v -> setChannel(16, v)));
        green = addRenderableWidget(new Channel(cx + 2, 136, "Verde", (c >> 8) & 0xFF, v -> setChannel(8, v)));
        blue = addRenderableWidget(new Channel(left, 158, "Azul", c & 0xFF, v -> setChannel(0, v)));
        alpha = addRenderableWidget(new Channel(cx + 2, 158, "Opacidade", (c >>> 24), v -> setChannel(24, v)));
        alpha.percent = true;
        alpha.refresh();

        hex = new EditBox(this.font, left + 90, 182, 80, 18, Component.literal("Hex"));
        hex.setMaxLength(9);
        hex.setValue(HudPalette.format(c));
        hex.setResponder(text -> {
            if (syncing) return;
            Integer v = HudPalette.tryParse(text);
            if (v != null) {
                pal.set(slot, v);
                syncSliders(v);
            }
        });
        addRenderableWidget(hex);

        // bottom
        int by = this.height - 26;
        addRenderableWidget(Button.builder(Component.literal("Padrão"), b -> {
            pal.setFrom(new HudPalette());
            syncFromColor();
        }).bounds(left, by, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancelar"), b -> {
            pal.setFrom(original);
            close();
        }).bounds(left + 105, by, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Salvar"), b -> {
            ClientConfig.get().save();
            close();
        }).bounds(left + 210, by, 100, 20).build());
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
        int px = (this.width - NowPlayingHud.W) / 2;
        g.pose().pushMatrix();
        g.pose().translate(px, 6);
        NowPlayingHud.drawCard(g, this.font, pal, shown, live ? np.progressNow() : 72_000, live && np.hasCover(), 0, 1f);
        g.pose().popMatrix();

        int left = this.width / 2 - 155;
        g.drawString(this.font, "Hex (#AARRGGBB):", left, 187, 0xFFA0A0A0);
        // swatch on a checkerboard so transparency is visible
        int sx = left + 176, sy = 182;
        for (int yy = 0; yy < 18; yy += 6)
            for (int xx = 0; xx < 30; xx += 6)
                g.fill(sx + xx, sy + yy, sx + xx + 6, sy + yy + 6, ((xx + yy) / 6) % 2 == 0 ? 0xFF9E9E9E : 0xFF6A6A6A);
        g.fill(sx, sy, sx + 30, sy + 18, pal.get(slot));
        g.drawString(this.font, slot.label, sx + 36, 187, 0xFFFFFFFF);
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

    private void setChannel(int shift, int v) {
        if (syncing) return;
        int c = pal.get(slot);
        c = (c & ~(0xFF << shift)) | ((v & 0xFF) << shift);
        pal.set(slot, c);
        syncing = true;
        hex.setValue(HudPalette.format(c));
        syncing = false;
    }

    private void syncFromColor() {
        int c = pal.get(slot);
        syncSliders(c);
        syncing = true;
        hex.setValue(HudPalette.format(c));
        syncing = false;
    }

    private void syncSliders(int c) {
        syncing = true;
        red.setChannel((c >> 16) & 0xFF);
        green.setChannel((c >> 8) & 0xFF);
        blue.setChannel(c & 0xFF);
        alpha.setChannel(c >>> 24);
        syncing = false;
    }

    /** A 0-255 slider (shown as % for opacity). */
    private static final class Channel extends AbstractSliderButton {
        private final String name;
        private final IntConsumer onChange;
        boolean percent;

        Channel(int x, int y, String name, int initial, IntConsumer onChange) {
            super(x, y, 153, 20, Component.empty(), initial / 255.0);
            this.name = name;
            this.onChange = onChange;
            updateMessage();
        }

        int channel() {
            return (int) Math.round(this.value * 255);
        }

        void setChannel(int v) {
            this.value = v / 255.0;
            updateMessage();
        }

        void refresh() {
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            String v = percent ? Math.round(this.value * 100) + "%" : String.valueOf(channel());
            setMessage(Component.literal(name + ": " + v));
        }

        @Override
        protected void applyValue() {
            onChange.accept(channel());
        }
    }
}

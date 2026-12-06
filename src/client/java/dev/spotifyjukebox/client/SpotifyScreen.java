package dev.spotifyjukebox.client;

import dev.spotifyjukebox.client.spotify.ClientConfig;
import dev.spotifyjukebox.client.spotify.SpotifyApi;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Control screen, opened with J. */
public class SpotifyScreen extends Screen {
    private static final int PAGE_SIZE = 5;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFFA0A0A0;
    private static final int GREEN = 0xFF1ED760;

    private static List<SpotifyApi.Playlist> playlists = new ArrayList<>();
    private static String nowPlaying = "";

    private final Screen parent;
    private final SpotifyApi api = SpotifyApi.get();
    private final PlaybackController controller = PlaybackController.get();
    private EditBox clientIdBox;
    private String typedId;
    private int page;
    private String status = "";

    public SpotifyScreen(Screen parent) {
        super(Component.literal("Spotify Jukebox"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        ClientConfig cfg = ClientConfig.get();
        int cx = this.width / 2;
        int y = 46;

        clientIdBox = new EditBox(this.font, cx - 155, y, 230, 20, Component.literal("Client ID"));
        clientIdBox.setMaxLength(64);
        clientIdBox.setValue(typedId != null ? typedId : cfg.clientId);
        clientIdBox.setResponder(v -> typedId = v);
        addRenderableWidget(clientIdBox);
        addRenderableWidget(Button.builder(Component.literal("Salvar ID"), b -> {
            cfg.clientId = clientIdBox.getValue().trim();
            cfg.save();
            status = "Client ID salvo.";
        }).bounds(cx + 80, y, 75, 20).build());

        y += 24;
        if (api.isLoggedIn()) {
            addRenderableWidget(Button.builder(Component.literal("Sair da conta"), b -> {
                api.logout();
                playlists = new ArrayList<>();
                nowPlaying = "";
                rebuildWidgets();
            }).bounds(cx - 155, y, 150, 20).build());
        } else {
            addRenderableWidget(Button.builder(Component.literal("Entrar no Spotify"), b -> login()).bounds(cx - 155, y, 150, 20).build());
        }
        String mode = cfg.mode == ClientConfig.Mode.JUKEBOX ? "Modo: Jukebox" : "Modo: Global";
        addRenderableWidget(Button.builder(Component.literal(mode), b -> {
            controller.toggleMode();
            rebuildWidgets();
        }).bounds(cx + 5, y, 82, 20).build());
        addRenderableWidget(Button.builder(Component.literal(cfg.hudEnabled ? "HUD: Sim" : "HUD: Não"), b -> {
            cfg.hudEnabled = !cfg.hudEnabled;
            cfg.save();
            rebuildWidgets();
        }).bounds(cx + 91, y, 64, 20).build());

        y += 24;
        addRenderableWidget(Button.builder(Component.literal("<< Voltar"), b -> { controller.previous(); refreshSoon(); })
                .bounds(cx - 155, y, 70, 20).build());
        addRenderableWidget(Button.builder(Component.literal(controller.isPlaying() ? "Pausar" : "Tocar"), b -> {
            controller.togglePlayPause();
            refreshSoon();
        }).bounds(cx - 80, y, 160, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Pular >>"), b -> { controller.next(); refreshSoon(); })
                .bounds(cx + 85, y, 70, 20).build());

        y += 24;
        addRenderableWidget(Button.builder(Component.literal("HUD: posição e tamanho"),
                b -> this.minecraft.setScreen(new dev.spotifyjukebox.client.hud.HudEditScreen(this)))
                .bounds(cx - 155, y, 153, 20).build());
        addRenderableWidget(Button.builder(Component.literal("HUD: cores"),
                b -> this.minecraft.setScreen(new dev.spotifyjukebox.client.hud.HudColorsScreen(this)))
                .bounds(cx + 2, y, 153, 20).build());

        y += 38;
        int pages = Math.max(1, (playlists.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        page = Math.min(page, pages - 1);
        for (int i = page * PAGE_SIZE; i < Math.min(playlists.size(), (page + 1) * PAGE_SIZE); i++) {
            SpotifyApi.Playlist p = playlists.get(i);
            boolean selected = p.uri().equals(cfg.selectedPlaylistUri);
            String label = (selected ? "> " : "") + shorten(p.name(), 40);
            addRenderableWidget(Button.builder(Component.literal(label), b -> {
                controller.playPlaylist(p.uri(), p.name());
                refreshSoon();
                rebuildWidgets();
            }).bounds(cx - 155, y, 310, 20).build());
            y += 22;
        }
        if (pages > 1) {
            addRenderableWidget(Button.builder(Component.literal("<"), b -> { page = Math.max(0, page - 1); rebuildWidgets(); })
                    .bounds(cx - 155, y, 40, 20).build());
            addRenderableWidget(Button.builder(Component.literal(">"), b -> { page = Math.min(pages - 1, page + 1); rebuildWidgets(); })
                    .bounds(cx + 115, y, 40, 20).build());
        }

        if (api.isLoggedIn() && playlists.isEmpty()) loadPlaylists();
        if (api.isLoggedIn()) refreshState();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int cx = this.width / 2;
        g.drawCenteredString(this.font, this.title, cx, 10, GREEN);
        String account = api.isLoggedIn() ? "Conectado ao Spotify" : "Não conectado";
        g.drawCenteredString(this.font, account + (nowPlaying.isEmpty() ? "" : "  |  " + shorten(nowPlaying, 45)), cx, 24, WHITE);
        g.drawString(this.font, "Client ID do seu app no Spotify for Developers:", cx - 155, 36, GRAY);
        g.drawString(this.font, "Suas playlists:", cx - 155, 46 + 24 + 24 + 24 + 26, GRAY);
        if (!status.isEmpty()) g.drawCenteredString(this.font, status, cx, this.height - 14, GRAY);
    }

    @Override
    public void onClose() {
        ClientConfig cfg = ClientConfig.get();
        String id = clientIdBox.getValue().trim();
        if (!id.equals(cfg.clientId)) {
            cfg.clientId = id;
            cfg.save();
        }
        this.minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void login() {
        ClientConfig cfg = ClientConfig.get();
        cfg.clientId = clientIdBox.getValue().trim();
        cfg.save();
        status = "Abrindo o navegador... faça login e volte pro jogo.";
        api.login(this::openInBrowser).whenComplete((v, e) -> this.minecraft.execute(() -> {
            if (e != null) {
                status = SpotifyApi.describe(e);
                PlaybackController.message(status);
            } else {
                status = "Pronto! Conectado ao Spotify.";
                PlaybackController.message(status);
                loadPlaylists();
            }
            if (this.minecraft.screen == this) rebuildWidgets();
        }));
    }

    private void openInBrowser(String url) {
        this.minecraft.execute(() -> {
            this.minecraft.keyboardHandler.setClipboard(url);
            boolean opened = false;
            try {
                net.minecraft.util.Util.getPlatform().openUri(URI.create(url));
                opened = true;
            } catch (Throwable ignored) {
            }
            Component link = Component.literal("[clique aqui para entrar no Spotify]")
                    .setStyle(Style.EMPTY.withColor(ChatFormatting.AQUA).withUnderlined(true)
                            .withClickEvent(new ClickEvent.OpenUrl(URI.create(url))));
            this.minecraft.gui.getChat().addMessage(Component.literal(opened
                    ? "[Spotify] Se o navegador não abriu, o link foi copiado (Ctrl+V) ou: "
                    : "[Spotify] Link copiado (Ctrl+V no navegador) ou: ").withStyle(ChatFormatting.GREEN).append(link));
        });
    }

    private void loadPlaylists() {
        api.playlists().whenComplete((list, e) -> this.minecraft.execute(() -> {
            if (e != null) {
                status = SpotifyApi.describe(e);
                return;
            }
            playlists = list;
            if (this.minecraft.screen == this) rebuildWidgets();
        }));
    }

    private void refreshState() {
        api.state().whenComplete((s, e) -> this.minecraft.execute(() -> {
            if (e != null) return;
            String np = s == null ? "" : s.title();
            if (!np.equals(nowPlaying)) {
                nowPlaying = np;
            }
        }));
    }

    private void refreshSoon() {
        CompletableFuture.delayedExecutor(800, TimeUnit.MILLISECONDS).execute(() -> this.minecraft.execute(() -> {
            refreshState();
            if (this.minecraft.screen == this) rebuildWidgets();
        }));
    }

    private static String shorten(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}

package dev.spotifyjukebox.gametest;

import dev.spotifyjukebox.ModItems;
import dev.spotifyjukebox.client.PlaybackController;
import dev.spotifyjukebox.client.SpotifyScreen;
import dev.spotifyjukebox.client.hud.HudColorsScreen;
import dev.spotifyjukebox.client.hud.HudEditScreen;
import dev.spotifyjukebox.client.hud.HudPalette;
import dev.spotifyjukebox.client.hud.NowPlaying;
import dev.spotifyjukebox.client.hud.NowPlayingHud;
import dev.spotifyjukebox.client.spotify.ClientConfig;
import dev.spotifyjukebox.client.spotify.SpotifyApi;
import java.awt.image.BufferedImage;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.concurrent.CompletableFuture;

public class SpotifyJukeboxClientGameTest implements FabricClientGameTest {
    private static final String LINK = "https://open.spotify.com/intl-pt/track/4uLU6hMCjMI75M1A2tKUQC?si=test";
    private static final String URI = "spotify:track:4uLU6hMCjMI75M1A2tKUQC";

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext sp = context.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();

            // 1. command records the link on the held disc
            sp.getServer().runCommand("give @p spotify_jukebox:spotify_disc");
            context.waitTicks(5);
            sp.getServer().runCommand("execute as @p run spotify disco " + LINK);
            context.waitTicks(5);
            String held = sp.getServer().computeOnServer(server ->
                    ModItems.uriOf(server.getPlayerList().getPlayers().get(0).getMainHandItem()));
            check(URI.equals(held), "disc should hold " + URI + " but holds '" + held + "'");

            // 2. invalid link keeps the disc unchanged
            sp.getServer().runCommand("execute as @p run spotify disco hello");
            context.waitTicks(2);
            String still = sp.getServer().computeOnServer(server ->
                    ModItems.uriOf(server.getPlayerList().getPlayers().get(0).getMainHandItem()));
            check(URI.equals(still), "invalid link must not change the disc");

            // 3. disc goes into a jukebox, the client sees our song start
            BlockPos pos = sp.getServer().computeOnServer(server ->
                    server.getPlayerList().getPlayers().get(0).blockPosition().offset(2, 0, 0));
            String at = pos.getX() + " " + pos.getY() + " " + pos.getZ();
            sp.getServer().runCommand("setblock " + at + " minecraft:jukebox");
            context.waitTicks(2);
            sp.getServer().runCommand("item replace block " + at + " container.0 from entity @p weapon.mainhand");
            context.waitTicks(20);
            BlockPos seen = PlaybackController.get().lastSpotifyJukeboxEvent();
            check(pos.equals(seen), "client should see Spotify disc start at " + pos + " but saw " + seen);

            // 4. the client can read the link from the disc inside the jukebox
            CompletableFuture<String> read = context.computeOnClient(client -> PlaybackController.readDiscUri(pos, Level.OVERWORLD));
            context.waitTicks(10);
            check(read.isDone(), "reading the disc should finish within 10 ticks");
            String inJukebox = read.getNow("");
            check(URI.equals(inJukebox), "jukebox disc should hold " + URI + " but holds '" + inJukebox + "'");
            // look at the jukebox from 3 blocks away
            sp.getServer().runCommand("tp @p " + (pos.getX() - 2.5) + " " + pos.getY() + " " + (pos.getZ() + 0.5)
                    + " facing " + (pos.getX() + 0.5) + " " + (pos.getY() + 0.5) + " " + (pos.getZ() + 0.5));
            context.waitTicks(20);
            context.takeScreenshot("spotify_jukebox_world");

            // 5. now-playing HUD with sample data (no Spotify account in CI)
            SpotifyApi.Track track = new SpotifyApi.Track("demo", "Noite Roxa no Nether (Lo-fi Remix Estendido)",
                    "Os Endermen, Creeper Lo-fi", 214_000, "");
            SpotifyApi.PlayerState fake = new SpotifyApi.PlayerState(true, 80, true, track.name(), track, 83_000, System.currentTimeMillis());
            BufferedImage cover = sampleCover();
            context.runOnClient(client -> NowPlaying.get().showForTest(client, fake, cover));
            context.waitTicks(30);
            context.takeScreenshot("spotify_hud");
            context.waitTicks(60);
            context.takeScreenshot("spotify_hud_scrolling");

            // HUD editor, then a bigger HUD on the left side
            context.setScreen(() -> new HudEditScreen(null));
            context.waitTicks(10);
            context.takeScreenshot("spotify_hud_editor");
            context.setScreen(() -> null);
            context.runOnClient(client -> {
                ClientConfig cfg = ClientConfig.get();
                cfg.hudScale = 1.5f;
                cfg.hudX = 0f;
                cfg.hudY = 0.3f;
            });
            context.waitTicks(20);
            context.takeScreenshot("spotify_hud_big_left");
            int[] p = NowPlayingHud.place(480, 270, 1.5f, 0f, 0.3f);
            float[] back = NowPlayingHud.fractions(480, 270, 1.5f, p[0], p[1]);
            check(Math.abs(back[0]) < 0.01f && Math.abs(back[1] - 0.3f) < 0.01f, "position must round-trip");
            context.runOnClient(client -> {
                ClientConfig cfg = ClientConfig.get();
                cfg.hudScale = 1f;
                cfg.hudX = 1f;
                cfg.hudY = 0f;
            });

            // colors: editor screen, then two themes in the world
            context.setScreen(() -> new HudColorsScreen(null));
            context.waitTicks(10);
            check(HudColorsScreen.hsv(0f, 1f, 1f) == 0xFFFF0000 && HudColorsScreen.hsv(1f / 3f, 1f, 1f) == 0xFF00FF00
                    && HudColorsScreen.hsv(0.5f, 0f, 0.5f) == 0xFF808080, "hsv conversion");
            context.takeScreenshot("spotify_hud_colors");
            context.setScreen(() -> null);
            context.runOnClient(client -> ClientConfig.get().hudPalette.setFrom(HudPalette.PRESETS.get("Azul").copy()));
            context.waitTicks(5);
            context.takeScreenshot("spotify_hud_theme_blue");
            context.runOnClient(client -> {
                HudPalette p2 = HudPalette.PRESETS.get("Rosa").copy();
                p2.set(HudPalette.Slot.BG, 0x59240B1A); // 35% opaque background
                ClientConfig.get().hudPalette.setFrom(p2);
            });
            context.waitTicks(5);
            context.takeScreenshot("spotify_hud_theme_pink_transparent");
            check(HudPalette.tryParse("#80FF0000") == 0x80FF0000 && HudPalette.tryParse("00FF00") == 0xFF00FF00
                    && HudPalette.tryParse("zz") == null, "hex parsing");
            context.runOnClient(client -> ClientConfig.get().hudPalette.setFrom(new HudPalette()));

            // 6. control screen opens and renders
            context.setScreen(() -> new SpotifyScreen(null));
            context.waitTicks(10);
            context.takeScreenshot("spotify_jukebox_screen");
            context.setScreen(() -> null);

            // 8. browser login: setup page, invalid ID rejected, valid ID goes to Spotify
            SpotifyApi.get().login(url -> { });
            java.net.http.HttpClient http = java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.NEVER).build();
            try {
                var home = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:25588/")).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
                check(home.statusCode() == 200 && home.body().contains("Client ID"), "setup page should open");
                var bad = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:25588/start?client_id=x")).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
                check(bad.statusCode() == 200 && bad.body().contains("class=err"), "short ID should be rejected");
                var good = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:25588/start?client_id=0123456789abcdef0123456789abcdef")).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
                String loc = good.headers().firstValue("Location").orElse("");
                check(good.statusCode() == 302 && loc.startsWith("https://accounts.spotify.com/authorize?") && loc.contains("code_challenge="), "valid ID should go to Spotify login: " + loc);
            } catch (java.io.IOException | InterruptedException e) {
                throw new AssertionError("login server not reachable", e);
            }

            // 7. removing the disc stops it
            sp.getServer().runCommand("setblock " + at + " minecraft:air");
            context.waitTicks(10);
            check(!PlaybackController.get().jukeboxActive(), "jukebox should be inactive after removal");
        }
    }

    /** A purple abstract "album cover" drawn in code. */
    private static BufferedImage sampleCover() {
        BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                double d = Math.hypot(x - 40, y - 22) / 64.0;
                int r = (int) (120 + 110 * (1 - d)) & 0xFF, gg = (int) (40 + 30 * (1 - d)), b = (int) (170 + 80 * (1 - d)) & 0xFF;
                if (Math.hypot(x - 22, y - 42) < 11) { r = 250; gg = 200; b = 255; }
                img.setRGB(x, y, (Math.min(255, r) << 16) | (Math.min(255, gg) << 8) | Math.min(255, b));
            }
        }
        return img;
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}

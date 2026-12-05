package dev.spotifyjukebox.gametest;

import dev.spotifyjukebox.ModItems;
import dev.spotifyjukebox.client.PlaybackController;
import dev.spotifyjukebox.client.SpotifyScreen;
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
            context.takeScreenshot("spotify_jukebox_world");

            // 5. control screen opens and renders
            context.setScreen(() -> new SpotifyScreen(null));
            context.waitTicks(10);
            context.takeScreenshot("spotify_jukebox_screen");
            context.setScreen(() -> null);

            // 6. removing the disc stops it
            sp.getServer().runCommand("setblock " + at + " minecraft:air");
            context.waitTicks(10);
            check(!PlaybackController.get().jukeboxActive(), "jukebox should be inactive after removal");
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}

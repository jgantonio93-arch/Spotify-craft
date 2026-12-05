package dev.spotifyjukebox;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;

public final class ModItems {
    public static final String URI_KEY = "spotify_uri";

    /** Silent, very long jukebox song (data/spotify_jukebox/jukebox_song/spotify.json). */
    public static final ResourceKey<JukeboxSong> SPOTIFY_SONG =
            ResourceKey.create(Registries.JUKEBOX_SONG, id("spotify"));

    public static final ResourceKey<Item> SPOTIFY_DISC_KEY = ResourceKey.create(Registries.ITEM, id("spotify_disc"));

    public static final Item SPOTIFY_DISC = Registry.register(BuiltInRegistries.ITEM, SPOTIFY_DISC_KEY,
            new Item(new Item.Properties().setId(SPOTIFY_DISC_KEY).stacksTo(1).rarity(Rarity.RARE).jukeboxPlayable(SPOTIFY_SONG)));

    private ModItems() {}

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(SpotifyJukebox.MOD_ID, path);
    }

    /** The spotify: URI recorded on a disc, or "" when none. */
    public static String uriOf(ItemStack stack) {
        if (stack == null || !stack.is(SPOTIFY_DISC)) return "";
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? "" : data.copyTag().getStringOr(URI_KEY, "");
    }

    static void init() {
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(entries -> entries.accept(SPOTIFY_DISC));
    }
}

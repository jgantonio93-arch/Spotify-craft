package dev.spotifyjukebox;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.spotifyjukebox.core.SpotifyLink;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;
import java.util.Optional;

/** /spotify disco <link> records a Spotify link on the disc in the main hand. /spotify disco limpar clears it. */
public final class SpotifyCommand {
    private SpotifyCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("spotify")
                .then(Commands.literal("disco")
                        .then(Commands.literal("limpar").executes(SpotifyCommand::clear))
                        .then(Commands.argument("link", StringArgumentType.greedyString()).executes(SpotifyCommand::record))));
    }

    private static ItemStack heldDisc(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ItemStack stack = player.getMainHandItem();
        return stack.is(ModItems.SPOTIFY_DISC) ? stack : null;
    }

    private static int record(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ItemStack stack = heldDisc(ctx);
        if (stack == null) {
            ctx.getSource().sendFailure(Component.translatable("commands.spotify_jukebox.not_holding"));
            return 0;
        }
        Optional<String> uri = SpotifyLink.toUri(StringArgumentType.getString(ctx, "link"));
        if (uri.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatable("commands.spotify_jukebox.bad_link"));
            return 0;
        }
        CompoundTag tag = new CompoundTag();
        tag.putString(ModItems.URI_KEY, uri.get());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal(uri.get()))));
        ctx.getSource().sendSuccess(() -> Component.translatable("commands.spotify_jukebox.saved", uri.get()), false);
        return 1;
    }

    private static int clear(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ItemStack stack = heldDisc(ctx);
        if (stack == null) {
            ctx.getSource().sendFailure(Component.translatable("commands.spotify_jukebox.not_holding"));
            return 0;
        }
        stack.remove(DataComponents.CUSTOM_DATA);
        stack.remove(DataComponents.LORE);
        ctx.getSource().sendSuccess(() -> Component.translatable("commands.spotify_jukebox.cleared"), false);
        return 1;
    }
}

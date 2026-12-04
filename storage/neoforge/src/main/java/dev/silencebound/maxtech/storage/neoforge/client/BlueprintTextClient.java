package dev.silencebound.maxtech.storage.neoforge.client;

import com.mojang.brigadier.context.CommandContext;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.tool.setup.BlueprintText;
import dev.silencebound.maxtech.storage.tool.setup.SetupBlueprint;
import dev.silencebound.maxtech.storage.tool.setup.SetupContent;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/**
 * The client commands that move a blueprint through the system clipboard: {@code /mtblueprint export} writes the group
 * on the blueprint in the main hand as a text ({@link BlueprintText#write}) and copies it; {@code /mtblueprint
 * import} sends the clipboard's text to the server, which checks it and loads it onto the blueprint in the main hand.
 * The clipboard lives on the client, so these are client commands. Client thread.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID, value = Dist.CLIENT)
final class BlueprintTextClient {
    private BlueprintTextClient() {
    }

    @SubscribeEvent
    static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher()
                .register(Commands.literal("mtblueprint")
                        .then(Commands.literal("export").executes(BlueprintTextClient::export))
                        .then(Commands.literal("import").executes(BlueprintTextClient::load)));
    }

    private static int export(CommandContext<CommandSourceStack> context) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return 0;
        }
        SetupBlueprint held = player.getMainHandItem().get(SetupContent.BLUEPRINT.get());
        if (held == null) {
            player.displayClientMessage(Component.translatable(BlueprintText.NOTHING_KEY), false);
            return 0;
        }
        Optional<String> text = BlueprintText.write(held, player.registryAccess());
        if (text.isEmpty()) {
            player.displayClientMessage(
                    Component.translatable(BlueprintText.TOO_LONG_KEY, "?", BlueprintText.MAX_LENGTH), false);
            return 0;
        }
        Minecraft.getInstance().keyboardHandler.setClipboard(text.get());
        player.displayClientMessage(Component.translatable(BlueprintText.EXPORTED_KEY, text.get().length()), false);
        return 1;
    }

    private static int load(CommandContext<CommandSourceStack> context) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return 0;
        }
        String text = Minecraft.getInstance().keyboardHandler.getClipboard();
        if (text.length() > BlueprintText.MAX_LENGTH) {
            player.displayClientMessage(
                    Component.translatable(BlueprintText.TOO_LONG_KEY, text.length(), BlueprintText.MAX_LENGTH), false);
            return 0;
        }
        int bytes = text.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > BlueprintText.MAX_BYTES) {
            player.displayClientMessage(
                    Component.translatable(BlueprintText.TOO_MANY_BYTES_KEY, bytes, BlueprintText.MAX_BYTES), false);
            return 0;
        }
        Platform.get().network().sendToServer(new BlueprintText.Import(text));
        return 1;
    }
}

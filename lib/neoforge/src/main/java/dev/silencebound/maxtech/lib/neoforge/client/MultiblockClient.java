package dev.silencebound.maxtech.lib.neoforge.client;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockPreviews;
import dev.silencebound.maxtech.lib.api.multiblock.Need;
import dev.silencebound.maxtech.lib.client.ghost.GhostBlocks;
import dev.silencebound.maxtech.lib.client.ghost.GhostSet;
import dev.silencebound.maxtech.lib.multiblock.PreviewService;
import it.unimi.dsi.fastutil.longs.LongList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

/**
 * The client side of Lib's multiblocks: the connected-texture model's loader ({@link ConnectedModel}), and the preview
 * of {@link MultiblockPreviews}. While the player holds a member block of a registered type it asks the server every
 * {@link MultiblockPreviews#REQUEST_TICKS} ticks and shows the answer through {@link GhostBlocks}: the members outlined
 * (red in a conflict), the growth cells as translucent cubes, green when one more block helps and amber when it would
 * add nothing. The ghosts are built only when a new answer arrives; when the lines change the first one is shown in the
 * action bar. Without such a block held the tick reads the two held stacks and does nothing else. Client thread.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
final class MultiblockClient {
    static final ResourceLocation CHANNEL = MaxtechLib.id("multiblock_preview");
    /** The members, as the locate outlines. */
    private static final int MEMBER_COLOUR = 0xFF40E0FF;
    /** Storage's default status colours: good, warning and bad. */
    private static final int GOOD = 0x6CC48A;
    private static final int WARN = 0xE0A84C;
    private static final int BAD = 0xFFE0675C;
    /** The alpha of the growth cubes' faces. */
    private static final int FACE_ALPHA = 0x48000000;
    private static boolean holding;
    private static int countdown;
    private static int shownCount = -1;
    private static List<Need> lastNeeds = List.of();

    private MultiblockClient() {
    }

    @SubscribeEvent
    static void registerLoaders(ModelEvent.RegisterGeometryLoaders event) {
        event.register(ConnectedModel.LOADER_ID, ConnectedModel.Unbaked.LOADER);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || !holdsMemberBlock(player)) {
            if (holding) {
                stop();
            }
            return;
        }
        holding = true;
        if (--countdown <= 0) {
            countdown = MultiblockPreviews.REQUEST_TICKS;
            PreviewService.request();
        }
        if (PreviewService.receivedCount() != shownCount) {
            shownCount = PreviewService.receivedCount();
            show(minecraft, PreviewService.received());
        }
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        stop();
    }

    private static void stop() {
        holding = false;
        countdown = 0;
        PreviewService.forget();
        shownCount = PreviewService.receivedCount();
        lastNeeds = List.of();
        GhostBlocks.client().clear(CHANNEL);
    }

    private static boolean holdsMemberBlock(LocalPlayer player) {
        return !MultiblockPreviews.entries().isEmpty() && (PreviewService.isMemberBlock(player.getMainHandItem())
                || PreviewService.isMemberBlock(player.getOffhandItem()));
    }

    private static void show(Minecraft minecraft, PreviewService.Preview preview) {
        if (preview.isNone()) {
            GhostBlocks.client().clear(CHANNEL);
            lastNeeds = List.of();
            return;
        }
        GhostSet.Builder builder = GhostSet.builder();
        int memberColour = preview.conflict() ? BAD : MEMBER_COLOUR;
        LongList members = preview.members();
        for (int i = 0; i < members.size(); i++) {
            builder.add(members.getLong(i), memberColour, GhostSet.Style.OUTLINE);
        }
        int growthColour = (preview.helps() ? GOOD : WARN) | FACE_ALPHA;
        LongList growth = preview.growth();
        for (int i = 0; i < growth.size(); i++) {
            builder.add(growth.getLong(i), growthColour, GhostSet.Style.FILLED);
        }
        GhostBlocks.client().show(CHANNEL, builder.build());
        if (!preview.needs().equals(lastNeeds)) {
            lastNeeds = preview.needs();
            if (!lastNeeds.isEmpty()) {
                minecraft.gui.setOverlayMessage(lastNeeds.get(0).text(), false);
            }
        }
    }
}

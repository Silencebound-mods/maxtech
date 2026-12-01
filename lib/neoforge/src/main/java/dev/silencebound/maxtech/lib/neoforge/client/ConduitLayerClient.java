package dev.silencebound.maxtech.lib.neoforge.client;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.client.ghost.GhostBlocks;
import dev.silencebound.maxtech.lib.tool.layer.ConduitLayerContent;
import dev.silencebound.maxtech.lib.tool.layer.ConduitLayerItem;
import dev.silencebound.maxtech.lib.tool.layer.LayerGhosts;
import dev.silencebound.maxtech.lib.tool.layer.LayerPlan;
import dev.silencebound.maxtech.lib.tool.layer.LayerSettings;
import net.minecraft.world.item.Item;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * The cable layer's preview: while the player holds a layer with a pending run, its plan from the client's world as
 * ghosts (Lib's {@link GhostBlocks}), from the same planner the server lays with. The plan is worked out again when the
 * layer's ends or settings change and, while a run is possible, once a second, so blocks placed or broken meanwhile
 * show; a run that found no way is not searched again until something on the layer changes, since a failed search is
 * the expensive one. Nothing runs while no layer with a pending run is held. Client thread.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
final class ConduitLayerClient {
    private static final ResourceLocation CHANNEL = MaxtechLib.id("conduit_layer");
    private static final int REFRESH_TICKS = 20;
    private static @Nullable Key shownFor;
    private static boolean shownOk;
    private static int age;

    private ConduitLayerClient() {
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ItemStack layer = player == null ? ItemStack.EMPTY : held(player);
        GlobalPos start = layer.get(ConduitLayerContent.START.get());
        if (player == null || start == null || !start.dimension().equals(player.level().dimension())) {
            if (shownFor != null) {
                GhostBlocks.client().clear(CHANNEL);
                shownFor = null;
            }
            return;
        }
        GlobalPos end = layer.get(ConduitLayerContent.END.get());
        Key key = new Key(start, end, ConduitLayerItem.settings(layer), ConduitLayerItem.conduit(layer));
        if (key.equals(shownFor) && (!shownOk || ++age < REFRESH_TICKS)) {
            return;
        }
        shownFor = key;
        age = 0;
        if (end == null) {
            shownOk = false;
            GhostBlocks.client().show(CHANNEL, LayerGhosts.start(start.pos()));
            return;
        }
        LayerPlan plan = ConduitLayerItem.plan(player.level(), layer, start.pos(), end.pos());
        shownOk = plan.ok();
        GhostBlocks.client().show(CHANNEL, LayerGhosts.of(plan));
    }

    private static ItemStack held(LocalPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof ConduitLayerItem) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /** What the shown plan was worked out from. */
    private record Key(GlobalPos start, @Nullable GlobalPos end, LayerSettings settings, @Nullable Item conduit) {
    }
}

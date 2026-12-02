package dev.silencebound.maxtech.storage.crafting.record;

import dev.silencebound.maxtech.storage.cable.StorageCableBlock;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceDevice;
import dev.silencebound.maxtech.storage.iface.InterfacePart;
import dev.silencebound.maxtech.storage.network.NetworkAccess;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * The recipe recorder (batch D decision 6): used on an interface, block or part, it starts a recording there as the
 * interface's Record button does, or stops the player's recording on that interface. Players who may not configure the
 * interface are refused. Holds nothing itself; the draft is kept per player ({@link Recordings}).
 */
public final class RecipeRecorderItem extends Item {
    public RecipeRecorderItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    // PLATFORM-LEAK: NeoForge's IItemExtension hook; it runs before the interface's own use, which would open its
    // screen.
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        BlockPos pos = context.getClickedPos();
        InterfaceDevice device = interfaceAt(context.getLevel(), pos,
                new BlockHitResult(context.getClickLocation(), context.getClickedFace(), pos, context.isInside()));
        if (device == null) {
            return InteractionResult.PASS;
        }
        if (context.getPlayer() instanceof ServerPlayer player) {
            use(player, device);
        }
        return InteractionResult.SUCCESS;
    }

    /** Starts or stops {@code player}'s recording on {@code device}. */
    public static void use(ServerPlayer player, InterfaceDevice device) {
        if (!NetworkAccess.canConfigure(player, device.craft().device())) {
            Recordings.tell(player, Component.translatable(RecordContent.DENIED_KEY), true);
            return;
        }
        if (Recordings.recordingOn(player.getUUID(), device.craft())) {
            Recordings.stop(player);
        } else {
            Recordings.start(player, device.craft());
        }
    }

    private static @Nullable InterfaceDevice interfaceAt(BlockGetter level, BlockPos pos, BlockHitResult hit) {
        if (level.getBlockEntity(pos) instanceof InterfaceBlockEntity entity) {
            return entity;
        }
        return StorageCableBlock.partAt(level, pos, hit) instanceof InterfacePart part ? part : null;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        lines.add(Component.translatable(RecordContent.DESCRIPTION_KEY).withStyle(ChatFormatting.GRAY));
    }
}

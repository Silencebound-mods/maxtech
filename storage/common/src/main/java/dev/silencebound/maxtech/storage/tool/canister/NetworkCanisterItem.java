package dev.silencebound.maxtech.storage.tool.canister;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.terminal.ResourceDescriptions;
import dev.silencebound.maxtech.storage.tool.uplink.PocketUplinkItem;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * The network canister: a handheld tank in three tiers, with one slot, or two or four with slot upgrades, each slot for
 * one resource of any kind but items ({@link CanisterContents}). Sneak-use on a storage controller binds it, as the
 * pocket uplink. On a block with a handler of a kind it holds (a tank, a machine), use empties the active slot into it,
 * or fills the slot from it when the slot is empty or the block takes nothing; sneak-use always fills from it. Use
 * elsewhere picks up a fluid source (as an empty bucket) or places a bucket of the slot's fluid (as a full one), and
 * when neither applies fills the slot from the network; sneak-use elsewhere empties the slot into the network, and on
 * an empty slot frees it for another resource. Sneak and scroll picks the active slot ({@link CanisterSelect}). All
 * moves: {@link CanisterMoves}.
 */
public final class NetworkCanisterItem extends Item {
    /** Bar colour: Storage's cyan accent. */
    private static final int BAR_COLOUR = 0x56C4DD;

    private final int tier;

    public NetworkCanisterItem(Properties properties, int tier) {
        super(properties.stacksTo(1));
        this.tier = tier;
    }

    /** {@code stack}'s contents; one free slot for a new canister. */
    public static CanisterContents contents(ItemStack stack) {
        return stack.getOrDefault(CanisterContent.CONTENTS.get(), CanisterContents.EMPTY);
    }

    /** The tier, 1 to 3. */
    public int tier() {
        return tier;
    }

    /** Buckets per slot of this tier, from config; 0 while no server config is loaded (a client's tooltip). */
    public long bucketsPerSlot() {
        return StorageServerConfig.loadedOr(() -> switch (tier) {
            case 1 -> StorageServerConfig.CANISTER_TIER_1_BUCKETS.getAsInt();
            case 2 -> StorageServerConfig.CANISTER_TIER_2_BUCKETS.getAsInt();
            default -> StorageServerConfig.CANISTER_TIER_3_BUCKETS.getAsInt();
        }, 0);
    }

    /**
     * Sneak-use on a controller binds. Everything else runs in {@link #use} on the server, because only the server sees
     * a block's handlers, and a client answer here would decide whether the use packet follows.
     */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.isSecondaryUseActive()
                || !(context.getLevel().getBlockEntity(context.getClickedPos()) instanceof ControllerBlockEntity)) {
            return InteractionResult.PASS;
        }
        PocketUplinkItem.bind(context);
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide());
    }

    /**
     * A handler, pickup, placing or the network; see the class comment. With a slot upgrade in the other hand the use
     * applies it instead: a canister in the main hand would otherwise take every use and the upgrade never run.
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        ItemStack other = player.getItemInHand(
                hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (other.getItem() instanceof CanisterSlotUpgradeItem) {
            if (player instanceof ServerPlayer server) {
                CanisterSlotUpgradeItem.apply(server, other, stack);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }
        if (player instanceof ServerPlayer server && level instanceof ServerLevel serverLevel) {
            act(server, serverLevel, stack);
        }
        return InteractionResultHolder.consume(stack);
    }

    /** One use of {@code stack} by {@code player}; see the class comment for the order. */
    public static void act(ServerPlayer player, ServerLevel level, ItemStack stack) {
        boolean sneaking = player.isSecondaryUseActive();
        BlockHitResult source = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (!sneaking && source.getType() == HitResult.Type.BLOCK && CanisterMoves.pickUp(player, stack, source) > 0) {
            return;
        }
        BlockHitResult solid = getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE);
        if (solid.getType() == HitResult.Type.BLOCK && level.mayInteract(player, solid.getBlockPos())
                && CanisterMoves.hasStorage(level, solid.getBlockPos(), solid.getDirection())) {
            // A block with a handler never gets the slot's fluid placed beside it, even when nothing moved.
            if (sneaking
                    || CanisterMoves.emptyIntoBlock(level, solid.getBlockPos(), solid.getDirection(), stack) <= 0) {
                CanisterMoves.fillFromBlock(level, solid.getBlockPos(), solid.getDirection(), stack);
            }
            return;
        }
        if (sneaking) {
            if (CanisterMoves.emptyIntoNetwork(player, stack) <= 0) {
                clearIfEmpty(player, stack);
            }
            return;
        }
        if (solid.getType() != HitResult.Type.BLOCK || CanisterMoves.place(player, stack, solid) <= 0) {
            CanisterMoves.fillFromNetwork(player, stack);
        }
    }

    /** Frees the active slot when it is empty but kept for a resource, and tells the player. */
    static void clearIfEmpty(ServerPlayer player, ItemStack stack) {
        CanisterContents contents = contents(stack);
        CanisterContents.Slot slot = contents.activeSlot();
        if (slot.key() != null && slot.amount() <= 0) {
            stack.set(CanisterContent.CONTENTS.get(), contents.with(contents.active(), CanisterContents.Slot.EMPTY));
            PocketUplinkItem.tell(player, Component.translatable(CanisterContent.CLEARED_KEY, contents.active() + 1));
        }
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return contents(stack).activeSlot().amount() > 0;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        CanisterContents.Slot slot = contents(stack).activeSlot();
        StoredKey<?> key = slot.key();
        long capacity = key == null ? 0 : CanisterMoves.capacity(stack, key.type());
        if (capacity <= 0) {
            return slot.amount() > 0 ? MAX_BAR_WIDTH : 0;
        }
        return (int) Math.clamp(Math.round(MAX_BAR_WIDTH * (double) slot.amount() / capacity), 0, MAX_BAR_WIDTH);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return BAR_COLOUR;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> portLines, TooltipFlag flag) {
        Consumer<Component> lines = portLines::add;
        super.appendHoverText(stack, context, portLines, flag);
        PocketUplinkItem.appendLink(stack, lines);
        long buckets = bucketsPerSlot();
        if (buckets > 0) {
            lines.accept(Component.translatable(CanisterContent.CAPACITY_KEY, buckets).withStyle(ChatFormatting.GRAY));
        }
        CanisterContents contents = contents(stack);
        for (int i = 0; i < contents.slots().size(); i++) {
            CanisterContents.Slot slot = contents.slots().get(i);
            boolean active = i == contents.active();
            lines.accept(
                    Component
                            .translatable(active ? CanisterContent.SLOT_ACTIVE_KEY : CanisterContent.SLOT_KEY, i + 1,
                                    describe(stack, slot))
                            .withStyle(active ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        }
        if (contents.slots().size() > 1) {
            lines.accept(Component.translatable(CanisterContent.SCROLL_HINT_KEY).withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /** "Water 12,000 / 16,000 mB", "Water 0 mB (kept)" or "Free". */
    static Component describe(ItemStack stack, CanisterContents.Slot slot) {
        StoredKey<?> key = slot.key();
        if (key == null) {
            return Component.translatable(CanisterContent.FREE_KEY);
        }
        long capacity = CanisterMoves.capacity(stack, key.type());
        String amount = String.format(Locale.ROOT, "%,d", slot.amount());
        return capacity > 0
                ? Component.translatable(CanisterContent.AMOUNT_KEY, name(key), amount,
                        key.type().unit().format(capacity))
                : Component.translatable(CanisterContent.AMOUNT_ONLY_KEY, name(key),
                        key.type().unit().format(slot.amount()));
    }

    /** A fluid by its fluid type's name, every other kind as the terminal names it. */
    static Component name(StoredKey<?> key) {
        @Nullable
        Object inner = key.key();
        if (inner instanceof FluidKey fluid) {
            return fluid.fluid().getFluidType().getDescription();
        }
        return ResourceDescriptions.name(key);
    }
}

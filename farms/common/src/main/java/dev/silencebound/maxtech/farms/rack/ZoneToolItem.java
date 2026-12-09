package dev.silencebound.maxtech.farms.rack;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * The zone tool (FM5 item 3d, mockup C3): paints soil rack plots into zones in the world. Sneak-use on a rack
 * controller binds it to that rack; sneak-use anywhere else steps through the rack's zones and then the eraser; plain
 * use on a tray puts it in the chosen zone, or takes it out when it is in that zone already, and holding use sweeps
 * across more trays, each touched once, painting or erasing as the first one decided. Everything goes through the
 * controller's zone api on the server: a plot outside the bound rack, a tool of another dimension or a plot out of
 * reach is refused. The binding is the stack's {@link ZoneToolBinding}. Server logic on the server thread only.
 */
public class ZoneToolItem extends Item {
    public static final String UNBOUND_KEY = "message.maxtech_farms.zone_tool.unbound";
    public static final String BOUND_KEY = "message.maxtech_farms.zone_tool.bound";
    public static final String ZONE_KEY = "message.maxtech_farms.zone_tool.zone";
    public static final String ERASER_KEY = "message.maxtech_farms.zone_tool.eraser";
    public static final String NO_ZONES_KEY = "message.maxtech_farms.zone_tool.no_zones";
    public static final String GONE_KEY = "message.maxtech_farms.zone_tool.gone";
    public static final String FAR_KEY = "message.maxtech_farms.zone_tool.far";
    public static final String OTHER_RACK_KEY = "message.maxtech_farms.zone_tool.other_rack";
    public static final String LOST_KEY = "message.maxtech_farms.zone_tool.lost";
    private static final String TIP = "tooltip.maxtech_farms.zone_tool.";
    /** Long enough to hold the use for good. */
    private static final int HOLD_TICKS = 72000;

    /** How a plot touched by the tool came out. */
    public enum Result {
        /** The plot is in the chosen zone now. */
        PAINTED,
        /** The plot is out of its zone now. */
        ERASED,
        /** Nothing to do: already so, or already touched in this sweep. */
        UNCHANGED,
        /** The tool is bound to no rack. */
        UNBOUND,
        /** The bound rack is gone, unloaded or in another dimension. */
        LOST,
        /** The chosen zone no longer exists. */
        NO_ZONE,
        /** The plot is out of the player's reach. */
        TOO_FAR,
        /** The plot is not one of the bound rack's. */
        OTHER_RACK
    }

    /** One hold of use: which plots it touched and whether it paints or erases, decided by the first plot. */
    public static final class Sweep {
        private final LongOpenHashSet touched = new LongOpenHashSet();
        private @Nullable Boolean erasing;
        private boolean refused;
    }

    /**
     * The sweep of each player holding the tool; weak, and dropped on logout and dimension change ({@link #forget}), so
     * a sweep a death or a disconnect left behind does not go on.
     */
    private static final Map<Player, Sweep> SWEEPS = new WeakHashMap<>();

    public ZoneToolItem(Properties properties) {
        super(properties);
    }

    // ---- the stack

    /** What {@code tool} is bound to, or null for none. */
    public static @Nullable ZoneToolBinding binding(ItemStack tool) {
        return tool.get(SoilRackContent.ZONE_TOOL_BINDING.get());
    }

    // ---- using

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        Level level = context.getLevel();
        if (player == null || !player.isSecondaryUseActive()
                || !(level.getBlockEntity(context.getClickedPos()) instanceof SoilRackControllerBlockEntity rack)) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer server) {
            bind(server, context.getItemInHand(), rack);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSecondaryUseActive()) {
            if (player instanceof ServerPlayer server) {
                cycle(server, stack);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }
        player.startUsingItem(hand);
        if (player instanceof ServerPlayer server) {
            SWEEPS.put(server, new Sweep());
            sweepAt(server, stack);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        if (user instanceof ServerPlayer player) {
            sweepAt(player, stack);
        }
    }

    /** Drops {@code player}'s sweep, if any; the loader calls it on logout and dimension change. */
    public static void forget(Player player) {
        SWEEPS.remove(player);
    }

    /** Whether {@code player} has a sweep going; for tests. */
    public static boolean sweeping(Player player) {
        return SWEEPS.containsKey(player);
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
        SWEEPS.remove(user);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return HOLD_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    /** Touches the unit {@code player}'s crosshair is on, if any, as part of their sweep. */
    private static void sweepAt(ServerPlayer player, ItemStack tool) {
        HitResult hit = player.pick(player.blockInteractionRange(), 1.0F, false);
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        BlockState state = player.level().getBlockState(block.getBlockPos());
        if (!(state.getBlock() instanceof SoilTrayBlock)) {
            return;
        }
        Sweep sweep = SWEEPS.computeIfAbsent(player, key -> new Sweep());
        // Either half of a unit is its plot.
        String refusal = refusalKey(touch(player, tool, SoilTrayBlock.plotPos(state, block.getBlockPos()), sweep));
        if (refusal != null && !sweep.refused) {
            sweep.refused = true;
            player.displayClientMessage(Component.translatable(refusal), true);
        }
    }

    private static @Nullable String refusalKey(Result result) {
        return switch (result) {
            case UNBOUND -> UNBOUND_KEY;
            case LOST -> LOST_KEY;
            case NO_ZONE -> GONE_KEY;
            case TOO_FAR -> FAR_KEY;
            case OTHER_RACK -> OTHER_RACK_KEY;
            default -> null;
        };
    }

    // ---- painting

    /**
     * Applies the tool to the plot at {@code pos}: the first plot of a {@code sweep} decides whether it paints (the
     * plot is not in the chosen zone yet) or erases (it is, or the tool is the eraser); the rest of the sweep does the
     * same, each plot once. Checks everything itself: the tool is bound, its rack is formed and loaded in the player's
     * dimension and has the plot, the zone exists and the plot is within the player's block reach. Server thread.
     */
    public static Result touch(ServerPlayer player, ItemStack tool, BlockPos pos, Sweep sweep) {
        ZoneToolBinding binding = binding(tool);
        if (binding == null) {
            return Result.UNBOUND;
        }
        SoilRackControllerBlockEntity rack = rackOf(player, binding);
        if (rack == null) {
            return Result.LOST;
        }
        if (!player.canInteractWithBlock(pos, 1.0)) {
            return Result.TOO_FAR;
        }
        if (rack.plotAt(pos) == null) {
            return Result.OTHER_RACK;
        }
        RackZones.Zone zone = rack.zones().zone(binding.zone());
        if (binding.zone() != RackZones.NONE && zone == null) {
            return Result.NO_ZONE;
        }
        if (!sweep.touched.add(pos.asLong())) {
            return Result.UNCHANGED;
        }
        if (zone != null && !zone.name().equals(binding.zoneName())) {
            tool.set(SoilRackContent.ZONE_TOOL_BINDING.get(), binding.withZone(zone.id(), zone.name()));
        }
        boolean erasing = sweep.erasing != null
                ? sweep.erasing
                : binding.zone() == RackZones.NONE || rack.zoneAt(pos) == binding.zone();
        sweep.erasing = erasing;
        if (erasing) {
            return rack.unassignZone(pos) ? Result.ERASED : Result.UNCHANGED;
        }
        return rack.assignZone(pos, binding.zone()) ? Result.PAINTED : Result.UNCHANGED;
    }

    private static @Nullable SoilRackControllerBlockEntity rackOf(ServerPlayer player, ZoneToolBinding binding) {
        if (!(player.level() instanceof ServerLevel level) || !level.dimension().equals(binding.dimension())
                || !level.isLoaded(binding.controller())) {
            return null;
        }
        return level.getBlockEntity(binding.controller()) instanceof SoilRackControllerBlockEntity rack
                && rack.isFormed() ? rack : null;
    }

    // ---- binding and choosing the zone

    /** Binds {@code tool} to {@code rack}, on its first zone, or the eraser while it has none. */
    public static void bind(ServerPlayer player, ItemStack tool, SoilRackControllerBlockEntity rack) {
        List<RackZones.Zone> zones = rack.zones().zones();
        ZoneToolBinding binding = new ZoneToolBinding(player.level().dimension(), rack.getBlockPos(),
                zones.isEmpty() ? RackZones.NONE : zones.get(0).id(), zones.isEmpty() ? "" : zones.get(0).name());
        tool.set(SoilRackContent.ZONE_TOOL_BINDING.get(), binding);
        BlockPos at = rack.getBlockPos();
        player.displayClientMessage(Component.translatable(BOUND_KEY, at.getX(), at.getY(), at.getZ()).append(" ")
                .append(zoneLine(binding)), true);
    }

    /** Steps the tool to the rack's next zone, the eraser after the last. */
    public static void cycle(ServerPlayer player, ItemStack tool) {
        ZoneToolBinding binding = binding(tool);
        if (binding == null) {
            player.displayClientMessage(Component.translatable(UNBOUND_KEY), true);
            return;
        }
        SoilRackControllerBlockEntity rack = rackOf(player, binding);
        if (rack == null) {
            player.displayClientMessage(Component.translatable(LOST_KEY), true);
            return;
        }
        List<RackZones.Zone> zones = rack.zones().zones();
        if (zones.isEmpty()) {
            tool.set(SoilRackContent.ZONE_TOOL_BINDING.get(), binding.withZone(RackZones.NONE, ""));
            player.displayClientMessage(Component.translatable(NO_ZONES_KEY), true);
            return;
        }
        // The zone after the current one; the eraser after the last; the first from the eraser or a removed zone.
        RackZones.Zone next = zones.get(0);
        for (int i = 0; i < zones.size() && binding.zone() != RackZones.NONE; i++) {
            if (zones.get(i).id() == binding.zone()) {
                next = i + 1 < zones.size() ? zones.get(i + 1) : null;
                break;
            }
        }
        ZoneToolBinding chosen = next == null
                ? binding.withZone(RackZones.NONE, "")
                : binding.withZone(next.id(), next.name());
        tool.set(SoilRackContent.ZONE_TOOL_BINDING.get(), chosen);
        player.displayClientMessage(zoneLine(chosen), true);
    }

    private static Component zoneLine(ZoneToolBinding binding) {
        return binding.zone() == RackZones.NONE
                ? Component.translatable(ERASER_KEY)
                : Component.translatable(ZONE_KEY, binding.zoneName());
    }

    // ---- tooltip

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        ZoneToolBinding binding = binding(stack);
        if (binding == null) {
            lines.add(Component.translatable(TIP + "unbound").withStyle(ChatFormatting.GRAY));
        } else {
            BlockPos at = binding.controller();
            lines.add(Component.translatable(TIP + "bound", at.getX(), at.getY(), at.getZ())
                    .withStyle(ChatFormatting.GRAY));
            lines.add(zoneLine(binding).copy().withStyle(ChatFormatting.AQUA));
        }
        lines.add(Component.translatable(TIP + "paint").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable(TIP + "cycle").withStyle(ChatFormatting.DARK_GRAY));
    }
}

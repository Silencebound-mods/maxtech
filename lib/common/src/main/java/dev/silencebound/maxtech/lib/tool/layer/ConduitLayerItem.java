package dev.silencebound.maxtech.lib.tool.layer;

import dev.silencebound.maxtech.lib.api.conduit.ConduitType;
import dev.silencebound.maxtech.lib.api.conduit.layer.ConduitLayers;
import dev.silencebound.maxtech.lib.api.conduit.layer.LayerCost;
import dev.silencebound.maxtech.lib.api.conduit.layer.LayerSource;
import dev.silencebound.maxtech.lib.conduit.ConduitBlockEntity;
import dev.silencebound.maxtech.lib.conduit.ConduitItem;
import dev.silencebound.maxtech.lib.config.ServerConfig;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The conduit layer ("Cable Layer" in game): lays a run of any conduit type between two clicked blocks, or picks one
 * up. Use on a block sets the start, use on a second block sets the end and shows the whole run as ghosts with its
 * piece count; using it again on that end (or in the air) confirms. Use in the air opens the settings menu (lay or pick
 * up, path, route, depth). Sneak-use on a conduit picks that conduit's type and colour; sneak-use anywhere else drops a
 * pending run or, with none pending, takes the last run back. Pieces come from the player's inventory, or from a
 * {@link LayerSource} the layer is linked to; {@link LayerCost}s price runs. Runs are at most
 * {@code conduitLayer.maxLength} blocks.
 */
public final class ConduitLayerItem extends Item {
    public ConduitLayerItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    /** Most cells in one run, from config; any thread. */
    public static int maxLength() {
        return ServerConfig.loadedOr(ServerConfig.LAYER_MAX_LENGTH, 64);
    }

    /** {@code layer}'s settings; the defaults when never set. */
    public static LayerSettings settings(ItemStack layer) {
        return layer.getOrDefault(ConduitLayerContent.SETTINGS.get(), LayerSettings.DEFAULT);
    }

    /** The conduit item {@code layer} lays, or null when none is picked. */
    public static @Nullable ConduitItem conduit(ItemStack layer) {
        return layer.get(ConduitLayerContent.CONDUIT.get()) instanceof ConduitItem conduit ? conduit : null;
    }

    /** Sets the conduit {@code layer} lays to {@code type}'s, in {@code colour} (null for uncoloured). */
    public static void pick(ItemStack layer, ConduitType type, @Nullable DyeColor colour) {
        layer.set(ConduitLayerContent.CONDUIT.get(), type.item().asItem());
        if (colour == null) {
            layer.remove(ConduitLayerContent.COLOUR.get());
        } else {
            layer.set(ConduitLayerContent.COLOUR.get(), colour);
        }
    }

    /**
     * The plan for {@code layer}'s pending run from {@code from} to {@code to} in {@code level}, as its settings say: a
     * run of its conduit, or the conduits to pick up. Either side.
     */
    public static LayerPlan plan(Level level, ItemStack layer, BlockPos from, BlockPos to) {
        LayerSettings settings = settings(layer);
        if (settings.action() == LayerSettings.Action.PICK_UP) {
            return LayerPlanner.pickUp(level, from, to, maxLength());
        }
        ConduitItem conduit = conduit(layer);
        if (conduit == null) {
            return LayerPlan.failed(LayerPlan.Problem.NO_CONDUIT, null);
        }
        return LayerPlanner.lay(level, from, to, settings, conduit.conduitType(), maxLength());
    }

    /** Carries out {@code layer}'s pending run as it is planned now. Server thread. */
    public static LayerRuns.Result confirm(ServerPlayer player, ItemStack layer, InteractionHand hand, BlockPos from,
            BlockPos to) {
        LayerPlan plan = plan(player.serverLevel(), layer, from, to);
        if (settings(layer).action() == LayerSettings.Action.PICK_UP) {
            return LayerRuns.pickUp(player, layer, plan);
        }
        ConduitItem conduit = conduit(layer);
        if (conduit == null) {
            return new LayerRuns.Result(LayerRuns.Outcome.PLAN, 0, null, LayerPlan.Problem.NO_CONDUIT, null);
        }
        return LayerRuns.lay(player, layer, hand, plan, conduit, layer.get(ConduitLayerContent.COLOUR.get()));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack layer = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer) {
            GlobalPos start = layer.get(ConduitLayerContent.START.get());
            GlobalPos end = layer.get(ConduitLayerContent.END.get());
            if (player.isSecondaryUseActive()) {
                if (start != null || end != null) {
                    drop(layer);
                    tell(serverPlayer, Component.translatable(ConduitLayerContent.DROPPED_KEY));
                } else {
                    tell(serverPlayer, message(LayerRuns.undo(serverPlayer, layer), LayerSettings.Action.LAY, true));
                }
            } else if (start != null && end != null && start.dimension().equals(level.dimension())) {
                finish(serverPlayer, layer, hand, start.pos(), end.pos());
            } else {
                ConduitLayerContent.MENU.open(serverPlayer, new LayerMenuHost(serverPlayer, hand));
            }
        }
        return InteractionResultHolder.sidedSuccess(layer, level.isClientSide());
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        Level level = context.getLevel();
        BlockPos clicked = context.getClickedPos();
        if (player == null) {
            return InteractionResult.PASS;
        }
        ItemStack layer = context.getItemInHand();
        if (player.isSecondaryUseActive()) {
            for (LayerSource source : ConduitLayers.sources()) {
                InteractionResult linked = source.link(context);
                if (linked != InteractionResult.PASS) {
                    return linked;
                }
            }
            if (level.getBlockEntity(clicked) instanceof ConduitBlockEntity conduit) {
                if (player instanceof ServerPlayer serverPlayer) {
                    pick(layer, conduit.type(), conduit.conduit().colour());
                    tell(serverPlayer, Component.translatable(ConduitLayerContent.CONDUIT_SET_KEY,
                            name(conduit.type().item().asItem())));
                }
                return InteractionResult.sidedSuccess(level.isClientSide());
            }
            // Anywhere else a sneak-use means the same as in the air.
            return InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel server)) {
            return InteractionResult.SUCCESS;
        }
        LayerSettings settings = settings(layer);
        BlockPos target;
        if (settings.action() == LayerSettings.Action.PICK_UP) {
            if (!(level.getBlockEntity(clicked) instanceof ConduitBlockEntity)) {
                tell(serverPlayer, Component.translatable(ConduitLayerContent.USE_ON_CONDUIT_KEY));
                return InteractionResult.SUCCESS;
            }
            target = clicked;
        } else {
            target = level.getBlockState(clicked).canBeReplaced()
                    ? clicked
                    : clicked.relative(context.getClickedFace());
        }
        GlobalPos start = layer.get(ConduitLayerContent.START.get());
        GlobalPos end = layer.get(ConduitLayerContent.END.get());
        if (start == null || !start.dimension().equals(server.dimension())) {
            if (start != null) {
                tell(serverPlayer, Component.translatable(ConduitLayerContent.OTHER_LEVEL_KEY));
            }
            layer.set(ConduitLayerContent.START.get(), GlobalPos.of(server.dimension(), target));
            layer.remove(ConduitLayerContent.END.get());
            tell(serverPlayer, Component.translatable(ConduitLayerContent.START_SET_KEY, target.getX(), target.getY(),
                    target.getZ()));
            return InteractionResult.SUCCESS;
        }
        if (end != null && end.pos().equals(target)) {
            finish(serverPlayer, layer, context.getHand(), start.pos(), target);
            return InteractionResult.SUCCESS;
        }
        layer.set(ConduitLayerContent.END.get(), GlobalPos.of(server.dimension(), target));
        tell(serverPlayer, preview(plan(server, layer, start.pos(), target), settings.action()));
        return InteractionResult.SUCCESS;
    }

    private static void finish(ServerPlayer player, ItemStack layer, InteractionHand hand, BlockPos from, BlockPos to) {
        LayerRuns.Result result = confirm(player, layer, hand, from, to);
        if (result.outcome() == LayerRuns.Outcome.DONE || result.outcome() == LayerRuns.Outcome.BLOCKED) {
            drop(layer);
        }
        tell(player, message(result, settings(layer).action(), false));
    }

    /** Forgets the pending run's ends. */
    public static void drop(ItemStack layer) {
        layer.remove(ConduitLayerContent.START.get());
        layer.remove(ConduitLayerContent.END.get());
    }

    private static Component preview(LayerPlan plan, LayerSettings.Action action) {
        if (!plan.ok()) {
            return problem(plan.problem(), plan.at());
        }
        if (action == LayerSettings.Action.PICK_UP) {
            return Component.translatable(ConduitLayerContent.PREVIEW_PICK_UP_KEY, plan.pieces());
        }
        return Component.translatable(ConduitLayerContent.PREVIEW_KEY, plan.cells().size(), plan.pieces(), plan.dug());
    }

    private static Component problem(LayerPlan.Problem problem, @Nullable BlockPos at) {
        String key = ConduitLayerContent.PROBLEM_KEY + problem.name().toLowerCase(Locale.ROOT);
        return problem == LayerPlan.Problem.TOO_LONG
                ? Component.translatable(key, maxLength())
                : at == null
                        ? Component.translatable(key)
                        : Component.translatable(key, at.getX(), at.getY(), at.getZ());
    }

    private static Component message(LayerRuns.Result result, LayerSettings.Action action, boolean undo) {
        BlockPos at = result.at();
        Component reason = result.reason();
        return switch (result.outcome()) {
            case DONE -> Component.translatable(undo
                    ? ConduitLayerContent.UNDONE_KEY
                    : action == LayerSettings.Action.PICK_UP
                            ? ConduitLayerContent.PICKED_UP_KEY
                            : ConduitLayerContent.LAID_KEY,
                    result.count());
            case BLOCKED -> at == null
                    ? Component.translatable(ConduitLayerContent.LAID_KEY, result.count())
                    : Component.translatable(ConduitLayerContent.STOPPED_KEY, result.count(), at.getX(), at.getY(),
                            at.getZ());
            case PLAN -> problem(result.problem(), at);
            case NO_SOURCE -> Component.translatable(ConduitLayerContent.NO_SOURCE_KEY);
            case SHORT -> Component.translatable(ConduitLayerContent.SHORT_KEY, result.count());
            case COST -> reason == null ? Component.empty() : reason;
            case NO_RUN -> Component.translatable(ConduitLayerContent.NO_RUN_KEY);
            case OTHER_LEVEL -> Component.translatable(ConduitLayerContent.OTHER_LEVEL_KEY);
        };
    }

    private static void tell(ServerPlayer player, Component message) {
        if (player.connection != null) {
            player.displayClientMessage(message, true);
        }
    }

    private static Component name(Item item) {
        return new ItemStack(item).getHoverName();
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        for (LayerCost cost : ConduitLayers.costs()) {
            if (cost.barWidth(stack) >= 0) {
                return true;
            }
        }
        return false;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        for (LayerCost cost : ConduitLayers.costs()) {
            int width = cost.barWidth(stack);
            if (width >= 0) {
                return width;
            }
        }
        return 0;
    }

    @Override
    public int getBarColor(ItemStack stack) {
        for (LayerCost cost : ConduitLayers.costs()) {
            if (cost.barWidth(stack) >= 0) {
                return cost.barColour(stack);
            }
        }
        return super.getBarColor(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        Consumer<Component> lines = line -> tooltip.add(line.copy().withStyle(ChatFormatting.GRAY));
        lines.accept(Component.translatable(ConduitLayerContent.DESCRIPTION_KEY));
        ConduitItem conduit = conduit(stack);
        if (conduit == null) {
            lines.accept(Component.translatable(ConduitLayerContent.NO_CONDUIT_KEY));
        } else {
            DyeColor colour = stack.get(ConduitLayerContent.COLOUR.get());
            Component conduitName = name(conduit);
            lines.accept(Component.translatable(ConduitLayerContent.CONDUIT_KEY, colour == null
                    ? conduitName
                    : Component.translatable("color.minecraft." + colour.getName()).append(" ").append(conduitName)));
        }
        LayerSettings settings = settings(stack);
        Component action = Component.translatable(settings.action().translationKey());
        Component path = Component.translatable(settings.path().translationKey());
        Component route = Component.translatable(settings.route().translationKey());
        lines.accept(settings.route() == LayerSettings.Route.DEEP
                ? Component.translatable(ConduitLayerContent.DEEP_MODE_KEY, action, path, route,
                        settings.depth().blocks())
                : Component.translatable(ConduitLayerContent.MODE_KEY, action, path, route));
        GlobalPos start = stack.get(ConduitLayerContent.START.get());
        if (start != null) {
            lines.accept(Component.translatable(ConduitLayerContent.START_KEY, start.pos().getX(), start.pos().getY(),
                    start.pos().getZ()));
        }
        LastRun run = stack.get(ConduitLayerContent.LAST_RUN.get());
        if (run != null) {
            lines.accept(Component.translatable(ConduitLayerContent.LAST_RUN_KEY, run.cells().size()));
        }
        for (LayerSource source : ConduitLayers.sources()) {
            source.appendHoverText(stack, lines);
        }
        for (LayerCost cost : ConduitLayers.costs()) {
            cost.appendHoverText(stack, lines);
        }
    }
}

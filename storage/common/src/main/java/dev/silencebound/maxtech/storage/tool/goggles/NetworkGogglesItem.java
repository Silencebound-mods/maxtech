package dev.silencebound.maxtech.storage.tool.goggles;

import dev.silencebound.maxtech.lib.highlight.Highlights;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.energy.ItemEnergy;
import dev.silencebound.maxtech.storage.network.AnalyzerItem;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.shim.TickSlots;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * The network goggles (M6e, decision E3): worn on the head (or in a Curios head slot) or held, once a second they read
 * the storage cable or device the wearer looks at into the action bar ({@link GogglesView#readout}: zone, segment load,
 * channels, route length) and keep the overlay of that network around the wearer on screen, resent every
 * {@link #OVERLAY_REFRESH} ticks or when the wearer looks at another network. They hold FE
 * ({@code maxtech_storage:goggles_energy}), charge in any FE charger through NeoForge's item energy capability and
 * spend {@code tools.goggles.energyPerSecond} for each second they show something; looking at anything else costs
 * nothing. Taken off, the last overlay fades within {@link #OVERLAY_TICKS} ticks. Sneak-use cycles what the overlay
 * shows ({@link GogglesMode}); a plain use puts them on. Only one pair shows at a time ({@link #active}): the worn one,
 * else the one in the main hand, else the off hand. Nothing is sent for a network the wearer may not access.
 */
public final class NetworkGogglesItem extends Item implements Equipable {
    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (!player.isSecondaryUseActive()) {
            return swapWithEquipmentSlot(this, level, player, hand);
        }
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide()) {
            GogglesMode next = mode(stack).next();
            stack.set(GogglesContent.MODE.get(), next);
            SHOWN_NETWORK.removeInt(player.getUUID());
            SHOWN_AT.removeLong(player.getUUID());
            if (player instanceof ServerPlayer server) {
                tell(server, Component.translatable(GogglesContent.MODE_KEY, Component.translatable(next.key())));
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    /** What {@code stack} shows; routes for goggles never switched. */
    public static GogglesMode mode(ItemStack stack) {
        return stack.getOrDefault(GogglesContent.MODE.get(), GogglesMode.ROUTES);
    }

    /**
     * The goggles that show for {@code player}: worn on the head, else in the main hand, else in the off hand; empty
     * when none of those holds goggles (Curios slots are looked at by the Curios compat only then).
     */
    public static ItemStack active(Player player) {
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (head.getItem() instanceof NetworkGogglesItem) {
            return head;
        }
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof NetworkGogglesItem) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        return off.getItem() instanceof NetworkGogglesItem ? off : ItemStack.EMPTY;
    }

    /** Whether it is {@code player}'s turn for a readout this tick, spread over players by entity id. */
    public static boolean due(ServerLevel level, Player player) {
        return (level.getGameTime() + player.getId()) % INTERVAL == 0;
    }

    /** Ticks between two readouts, the cadence the goggles spend FE on. */
    public static final int INTERVAL = 20;
    /** Ticks between two overlays of the same network. */
    public static final int OVERLAY_REFRESH = 100;
    /** Ticks an overlay stays: a little past the next refresh, so it does not flicker. */
    public static final int OVERLAY_TICKS = OVERLAY_REFRESH + 2 * INTERVAL;
    private static final int BAR_COLOUR = 0x46B2BD;

    /** The network id and game time of each wearer's last overlay; one entry per player who wore goggles. */
    private static final Object2IntOpenHashMap<UUID> SHOWN_NETWORK = new Object2IntOpenHashMap<>();
    private static final Object2LongOpenHashMap<UUID> SHOWN_AT = new Object2LongOpenHashMap<>();

    public NetworkGogglesItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    /** FE the goggles hold when full, from config; any thread. */
    public static int capacity() {
        return (int) StorageServerConfig.loadedOr(() -> StorageServerConfig.GOGGLES_ENERGY_CAPACITY.getAsInt(), 0);
    }

    /** FE per transfer a charger may put in, from config; any thread. */
    public static int maxInput() {
        return (int) StorageServerConfig.loadedOr(() -> StorageServerConfig.GOGGLES_MAX_INPUT.getAsInt(), 0);
    }

    /** FE per second of showing, from config; any thread. */
    public static int energyPerSecond() {
        return (int) StorageServerConfig.loadedOr(() -> StorageServerConfig.GOGGLES_ENERGY_PER_SECOND.getAsInt(), 0);
    }

    /** MU in {@code stack}; 0 for goggles never charged. */
    public static int energy(ItemStack stack) {
        return ItemEnergy.getInt(stack, ModDataComponents.GOGGLES_ENERGY.get());
    }

    @Override
    public void inventoryTick(ItemStack stack, Level portLevel, Entity owner, int portSlot, boolean portSelected) {
        if (!(portLevel instanceof ServerLevel level)) {
            return;
        }
        @Nullable
        EquipmentSlot slot = TickSlots.of(portSlot, portSelected);
        if (slot != null && owner instanceof ServerPlayer player && due(level, player) && active(player) == stack) {
            show(stack, level, player);
        }
    }

    /**
     * One readout for {@code player} wearing {@code stack}: reads the block looked at, pays for the second and sends
     * the line and, when due, the overlay. Returns whether it showed anything.
     */
    public static boolean show(ItemStack stack, ServerLevel level, ServerPlayer player) {
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE);
        if (hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }
        BlockPos pos = hit.getBlockPos();
        NetworkState network = AnalyzerItem.networkAt(level, pos);
        if (network == null || !network.canAccess(player)) {
            return false;
        }
        int cost = energyPerSecond();
        int energy = energy(stack);
        if (energy < cost) {
            tell(player, Component.translatable(GogglesContent.NO_POWER_KEY));
            return false;
        }
        if (cost > 0) {
            ItemEnergy.setInt(stack, ModDataComponents.GOGGLES_ENERGY.get(), energy - cost);
        }
        tell(player, GogglesView.readout(network, AnalyzerItem.nodeAt(level, pos)));
        UUID id = player.getUUID();
        long now = level.getGameTime();
        long last = SHOWN_AT.getOrDefault(id, Long.MIN_VALUE);
        if (SHOWN_NETWORK.getOrDefault(id, -1) != network.id() || last == Long.MIN_VALUE || now < last
                || now - last >= OVERLAY_REFRESH) {
            SHOWN_NETWORK.put(id, network.id());
            SHOWN_AT.put(id, now);
            Highlights.send(player,
                    mode(stack) == GogglesMode.DEVICES
                            ? GogglesView.devices(network, player.blockPosition(), OVERLAY_TICKS)
                            : GogglesView.overlay(network, player.blockPosition(), OVERLAY_TICKS));
        }
        return true;
    }

    /** Forgets {@code player}'s last overlay; on logout, so the maps hold only online players. */
    public static void forget(UUID player) {
        SHOWN_NETWORK.removeInt(player);
        SHOWN_AT.removeLong(player);
    }

    /** Forgets when the overlay was last sent to each wearer; for GameTests. */
    public static void forgetShown() {
        SHOWN_NETWORK.clear();
        SHOWN_AT.clear();
    }

    private static void tell(ServerPlayer player, Component message) {
        // A GameTest player has no connection to send the message to.
        if (player.connection != null) {
            player.displayClientMessage(message, true);
        }
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        int capacity = capacity();
        return capacity <= 0 ? 0 : Mth.clamp(Math.round(13.0F * energy(stack) / capacity), 0, 13);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return BAR_COLOUR;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> portLines, TooltipFlag flag) {
        Consumer<Component> lines = portLines::add;
        super.appendHoverText(stack, context, portLines, flag);
        lines.accept(Component.translatable(GogglesContent.DESCRIPTION_KEY).withStyle(ChatFormatting.GRAY));
        lines.accept(Component.translatable(GogglesContent.ENERGY_KEY, energy(stack), capacity())
                .withStyle(ChatFormatting.GRAY));
        lines.accept(Component.translatable(GogglesContent.MODE_KEY, Component.translatable(mode(stack).key()))
                .withStyle(ChatFormatting.GRAY));
    }
}

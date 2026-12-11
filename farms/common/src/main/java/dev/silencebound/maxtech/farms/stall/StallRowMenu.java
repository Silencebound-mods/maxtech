package dev.silencebound.maxtech.farms.stall;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.booster.Boosters;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.rack.PlotState;
import dev.silencebound.maxtech.farms.rack.RackMenu;
import dev.silencebound.maxtech.farms.rack.SlotsContainer;
import dev.silencebound.maxtech.lib.api.menu.SideTabLayout;
import dev.silencebound.maxtech.lib.api.menu.UpgradeSlot;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jspecify.annotations.Nullable;

/**
 * The stall row's screen (FM6 item 3c): the soil rack's start page, zones and per-plot view on the shared
 * {@link RackMenu}, with the row controller's own slots as real slots (four upgrades in the upgrades side tab, five
 * tool cards one to a kind, four inputs for empty containers, on the screen's Row page) and its two output tanks and
 * overflow as data slots. The plant id of a stall is its animal's entity type id plus one. Every slot goes through the
 * controller's {@link SlotsContainer}, so a screen left open on a broken controller hands out nothing.
 */
public final class StallRowMenu extends RackMenu<StallRowControllerBlockEntity, StallBlockEntity> {
    public static final String TITLE_KEY = "container.maxtech_farms.stall_row";
    /** The prefix of the screen's lang keys. */
    public static final String SCREEN_KEY = "gui.maxtech_farms.stall_row.screen.";
    /**
     * The prefix of the row's status lines, the {@link dev.silencebound.maxtech.farms.rack.RackScan.Result} name
     * following.
     */
    public static final String STATUS_KEY = "gui.maxtech_farms.stall_row.status.";
    /** Data slot of tank {@code i}'s fluid: three slots from here per tank, the fluid's id plus one (0 for none). */
    public static final int DATA_TANKS = DATA_KIND;
    /** Data slot: the tanks' capacity in mB, low then high 16 bits. */
    public static final int DATA_CAPACITY = DATA_TANKS + 3 * StallRowControllerBlockEntity.TANKS;
    /** Data slot: the fluid waiting in the overflow in mB, low then high 16 bits. */
    public static final int DATA_OVERFLOW = DATA_CAPACITY + 2;
    /** Data slot: one bit per tool card slot whose card still needs research. */
    public static final int DATA_LOCKED_TOOLS = DATA_OVERFLOW + 2;
    /** Data slot: the catalyst's chance in percent while it opens drops, -1 while it opens none, 0 without one. */
    public static final int DATA_BOOSTER = DATA_LOCKED_TOOLS + 1;
    private static final int DATA = DATA_BOOSTER + 1;
    /** The Row page's slots: first tool card and first input, in panel pixels. */
    public static final int CARD_X = 7;
    public static final int CARD_Y = 24;
    public static final int INPUT_X = 7;
    public static final int INPUT_Y = 64;
    public static final int SLOT_STEP = 20;
    private static final int INPUT_STACK = 64;

    private static final Registrar<MenuType<?>> MENUS = Registrars.create(MaxtechFarms.MOD_ID, Registries.MENU);
    public static final RegistryEntry<MenuType<?>, MenuType<StallRowMenu>> MENU = MENUS.register("stall_row",
            () -> new MenuType<>(StallRowMenu::new, FeatureFlags.VANILLA_SET));

    private final UpgradeSlot.Shown upgradesShown = new UpgradeSlot.Shown();
    private final UpgradeSlot.Shown rowShown = new UpgradeSlot.Shown();
    private final List<Slot> upgradeSlots = new ArrayList<>();
    private final List<Slot> cardSlots = new ArrayList<>();
    private final List<Slot> inputSlots = new ArrayList<>();
    private final Optional<FluidKey>[] tankFluids = newFluids();
    private final int[] tankFluidIds = {-1, -1};

    /** The client's menu. */
    public StallRowMenu(int containerId, Inventory inventory) {
        this(containerId, inventory, new SimpleContainer(StallRowControllerBlockEntity.SIZE),
                new SimpleContainerData(DATA), null, null, -1);
    }

    private StallRowMenu(int containerId, Inventory inventory, Container slots, ContainerData data,
            @Nullable StallRowControllerBlockEntity controller, @Nullable BlockPos openedAt, int focus) {
        super(MENU.get(), containerId, inventory, data, controller, openedAt, focus, StallStatus.values());
        for (int i = 0; i < StallRowControllerBlockEntity.UPGRADES; i++) {
            upgradeSlots.add(addSlot(
                    new UpgradeSlot(slots, i, SideTabLayout.slotX(WIDTH, i), SideTabLayout.slotY(i), upgradesShown)));
        }
        for (int i = 0; i < StallRowControllerBlockEntity.CARDS; i++) {
            cardSlots.add(addSlot(new CardSlot(slots, StallRowControllerBlockEntity.CARD_FIRST + i,
                    CARD_X + i * SLOT_STEP, CARD_Y, rowShown)));
        }
        for (int i = 0; i < StallRowControllerBlockEntity.INPUTS; i++) {
            inputSlots.add(
                    addSlot(new RowSlot(slots, StallRowControllerBlockEntity.INPUT_FIRST + i, INPUT_X + i * SLOT_STEP,
                            INPUT_Y, rowShown, stack -> stack.is(StallContent.CONTAINERS), INPUT_STACK)));
        }
        addBoosterSlots(slots, StallRowControllerBlockEntity.CATALYST);
        addPlayerSlots(inventory);
    }

    @SuppressWarnings("unchecked")
    private static Optional<FluidKey>[] newFluids() {
        Optional<FluidKey>[] fluids = new Optional[StallRowControllerBlockEntity.TANKS];
        Arrays.fill(fluids, Optional.empty());
        return fluids;
    }

    /**
     * Opens the screen over {@code controller}'s row for {@code player}, on {@code stall} (null for the overview);
     * {@code openedAt} is the block the player used, which they must stay near. Server thread.
     */
    public static void open(ServerPlayer player, StallRowControllerBlockEntity controller,
            @Nullable StallBlockEntity stall, BlockPos openedAt) {
        player.openMenu(provider(controller, stall, openedAt));
    }

    /** The menu provider behind {@link #open}; for GameTests. */
    public static MenuProvider provider(StallRowControllerBlockEntity controller, @Nullable StallBlockEntity stall,
            BlockPos openedAt) {
        int focus = stall == null ? -1 : controller.plots().indexOf(stall);
        return new SimpleMenuProvider(
                (id, inventory, opener) -> new StallRowMenu(id, inventory, new SlotsContainer(controller),
                        new StallData(controller), controller, openedAt.immutable(), focus),
                Component.translatable(TITLE_KEY));
    }

    /** Loads the menu type; once, during mod construction. The payloads are {@link RackMenu#init}'s. */
    public static void init() {
        // Calling it loads the class, which registers the menu type.
    }

    // ---- the kind

    @Override
    protected int stateOf(StallRowControllerBlockEntity rack, StallBlockEntity stall) {
        return PlotState.of(rack, stall, StallStatus.of(stall));
    }

    @Override
    protected int plantIdOf(StallBlockEntity stall) {
        EntityType<?> type = stall.hasPlant() ? stall.animalType() : null;
        return type == null ? 0 : BuiltInRegistries.ENTITY_TYPE.getId(type) + 1;
    }

    @Override
    protected boolean editDisplay(StallRowControllerBlockEntity rack, int value) {
        MachineDisplay display = unpackDisplay(value);
        if (value >= 0 && value < 1 << 4 && !display.equals(rack.display())) {
            rack.setDisplay(display);
            return true;
        }
        return false;
    }

    @Override
    protected boolean acceptsSpecimen(ItemStack stack) {
        return StallBlockEntity.accepts(stack);
    }

    // ---- what the screen reads

    /** The upgrade slots, for the screen's upgrades tab. */
    public List<Slot> upgradeSlots() {
        return upgradeSlots;
    }

    /** The flag the upgrade slots read: whether the screen shows them. */
    public UpgradeSlot.Shown upgradesShown() {
        return upgradesShown;
    }

    /** The flag the tool card and input slots read: whether the screen shows its Row page. */
    public UpgradeSlot.Shown rowShown() {
        return rowShown;
    }

    /** The tool card slots. */
    public List<Slot> cardSlots() {
        return cardSlots;
    }

    /** The input slots for empties. */
    public List<Slot> inputSlots() {
        return inputSlots;
    }

    /** One bit per tool card slot whose card still needs research. */
    public int lockedToolCards() {
        return data(DATA_LOCKED_TOOLS);
    }

    /** The catalyst's chance in percent while it opens drops in the row's animals' loot, -1 while none, 0 without. */
    public int boosterChance() {
        return data(DATA_BOOSTER);
    }

    /** What tank {@code i} holds, kept between calls; empty for nothing. Client side. */
    public Optional<FluidKey> tankFluid(int i) {
        int id = data(DATA_TANKS + 3 * i) - 1;
        if (id != tankFluidIds[i]) {
            tankFluidIds[i] = id;
            Fluid fluid = id < 0 ? null : BuiltInRegistries.FLUID.byId(id);
            tankFluids[i] = fluid == null ? Optional.empty() : Optional.of(FluidKey.of(fluid));
        }
        return tankFluids[i];
    }

    /** What tank {@code i} holds in mB. */
    public long tankAmount(int i) {
        return unsigned(DATA_TANKS + 3 * i + 1);
    }

    /** One output tank's capacity in mB. */
    public long tankCapacity() {
        return unsigned(DATA_CAPACITY);
    }

    /** The fluid waiting for room in the tanks, in mB. */
    public long overflowAmount() {
        return unsigned(DATA_OVERFLOW);
    }

    private long unsigned(int index) {
        return ((long) (data(index + 1) & 0xFFFF) << 16) | (data(index) & 0xFFFF);
    }

    // ---- slots

    @Override
    public ItemStack quickMoveStack(Player clicker, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        // Works on a copy and writes the rest back through the slot, so every change reaches the controller's slots.
        ItemStack stack = slot.getItem().copy();
        ItemStack before = stack.copy();
        int size = StallRowControllerBlockEntity.SIZE;
        if (index < size) {
            if (!moveItemStackTo(stack, size, size + PLAYER_SLOTS, true)) {
                return ItemStack.EMPTY;
            }
        } else if (StallRowControllerBlockEntity.UPGRADE_SLOTS.accepts(stack)) {
            moveInto(stack, 0, StallRowControllerBlockEntity.UPGRADES);
        } else if (stack.getItem() instanceof ToolCardItem) {
            moveInto(stack, StallRowControllerBlockEntity.CARD_FIRST, StallRowControllerBlockEntity.INPUT_FIRST);
        } else if (stack.is(StallContent.CONTAINERS)) {
            moveInto(stack, StallRowControllerBlockEntity.INPUT_FIRST, StallRowControllerBlockEntity.CATALYST);
        } else if (Boosters.isCatalyst(stack) || Boosters.isClimateCard(stack)) {
            moveInto(stack, StallRowControllerBlockEntity.CATALYST, size);
        }
        if (stack.getCount() == before.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.setByPlayer(stack.isEmpty() ? ItemStack.EMPTY : stack);
        return before;
    }

    /**
     * Moves as much of {@code stack} as fits into menu slots {@code from} to {@code to}, merging into equal stacks
     * first, always by setting a whole new stack through the slot.
     */
    private void moveInto(ItemStack stack, int from, int to) {
        for (int pass = 0; pass < 2 && !stack.isEmpty(); pass++) {
            for (int i = from; i < to && !stack.isEmpty(); i++) {
                Slot target = slots.get(i);
                ItemStack held = target.getItem();
                if (!target.mayPlace(stack) || (pass == 0) == held.isEmpty()
                        || (pass == 0 && !ItemStack.isSameItemSameComponents(held, stack))) {
                    continue;
                }
                int room = target.getMaxStackSize(stack) - held.getCount();
                int moved = Math.min(room, stack.getCount());
                if (moved > 0) {
                    target.setByPlayer(stack.copyWithCount(held.getCount() + moved));
                    stack.shrink(moved);
                }
            }
        }
    }

    /** A slot of the Row page: active while the page shows, taking what its filter does, up to {@code limit}. */
    private static class RowSlot extends Slot {
        private final BooleanSupplier shown;
        private final Predicate<ItemStack> filter;
        private final int limit;

        RowSlot(Container container, int index, int x, int y, BooleanSupplier shown, Predicate<ItemStack> filter,
                int limit) {
            super(container, index, x, y);
            this.shown = shown;
            this.filter = filter;
            this.limit = limit;
        }

        @Override
        public boolean isActive() {
            return shown.getAsBoolean();
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return filter.test(stack) && container.canPlaceItem(getContainerSlot(), stack);
        }

        @Override
        public int getMaxStackSize() {
            return limit;
        }
    }

    /** A tool card slot: one card, and never a kind another card slot holds already. */
    private static final class CardSlot extends RowSlot {
        CardSlot(Container container, int index, int x, int y, BooleanSupplier shown) {
            super(container, index, x, y, shown, stack -> stack.getItem() instanceof ToolCardItem, 1);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (!super.mayPlace(stack) || !(stack.getItem() instanceof ToolCardItem card)) {
                return false;
            }
            for (int i = StallRowControllerBlockEntity.CARD_FIRST; i < StallRowControllerBlockEntity.INPUT_FIRST; i++) {
                if (i != getContainerSlot() && container.getItem(i).getItem() instanceof ToolCardItem held
                        && held.kind() == card.kind()) {
                    return false;
                }
            }
            return true;
        }
    }

    /** The data slots of a server menu: the shared ones, the tanks and the locked tool cards. */
    private static final class StallData extends RackData<StallRowControllerBlockEntity> {
        StallData(StallRowControllerBlockEntity rack) {
            super(rack, DATA);
        }

        @Override
        protected int display() {
            return packDisplay(rack.display());
        }

        @Override
        protected int kind(int index) {
            if (index >= DATA_TANKS && index < DATA_CAPACITY) {
                int tank = (index - DATA_TANKS) / 3;
                return switch ((index - DATA_TANKS) % 3) {
                    case 0 ->
                        rack.tank(tank).resource().map(key -> BuiltInRegistries.FLUID.getId(key.fluid()) + 1).orElse(0);
                    case 1 -> (int) (rack.tank(tank).amount() & 0xFFFF);
                    default -> (int) (rack.tank(tank).amount() >>> 16 & 0xFFFF);
                };
            }
            return switch (index) {
                case DATA_CAPACITY -> (int) (rack.tank(0).capacity() & 0xFFFF);
                case DATA_CAPACITY + 1 -> (int) (rack.tank(0).capacity() >>> 16 & 0xFFFF);
                case DATA_OVERFLOW -> overflow() & 0xFFFF;
                case DATA_OVERFLOW + 1 -> overflow() >>> 16 & 0xFFFF;
                case DATA_LOCKED_TOOLS -> rack.lockedToolCards();
                case DATA_BOOSTER -> booster();
                default -> 0;
            };
        }

        private int booster() {
            int tier = rack.catalystTier();
            if (tier == 0) {
                return 0;
            }
            int percent = FarmsServerConfig.boostersCatalystPercent(tier);
            return percent > 0 && rack.catalystOpens() ? percent : -1;
        }

        private int overflow() {
            long sum = 0;
            for (FluidStack stack : rack.fluidOverflow()) {
                sum += stack.getAmount();
            }
            return (int) Math.min(sum, Integer.MAX_VALUE);
        }
    }
}

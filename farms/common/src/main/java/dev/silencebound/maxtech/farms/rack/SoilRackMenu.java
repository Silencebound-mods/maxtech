package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.machine.HologramMode;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.lib.api.menu.SideTabLayout;
import dev.silencebound.maxtech.lib.api.menu.UpgradeSlot;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The soil rack's screen (FM5 item 3c): the controller's four upgrade slots (in the upgrades side tab) and the player's
 * inventory as real slots, on the shared {@link RackMenu} (plots and zones as {@link RackSync} payloads into the
 * client's {@link RackView}, the rack's small numbers as data slots, the player's edits as {@link RackEdit} payloads),
 * with the Hologram tab's settings as one more data slot.
 */
@SuppressWarnings("EnumOrdinal") // the ordinals only travel to a client of the same build
public final class SoilRackMenu extends RackMenu<SoilRackControllerBlockEntity, SoilTrayBlockEntity> {
    public static final String TITLE_KEY = "container.maxtech_farms.soil_rack";
    /** The prefix of the screen's lang keys. */
    public static final String SCREEN_KEY = "gui.maxtech_farms.soil_rack.screen.";
    /** Data slot: the hologram settings, packed by {@link #packDisplay}. */
    public static final int DATA_DISPLAY = DATA_KIND;
    private static final int DATA = 6;

    private static final Registrar<MenuType<?>> MENUS = Registrars.create(MaxtechFarms.MOD_ID, Registries.MENU);
    public static final RegistryEntry<MenuType<?>, MenuType<SoilRackMenu>> MENU = MENUS.register("soil_rack",
            () -> new MenuType<>(SoilRackMenu::new, FeatureFlags.VANILLA_SET));

    private final UpgradeSlot.Shown upgradesShown = new UpgradeSlot.Shown();
    private final List<Slot> upgradeSlots = new ArrayList<>();

    /** The client's menu. */
    public SoilRackMenu(int containerId, Inventory inventory) {
        this(containerId, inventory, new SimpleContainer(SoilRackControllerBlockEntity.UPGRADES),
                new SimpleContainerData(DATA), null, null, -1);
    }

    private SoilRackMenu(int containerId, Inventory inventory, Container upgrades, ContainerData data,
            @Nullable SoilRackControllerBlockEntity controller, @Nullable BlockPos openedAt, int focus) {
        super(MENU.get(), containerId, inventory, data, controller, openedAt, focus, PlotStatus.values());
        for (int i = 0; i < SoilRackControllerBlockEntity.UPGRADES; i++) {
            upgradeSlots.add(addSlot(new UpgradeSlot(upgrades, i, SideTabLayout.slotX(WIDTH, i), SideTabLayout.slotY(i),
                    upgradesShown)));
        }
        addPlayerSlots(inventory);
    }

    /** Registers the menu type and the payloads; once, during mod construction. */
    public static void init() {
        RackMenu.init();
    }

    /**
     * Opens the screen over {@code controller}'s rack for {@code player}, on {@code plot} (null for the overview);
     * {@code openedAt} is the block the player used, which they must stay near. Server thread.
     */
    public static void open(ServerPlayer player, SoilRackControllerBlockEntity controller,
            @Nullable SoilTrayBlockEntity plot, BlockPos openedAt) {
        player.openMenu(provider(controller, plot, openedAt));
    }

    /** The menu provider behind {@link #open}; for GameTests. */
    public static MenuProvider provider(SoilRackControllerBlockEntity controller, @Nullable SoilTrayBlockEntity plot,
            BlockPos openedAt) {
        int focus = plot == null ? -1 : controller.plots().indexOf(plot);
        return new SimpleMenuProvider(
                (id, inventory, opener) -> new SoilRackMenu(id, inventory, new SlotsContainer(controller),
                        new SoilData(controller), controller, openedAt.immutable(), focus),
                Component.translatable(TITLE_KEY));
    }

    // ---- the kind

    @Override
    protected int stateOf(SoilRackControllerBlockEntity rack, SoilTrayBlockEntity plot) {
        return PlotState.of(rack, plot);
    }

    @Override
    protected int plantIdOf(SoilTrayBlockEntity tray) {
        return tray.hasPlant() ? BuiltInRegistries.ITEM.getId(tray.plant().asItem()) : 0;
    }

    @Override
    protected boolean acceptsSpecimen(ItemStack stack) {
        return SoilTrayBlockEntity.accepts(stack);
    }

    @Override
    protected boolean editDisplay(SoilRackControllerBlockEntity rack, int value) {
        MachineDisplay display = unpackDisplay(value);
        if (value >= 0 && value < 1 << 4 && !display.equals(rack.display())) {
            rack.setDisplay(display);
            return true;
        }
        return false;
    }

    /** The upgrade slots, for the screen's upgrades tab. */
    public List<Slot> upgradeSlots() {
        return upgradeSlots;
    }

    /** The flag the upgrade slots read: whether the screen shows them. */
    public UpgradeSlot.Shown upgradesShown() {
        return upgradesShown;
    }

    /** The rack's hologram settings (the Hologram tab). */
    public MachineDisplay display() {
        return unpackDisplay(data(DATA_DISPLAY));
    }

    /** {@code display} as one int: bit 0 shown, bit 1 always lit, bits 2 and 3 the side's ordinal. */
    @SuppressWarnings("EnumOrdinal") // menu numbers only travel to a client of the same build
    public static int packDisplay(MachineDisplay display) {
        return (display.hologram() ? 1 : 0) | (display.mode() == HologramMode.ALWAYS ? 2 : 0)
                | display.side().ordinal() << 2;
    }

    /** What {@link #packDisplay} packed; the side clamped to a real one. */
    public static MachineDisplay unpackDisplay(int packed) {
        PanelSide[] sides = PanelSide.values();
        return new MachineDisplay((packed & 1) != 0, (packed & 2) != 0 ? HologramMode.ALWAYS : HologramMode.LOOKED_AT,
                sides[Math.min(Math.max(packed >> 2, 0), sides.length - 1)], true);
    }

    @Override
    public ItemStack quickMoveStack(Player clicker, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int upgrades = SoilRackControllerBlockEntity.UPGRADES;
        if (index < upgrades) {
            if (!moveItemStackTo(stack, upgrades, upgrades + PLAYER_SLOTS, true)) {
                return ItemStack.EMPTY;
            }
        } else if (!SoilRackControllerBlockEntity.UPGRADE_SLOTS.accepts(stack)
                || !moveItemStackTo(stack, 0, upgrades, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }

    /** The data slots of a server menu: the shared ones and the hologram settings. */
    private static final class SoilData extends RackData<SoilRackControllerBlockEntity> {
        SoilData(SoilRackControllerBlockEntity rack) {
            super(rack, DATA);
        }

        @Override
        protected int kind(int index) {
            return index == DATA_DISPLAY ? packDisplay(rack.display()) : 0;
        }
    }
}

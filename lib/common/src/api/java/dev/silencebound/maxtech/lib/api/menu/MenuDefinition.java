package dev.silencebound.maxtech.lib.api.menu;

import dev.silencebound.maxtech.lib.api.energy.EnergyEndpoint;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.inventory.ResourceTank;
import dev.silencebound.maxtech.lib.api.machine.MachineLabel;
import dev.silencebound.maxtech.lib.api.machine.PulseOverflow;
import dev.silencebound.maxtech.lib.api.machine.RedstoneControl;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.transfer.PortFaceMode;
import dev.silencebound.maxtech.lib.api.transfer.PortSettings;
import dev.silencebound.maxtech.lib.api.transfer.PortFilter;
import dev.silencebound.maxtech.lib.api.transfer.TransferPort;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * One kind of MaxTech menu and its screen, declared once with {@link Menus#define}: the host's slots, tanks, energy,
 * progress and other synced values, the buttons that ask the server to change a value ({@link Builder#cycle}), its
 * transfer port's side config ({@link Builder#port}, {@link Builder#sideConfig}), where shift-clicks go, the mod's
 * {@link AccentTheme}, the {@link Layout} of the panel and its side tabs ({@link Builder#tab} and the ready-made tabs,
 * see {@link MenuTab}). Lib builds the server and client menus and the screen from it; an addon writes no menu or
 * screen class and no client code.
 *
 * <pre>{@code
 * static final MenuDefinition<LabHub> HUB = Menus.define(MOD_ID, "lab_hub", LabHub.class, m -> {
 *     MenuItems<LabHub> items = m.items(LabHub::slots, LabHub.SLOTS);
 *     MenuSlots fuel = m.slots(items, 0, 1);
 *     TankValue nutrient = m.tank(LabHub::tank);
 *     EnergyValue energy = m.energy(LabHub::energy);
 *     ProgressValue burn = m.progress(LabHub::burnLeft, LabHub::burnTotal);
 *     m.shiftClick(fuel);
 *     m.theme(FARMS_THEME);
 *     m.layout(Layout.column(
 *             Layout.row(Layout.tank(nutrient, 18, 52), Layout.slots(fuel, 1, 1),
 *                     Layout.progress(burn, Layout.ProgressShape.FLAME), Layout.energy(energy, 52)),
 *             Layout.playerInventory()));
 * });
 * // during mod construction:
 * HUB.register(Registrars.create(MOD_ID, Registries.MENU));
 * // when a player uses the block, on the server:
 * HUB.open(serverPlayer, hub);
 * }</pre>
 *
 * The layout is checked when the definition is built ({@link #problems}): the panel and its title tab must fit a GUI of
 * {@link LayoutPlan#FIT_WIDTH} by {@link LayoutPlan#FIT_HEIGHT}, no boxes may overlap, every slot group must be placed
 * exactly once in cells enough for it, no two groups may share a slot of their inventory, the player's inventory at
 * most once, status lines must show an enum that implements {@link MenuStatus}, and every handle must come from this
 * definition. In dev runs a problem throws {@link IllegalStateException} at once (or in {@link #register}, for a
 * definition built before Lib's construction); in a built game the definition keeps working with the problem logged.
 * Text never moves anything (see {@link Layout}), so a layout that passes in dev passes on every client.
 * <p>
 * The server and the client build the menu from the same definition and must place the same slots at the same
 * positions, so the layout and the inventory shapes must be the same on both sides: build them from constants only,
 * never from config, the side or other state that can differ between a server and its clients.
 * <p>
 * Immutable once built; any thread. Getters run on the server thread (see {@link MenuValues}).
 *
 * @param <H>
 *            the server-side object the menu shows, usually a block entity
 */
public final class MenuDefinition<H> {
    private final String modId;
    private final String name;
    private final Class<H> hostClass;
    private final String titleKey;
    private final AccentTheme theme;
    private final MenuValues<H> values;
    private final List<MenuItems<H>> items;
    private final List<MenuSlots> slots;
    private final List<Tank<H, ?>> tanks;
    private final List<Cycle<H, ?>> cycles;
    private final List<Port<H>> ports;
    private final List<Filter<H>> filters;
    private final List<SlotNotes<?>> slotNotes;
    private final Layout.@Nullable Faces sideConfig;
    private final List<MenuTab> tabs;
    private final @Nullable Label<H> label;
    private final List<MenuSlots> shiftOrder;
    private final @Nullable BiPredicate<? super H, Player> validWhile;
    private final Layout layout;
    private final LayoutPlan plan;
    private final List<String> problems;
    private @Nullable Supplier<? extends MenuType<?>> type;
    /** Whether Lib's backend has seen the problems; false for a definition built before Lib's construction. */
    private volatile boolean checked;

    private MenuDefinition(Builder<H> builder, Layout layout) {
        this.modId = builder.modId;
        this.name = builder.name;
        this.hostClass = builder.hostClass;
        this.titleKey = builder.titleKey != null ? builder.titleKey : "container." + modId + "." + name;
        this.theme = builder.theme;
        this.values = builder.values.build();
        this.items = List.copyOf(builder.items);
        this.slots = List.copyOf(builder.slots);
        this.tanks = List.copyOf(builder.tanks);
        this.cycles = List.copyOf(builder.cycles);
        this.filters = List.copyOf(builder.filters);
        this.slotNotes = List.copyOf(builder.slotNotes);
        this.sideConfig = builder.sideConfig;
        this.tabs = ordered(builder.tabs);
        this.label = builder.label;
        this.shiftOrder = List.copyOf(builder.shiftOrder);
        this.validWhile = builder.validWhile;
        this.layout = layout;
        this.plan = LayoutPlan.of(layout);
        this.ports = shown(builder.ports, builder.sideConfig, plan);
        List<String> found = new ArrayList<>(plan.problems());
        found.addAll(builder.checkLayout(plan));
        this.problems = List.copyOf(found);
    }

    /** {@code tabs} by order, ties in declaration order. */
    private static List<MenuTab> ordered(List<MenuTab> tabs) {
        List<MenuTab> sorted = new ArrayList<>(tabs);
        sorted.sort((a, b) -> Integer.compare(a.order(), b.order()));
        return List.copyOf(sorted);
    }

    /** {@code ports} with the kinds each shows in a faces node of {@code plan} or {@code side}. */
    private static <H> List<Port<H>> shown(List<Port<H>> ports, Layout.@Nullable Faces side, LayoutPlan plan) {
        int[] masks = new int[ports.size()];
        List<Layout.Faces> nodes = new ArrayList<>();
        for (LayoutPlan.Box box : plan.boxes()) {
            if (box.node() instanceof Layout.Faces faces) {
                nodes.add(faces);
            }
        }
        if (side != null) {
            nodes.add(side);
        }
        for (Layout.Faces node : nodes) {
            int index = node.port().index();
            if (index < ports.size() && ports.get(index).value() == node.port()) {
                for (ResourceType<?> kind : node.kinds()) {
                    int at = node.port().kindIndex(kind);
                    if (at >= 0) {
                        masks[index] |= 1 << at;
                    }
                }
            }
        }
        List<Port<H>> out = new ArrayList<>();
        for (int i = 0; i < masks.length; i++) {
            Port<H> port = ports.get(i);
            out.add(new Port<>(port.value(), port.port(), masks[i]));
        }
        return List.copyOf(out);
    }

    /** Builds a definition; see {@link Menus#define}. */
    static <H> MenuDefinition<H> build(String modId, String name, Class<H> hostClass, Consumer<Builder<H>> body) {
        Builder<H> builder = new Builder<>(modId, name, hostClass);
        body.accept(builder);
        builder.done = true;
        Layout layout = builder.layout;
        if (layout == null) {
            throw new IllegalStateException("Menu " + modId + ":" + name + " has no layout");
        }
        MenuDefinition<H> definition = new MenuDefinition<>(builder, layout);
        definition.checked = Menus.checked(definition);
        return definition;
    }

    /**
     * Registers the menu type as {@code modId:name} with {@code registrar} (from
     * {@code Registrars.create(modId, Registries.MENU)}) and, on a client, the screen. Once, during mod construction.
     * Checks the layout first when the definition was built before Lib's construction (see the class comment).
     *
     * @throws IllegalStateException
     *             when called twice, or in a dev run for a layout with problems
     */
    public void register(Registrar<MenuType<?>> registrar) {
        if (type != null) {
            throw new IllegalStateException("Menu " + modId + ":" + name + " registered twice");
        }
        if (!checked) {
            checked = Menus.checked(this);
        }
        type = Menus.backend().register(this, registrar);
    }

    /**
     * Opens the menu over {@code host} for {@code player}, replacing any menu the player has open. Server thread; the
     * menu type must be registered.
     */
    public void open(ServerPlayer player, H host) {
        Menus.backend().open(this, player, hostClass.cast(host));
    }

    /** What is wrong with the layout (see the class comment); empty when nothing is. */
    public List<String> problems() {
        return problems;
    }

    /** The arranged layout: the panel's size and every box. */
    public LayoutPlan plan() {
        return plan;
    }

    /** The mod that declared the menu. */
    public String modId() {
        return modId;
    }

    /** The menu's name in its mod; the menu type's id path. */
    public String name() {
        return name;
    }

    /** The lang key of the panel's title. */
    public String titleKey() {
        return titleKey;
    }

    /** The colours the screen draws in. */
    public AccentTheme theme() {
        return theme;
    }

    /** The layout as declared. */
    public Layout layout() {
        return layout;
    }

    /** The registered menu type; throws {@link IllegalStateException} before {@link #register}. */
    @ApiStatus.Internal
    public Supplier<? extends MenuType<?>> type() {
        Supplier<? extends MenuType<?>> registered = type;
        if (registered == null) {
            throw new IllegalStateException("Menu " + modId + ":" + name + " is not registered");
        }
        return registered;
    }

    /** The host's type. */
    @ApiStatus.Internal
    public Class<H> hostClass() {
        return hostClass;
    }

    /** The synced values, in declaration order. */
    @ApiStatus.Internal
    public MenuValues<H> values() {
        return values;
    }

    /** The inventories, in declaration order. */
    @ApiStatus.Internal
    public List<MenuItems<H>> items() {
        return items;
    }

    /** The slot groups, in declaration order. */
    @ApiStatus.Internal
    public List<MenuSlots> slots() {
        return slots;
    }

    /** The tanks, in declaration order (the bucket click ids of the fluid tanks follow it). */
    @ApiStatus.Internal
    public List<Tank<H, ?>> tanks() {
        return tanks;
    }

    /** The cycle actions, in declaration order (their button ids follow it). */
    @ApiStatus.Internal
    public List<Cycle<H, ?>> cycles() {
        return cycles;
    }

    /** The port values, in declaration order (their button ids follow it). */
    @ApiStatus.Internal
    public List<Port<H>> ports() {
        return ports;
    }

    /** The item filters, in declaration order (their button ids follow it). */
    @ApiStatus.Internal
    public List<Filter<H>> filters() {
        return filters;
    }

    /** The slot notes, in declaration order; empty when the definition declares none. */
    @ApiStatus.Experimental
    public List<SlotNotes<?>> slotNotes() {
        return slotNotes;
    }

    /** The faces node the side config tab shows, when {@link Builder#sideConfig} declared one. */
    @ApiStatus.Internal
    public Optional<Layout.Faces> sideConfig() {
        return Optional.ofNullable(sideConfig);
    }

    /**
     * The declared side tabs in column order (by {@link MenuTab#order()}, ties in declaration order), the side config
     * tab included; empty when the definition declares none. The screen shows those {@link MenuTab#present} now.
     */
    public List<MenuTab> tabs() {
        return tabs;
    }

    /** The slot group of the upgrades tab, which sits in its flyout instead of the layout; empty for none. */
    public Optional<MenuSlots> upgradeSlots() {
        for (MenuTab tab : tabs) {
            if (tab.content() instanceof MenuTab.Upgrades upgrades) {
                return Optional.of(upgrades.slots());
            }
        }
        return Optional.empty();
    }

    /** The label tab's value and setter, when {@link Builder#labelTab} declared one. */
    @ApiStatus.Internal
    public Optional<Label<H>> label() {
        return Optional.ofNullable(label);
    }

    /** Where shift-clicked player stacks go, in order. */
    @ApiStatus.Internal
    public List<MenuSlots> shiftOrder() {
        return shiftOrder;
    }

    /** The test for whether the menu stays open, when the definition sets one. */
    @ApiStatus.Internal
    public Optional<BiPredicate<? super H, Player>> validWhile() {
        return Optional.ofNullable(validWhile);
    }

    /**
     * A declared tank: its value handle, kind and the getter of the host's tank.
     *
     * @param value
     *            the synced value
     * @param kind
     *            the tank's resource type
     * @param tank
     *            the host's tank
     * @param buckets
     *            whether clicks with a fluid container fill or drain it: fluid tanks declared with
     *            {@link Builder#tank(Function)}, whose getter returns a {@link FluidTank}
     */
    @ApiStatus.Internal
    public record Tank<H, K>(TankValue value, ResourceType<K> kind, Function<? super H, ? extends ResourceTank<K>> tank,
            boolean buckets) {
    }

    /**
     * A declared cycle action: its handle and the setter it calls on the server.
     *
     * @param action
     *            the handle
     * @param setter
     *            sets the host's value to a choice
     */
    @ApiStatus.Internal
    public record Cycle<H, E extends Enum<E> & MenuChoice>(CycleAction<E> action,
            BiConsumer<? super H, ? super E> setter) {
        /**
         * Hands the choice with {@code ordinal} to the setter; returns false and does nothing for an ordinal that is no
         * constant of the enum or no choice of the action. Server thread.
         */
        public boolean apply(H host, int ordinal) {
            List<E> constants = action.constants();
            if (ordinal < 0 || ordinal >= constants.size() || !action.offers(constants.get(ordinal))) {
                return false;
            }
            setter.accept(host, constants.get(ordinal));
            return true;
        }
    }

    /**
     * A declared label tab's value and the setter it calls on the server.
     *
     * @param value
     *            the handle
     * @param getter
     *            the host's label
     * @param setter
     *            keeps a new label on the host
     */
    @ApiStatus.Internal
    public record Label<H>(LabelValue value, Function<? super H, MachineLabel> getter,
            BiConsumer<? super H, MachineLabel> setter) {
        /**
         * Hands {@code wanted}, cleaned again, to the setter unless the host has that label already; returns whether it
         * did. Server thread.
         */
        public boolean apply(H host, MachineLabel wanted) {
            MachineLabel clean = MachineLabel.of(wanted.text(), wanted.colour());
            if (clean.equals(getter.apply(host))) {
                return false;
            }
            setter.accept(host, clean);
            return true;
        }
    }

    /**
     * A declared port value: its handle, the getter of the host's port and which of its kinds a faces node shows.
     *
     * @param value
     *            the handle
     * @param port
     *            the host's port
     * @param shown
     *            bit {@code k} set when the kind at position {@code k} of the value is in a faces node of the layout or
     *            the side config tab; clicks on other kinds are ignored
     */
    @ApiStatus.Internal
    public record Port<H>(PortValue value, Function<? super H, ? extends TransferPort> port, int shown) {
        /** The face number that stands for all six faces in {@link #apply}. */
        public static final int ALL_FACES = 6;

        /**
         * Sets {@code face} ({@link #ALL_FACES} for all six) of the kind at {@code kind} (its position in the value's
         * kinds) to the mode with id {@code mode} on the host's port. Returns false and changes nothing for a kind
         * index, face or mode id out of range, a kind no faces node shows, or a mode the port does not allow for that
         * kind; true otherwise, also when the face already had that mode (nothing changes then). Server thread.
         */
        public boolean apply(H host, int kind, int face, int mode) {
            List<ResourceType<?>> kinds = value.kinds();
            Optional<PortFaceMode> asked = PortFaceMode.byId(mode);
            if (kind < 0 || kind >= kinds.size() || (shown & (1 << kind)) == 0 || face < 0 || face > ALL_FACES
                    || asked.isEmpty()) {
                return false;
            }
            TransferPort target = port.apply(host);
            ResourceType<?> resource = kinds.get(kind);
            if (!target.allowed(resource).contains(asked.get())) {
                return false;
            }
            PortSettings settings = target.settings();
            boolean changed = false;
            for (int f = face == ALL_FACES ? 0 : face; f <= (face == ALL_FACES ? 5 : face); f++) {
                Direction direction = Direction.from3DDataValue(f);
                if (settings.mode(resource, direction) != asked.get()) {
                    settings = settings.withMode(resource, direction, asked.get());
                    changed = true;
                }
            }
            if (changed) {
                target.setSettings(settings);
            }
            return true;
        }
    }

    /**
     * A declared item filter: its handle, the getter of the host's filter and the setter that takes an edited one.
     *
     * @param value
     *            the handle
     * @param getter
     *            the host's filter
     * @param setter
     *            stores an edited filter on the host
     */
    @ApiStatus.Internal
    public record Filter<H>(FilterValue value, Function<? super H, SlotFilter<ItemKey>> getter,
            BiConsumer<? super H, SlotFilter<ItemKey>> setter) {
        /** Sets ghost slot {@code op} to the carried item. */
        public static final int SET = 0;
        /** Clears ghost slot {@code op - CLEAR}. */
        public static final int CLEAR = 64;
        /** Clears tag slot {@code op - CLEAR_TAG}. */
        public static final int CLEAR_TAG = 128;
        /** Allow mode. */
        public static final int ALLOW = 192;
        /** Deny mode. */
        public static final int DENY = 193;
        /** Components off. */
        public static final int COMPONENTS_OFF = 194;
        /** Components on. */
        public static final int COMPONENTS_ON = 195;
        /** Sets tag slot {@code t} to tag {@code i} of the carried item: {@code SET_TAG + t * MAX_TAG_CHOICES + i}. */
        public static final int SET_TAG = 256;

        /**
         * Applies edit {@code op} (see the constants) with {@code carried} the server's copy of the carried stack.
         * Returns false and changes nothing for an op outside the declared shape, a set with an empty hand, a tag
         * position past the carried item's tags, an item refused by {@link #stored}, or a host filter of another shape;
         * true otherwise, also when the edit changes nothing (the setter is then not called). Server thread.
         */
        public boolean apply(H host, int op, ItemStack carried, RegistryAccess registries) {
            SlotFilter<ItemKey> current = getter.apply(host);
            if (!current.hasShape(value.slots(), value.tags())) {
                return false;
            }
            SlotFilter<ItemKey> next = edit(current, op, carried, registries);
            if (next == null) {
                return false;
            }
            if (!next.equals(current)) {
                setter.accept(host, next);
            }
            return true;
        }

        /**
         * Names {@code key} in ghost slot {@code slot}, as a recipe viewer's drag asks; false for a slot outside the
         * shape, a key refused by {@link #stored} or a host filter of another shape. Server thread.
         */
        public boolean drop(H host, int slot, ItemKey key, RegistryAccess registries) {
            SlotFilter<ItemKey> current = getter.apply(host);
            if (slot < 0 || slot >= value.slots() || !current.hasShape(value.slots(), value.tags())) {
                return false;
            }
            ItemKey kept = stored(current, key, registries);
            if (kept == null) {
                return false;
            }
            SlotFilter<ItemKey> next = current.withKey(slot, kept);
            if (!next.equals(current)) {
                setter.accept(host, next);
            }
            return true;
        }

        /**
         * What a ghost slot keeps of {@code key}, so a client cannot bloat saves and syncs: the plain item while
         * {@code current} ignores components, else the key itself unless its encoded components take more than
         * {@link FilterValue#MAX_COMPONENT_BYTES} (null: refused).
         */
        public static @Nullable ItemKey stored(SlotFilter<ItemKey> current, ItemKey key, RegistryAccess registries) {
            if (!current.matchComponents() || !key.hasComponents()) {
                return key.hasComponents() ? ItemKey.of(key.item()) : key;
            }
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
            try {
                DataComponentPatch.STREAM_CODEC.encode(buf, key.components());
                return buf.writerIndex() <= FilterValue.MAX_COMPONENT_BYTES ? key : null;
            } finally {
                buf.release();
            }
        }

        private @Nullable SlotFilter<ItemKey> edit(SlotFilter<ItemKey> current, int op, ItemStack carried,
                RegistryAccess registries) {
            int slots = value.slots();
            int tags = value.tags();
            if (op < SET) {
                return null;
            }
            if (op < CLEAR) {
                if (op >= slots || carried.isEmpty()) {
                    return null;
                }
                ItemKey kept = stored(current, ItemKey.of(carried), registries);
                return kept == null ? null : current.withKey(op, kept);
            }
            if (op < CLEAR_TAG) {
                return op - CLEAR < slots ? current.withoutKey(op - CLEAR) : null;
            }
            if (op < ALLOW) {
                return op - CLEAR_TAG < tags ? current.withoutTag(op - CLEAR_TAG) : null;
            }
            switch (op) {
                case ALLOW -> {
                    return current.withMode(PortFilter.Mode.ALLOW);
                }
                case DENY -> {
                    return current.withMode(PortFilter.Mode.DENY);
                }
                case COMPONENTS_OFF -> {
                    return current.withMatchComponents(false);
                }
                case COMPONENTS_ON -> {
                    return current.withMatchComponents(true);
                }
                default -> {
                }
            }
            if (op < SET_TAG) {
                return null;
            }
            int slot = (op - SET_TAG) / FilterValue.MAX_TAG_CHOICES;
            int choice = (op - SET_TAG) % FilterValue.MAX_TAG_CHOICES;
            if (slot >= tags) {
                return null;
            }
            List<ResourceLocation> choices = FilterValue.tagChoices(carried);
            return choice < choices.size() ? current.withTag(slot, choices.get(choice)) : null;
        }
    }

    /**
     * Collects a definition inside {@link Menus#define}; every method returns a handle for the layout (or nothing).
     * Usable only inside that call; not thread-safe.
     */
    public static final class Builder<H> {
        private final String modId;
        private final String name;
        private final Class<H> hostClass;
        private static final int SIDE_TAB_COLUMN = SideTabLayout.COLUMN;
        private static final int FLYOUT_PAD = SideTabLayout.PAD;
        private static final int FLYOUT_TITLE = SideTabLayout.TITLE;
        private static final PortFaceMode[] MODES = PortFaceMode.values();
        private static final List<RedstoneMode> REDSTONE_CHOICES = List.of(RedstoneMode.IGNORE,
                RedstoneMode.WITH_SIGNAL, RedstoneMode.WITHOUT_SIGNAL);
        private static final List<RedstoneMode> REDSTONE_PULSE_CHOICES = List.of(RedstoneMode.values());
        private static final TabIcon SIDES_ICON = TabIcon.glyph("..###..", "..#.#..", "###.###", "#.....#", "###.###",
                "..#.#..", "..###..");
        private static final TabIcon REDSTONE_ICON = TabIcon.item(() -> Items.REDSTONE);
        private static final TabIcon UPGRADES_ICON = TabIcon
                .sprite(ResourceLocation.fromNamespaceAndPath("maxtech_lib", "accent/icon_bolt"), 12, 12);
        private static final TabIcon GUIDE_ICON = TabIcon.item(() -> Items.BOOK);
        private static final TabIcon LABEL_ICON = TabIcon.item(() -> Items.NAME_TAG);
        private static final String SIDES_KEY = "gui.maxtech_lib.faces.tab";
        private static final String REDSTONE_KEY = "gui.maxtech_lib.tab.redstone";
        private static final String REDSTONE_ROW_KEY = "gui.maxtech_lib.tab.redstone.mode";
        private static final String OVERFLOW_ROW_KEY = "gui.maxtech_lib.tab.redstone.overflow";
        private static final String UPGRADES_KEY = "gui.maxtech_lib.tab.upgrades";
        private static final String GUIDE_KEY = "gui.maxtech_lib.tab.guide";
        private static final String LABEL_KEY = "gui.maxtech_lib.tab.label";
        private final MenuValues.Builder<H> values = MenuValues.builder();
        private final List<MenuItems<H>> items = new ArrayList<>();
        private final List<MenuSlots> slots = new ArrayList<>();
        private final List<Tank<H, ?>> tanks = new ArrayList<>();
        private final List<Cycle<H, ?>> cycles = new ArrayList<>();
        private final List<Port<H>> ports = new ArrayList<>();
        private final List<Filter<H>> filters = new ArrayList<>();
        private final List<SlotNotes<?>> slotNotes = new ArrayList<>();
        private Layout.@Nullable Faces sideConfig;
        private final List<MenuTab> tabs = new ArrayList<>();
        private @Nullable MenuSlots upgradeGroup;
        private @Nullable Label<H> label;
        private final List<MenuSlots> shiftOrder = new ArrayList<>();
        private final Set<Object> handles = Collections.newSetFromMap(new IdentityHashMap<>());
        private @Nullable String titleKey;
        private AccentTheme theme = AccentTheme.LIB;
        private @Nullable BiPredicate<? super H, Player> validWhile;
        private @Nullable Layout layout;
        private boolean done;

        private Builder(String modId, String name, Class<H> hostClass) {
            this.modId = Objects.requireNonNull(modId, "modId");
            this.name = Objects.requireNonNull(name, "name");
            this.hostClass = Objects.requireNonNull(hostClass, "hostClass");
        }

        /**
         * An inventory of the host: {@code getter} returns its {@link ItemSlots}, built from {@code shape}, which the
         * client menu builds its empty copy from. The definition keeps a copy of {@code shape} as it is now.
         */
        public MenuItems<H> items(Function<? super H, ItemSlots> getter, ItemSlots.Builder shape) {
            checkOpen();
            MenuItems<H> handle = new MenuItems<>(items.size(), getter, shape.copy());
            items.add(handle);
            return handle;
        }

        /**
         * Menu slots for slots {@code from} (inclusive) to {@code to} (exclusive) of {@code inventory}. The menu adds
         * groups in declaration order, then the player's inventory.
         */
        public MenuSlots slots(MenuItems<H> inventory, int from, int to) {
            checkOpen();
            if (!items.contains(inventory)) {
                throw new IllegalArgumentException("Inventory from another menu definition");
            }
            if (from < 0 || to > inventory.size() || from >= to) {
                throw new IndexOutOfBoundsException("Slots " + from + " to " + to + " of " + inventory.size());
            }
            MenuSlots handle = new MenuSlots(slots.size(), inventory, from, to);
            slots.add(handle);
            handles.add(handle);
            return handle;
        }

        /**
         * A fluid tank of the host, synced and clickable: a click with a fluid container fills the container from the
         * tank or empties it into the tank. A fluid that no longer loads shows as unknown with its amount.
         */
        public TankValue tank(Function<? super H, FluidTank> getter) {
            return addTank(ResourceTypes.FLUID, getter, true);
        }

        /**
         * A tank of the host holding resources of {@code kind}, synced; unknown contents show as unknown with their
         * amount. Clicks on it do nothing (only fluid tanks take container clicks); the host's tank must be of
         * {@code kind}, checked when the menu first reads it.
         */
        public <K> TankValue tank(ResourceType<K> kind, Function<? super H, ? extends ResourceTank<K>> getter) {
            return addTank(Objects.requireNonNull(kind, "kind"), getter, false);
        }

        private <K> TankValue addTank(ResourceType<K> kind, Function<? super H, ? extends ResourceTank<K>> getter,
                boolean buckets) {
            checkOpen();
            TankValue handle = values.tank(kind, getter);
            tanks.add(new Tank<>(handle, kind, getter, buckets));
            handles.add(handle);
            return handle;
        }

        /** The host's energy buffer, synced as stored and capacity in MU. */
        public EnergyValue energy(Function<? super H, EnergyEndpoint> getter) {
            checkOpen();
            EnergyValue handle = values.energy(host -> getter.apply(host).stored(),
                    host -> getter.apply(host).capacity());
            handles.add(handle);
            return handle;
        }

        /** Work done and work in total, in ticks (the screen shows seconds left at 20 ticks a second). */
        public ProgressValue progress(ToLongFunction<? super H> current, ToLongFunction<? super H> total) {
            checkOpen();
            ProgressValue handle = values.progress(current, total);
            handles.add(handle);
            return handle;
        }

        /** An enum constant; {@link Layout#status} shows one that implements {@link MenuStatus}. */
        public <E extends Enum<E>> EnumValue<E> enumValue(Class<E> type, Function<? super H, E> getter) {
            checkOpen();
            EnumValue<E> handle = values.enumValue(type, getter);
            handles.add(handle);
            return handle;
        }

        /** A whole number, synced for the screen; {@link Layout#value} shows it in a text. */
        public IntValue intValue(ToIntFunction<? super H> getter) {
            checkOpen();
            IntValue handle = values.intValue(getter);
            handles.add(handle);
            return handle;
        }

        /**
         * A server action that sets {@code value} from the screen: a {@link Layout#cycleButton} over the returned
         * handle steps through the enum's constants, and the server calls {@code setter} with the choice a player
         * clicked to (see {@link CycleAction}). The setter runs on the server thread with a constant of the enum, never
         * null; it may refuse a choice by leaving the host as it is, and the screen then keeps showing the host's
         * value. It should save the host ({@code setChanged}) and wake whatever the value controls.
         *
         * @throws IllegalArgumentException
         *             for a value of another definition, or an enum of more than {@link CycleAction#MAX_CHOICES}
         *             constants
         */
        public <E extends Enum<E> & MenuChoice> CycleAction<E> cycle(EnumValue<E> value,
                BiConsumer<? super H, ? super E> setter) {
            return addCycle(value, null, setter);
        }

        /**
         * Like {@link #cycle(EnumValue, BiConsumer)}, but the button steps only through {@code choices} (in the enum's
         * order) and the server refuses every other constant before the setter sees it. A host value that is no choice
         * still shows; the next click asks for the first choice.
         *
         * @throws IllegalArgumentException
         *             as for {@link #cycle(EnumValue, BiConsumer)}, and for no choices
         */
        public <E extends Enum<E> & MenuChoice> CycleAction<E> cycle(EnumValue<E> value, List<E> choices,
                BiConsumer<? super H, ? super E> setter) {
            return addCycle(value, Objects.requireNonNull(choices, "choices"), setter);
        }

        private <E extends Enum<E> & MenuChoice> CycleAction<E> addCycle(EnumValue<E> value, @Nullable List<E> choices,
                BiConsumer<? super H, ? super E> setter) {
            checkOpen();
            if (!handles.contains(value)) {
                throw new IllegalArgumentException("Enum value from another menu definition");
            }
            CycleAction<E> handle = new CycleAction<>(cycles.size(), value, choices);
            cycles.add(new Cycle<>(handle, Objects.requireNonNull(setter, "setter")));
            handles.add(handle);
            return handle;
        }

        /**
         * The host's transfer port, synced for {@link Layout#faces} and {@link #sideConfig}: per kind of {@code kinds}
         * its face modes and the modes the kind allows, the host's facing and, for a block entity host, its block state
         * and position for the preview and the neighbours on the face buttons. The facing is the block state's vanilla
         * {@code BlockStateProperties.HORIZONTAL_FACING} or {@code FACING} property when the host is a block entity
         * whose block has one (other facing properties are not detected), and none otherwise (faces are then named
         * absolutely); {@link #port(Function, Function, ResourceType...)} takes it from the host instead.
         * <p>
         * A click on a face names the mode it asks for, so a click the server sees twice sets the same mode twice. The
         * server sets it through {@link TransferPort#setSettings} only when the port allows that mode for the kind
         * ({@link TransferPort#allowed}) and ignores every other click; the port's settings listener runs as for a
         * wrench. Clicks on a kind that no faces node shows are ignored too. Kinds are fixed here, since the client
         * menu has no port to ask.
         *
         * @throws IllegalArgumentException
         *             for no kinds, a kind twice or more than {@link PortValue#MAX_KINDS} kinds
         */
        @ApiStatus.Experimental
        public PortValue port(Function<? super H, ? extends TransferPort> port, ResourceType<?>... kinds) {
            return addPort(port, Builder::facingOf, kinds);
        }

        /**
         * Like {@link #port(Function, ResourceType...)}, with the facing from {@code facing} (empty for none; must not
         * return null, and should return a kept {@code Optional}: it is read every tick).
         */
        @ApiStatus.Experimental
        public PortValue port(Function<? super H, ? extends TransferPort> port,
                Function<? super H, Optional<Direction>> facing, ResourceType<?>... kinds) {
            Objects.requireNonNull(facing, "facing");
            return addPort(port, host -> {
                Optional<Direction> direction = facing.apply(host);
                return direction.isPresent() ? direction.get().get3DDataValue() : PortValue.NO_FACING;
            }, kinds);
        }

        private PortValue addPort(Function<? super H, ? extends TransferPort> port, ToIntFunction<? super H> facing,
                ResourceType<?>[] kinds) {
            checkOpen();
            Objects.requireNonNull(port, "port");
            List<ResourceType<?>> list = List.of(kinds);
            if (list.isEmpty() || list.size() > PortValue.MAX_KINDS || Set.copyOf(list).size() != list.size()) {
                throw new IllegalArgumentException(
                        "A port value needs 1 to " + PortValue.MAX_KINDS + " distinct kinds, got " + list);
            }
            IntValue facingValue = values.intValue(facing);
            IntValue block = values.intValue(Builder::blockOf);
            LongValue pos = values.longValue(Builder::posOf);
            IntValue[] faces = new IntValue[list.size()];
            IntValue[] allowed = new IntValue[list.size()];
            for (int i = 0; i < faces.length; i++) {
                ResourceType<?> kind = list.get(i);
                faces[i] = values.intValue(host -> port.apply(host).settings().faces(kind));
                allowed[i] = values.intValue(host -> allowedMask(port.apply(host).allowed(kind)));
            }
            PortValue handle = new PortValue(ports.size(), list, facingValue, block, pos, faces, allowed);
            ports.add(new Port<>(handle, port, 0));
            handles.add(handle);
            return handle;
        }

        /**
         * The host's item filter, synced and editable from the screen: a {@link Layout#filter} node over the returned
         * handle shows its {@code slots} ghost slots and {@code tags} tag slots with an allow/deny and a components
         * toggle. {@code getter} returns the host's {@link SlotFilter} of exactly that shape (kept in a field; it is
         * read every tick, and a filter of another shape throws {@link IllegalStateException} there);
         * {@link SlotFilter#codec SlotFilter.codec(ResourceTypes.ITEM, slots, tags)} saves it.
         * <p>
         * No real item ever moves. A click on a ghost slot with an item on the cursor names that item in the slot (with
         * its components only while the filter matches them, and only up to {@link FilterValue#MAX_COMPONENT_BYTES}); a
         * right click or a click with an empty hand clears it. A click on a tag slot with an item names the next of the
         * item's tags ({@link FilterValue#tagChoices}; a right click the previous); with an empty hand it clears the
         * slot. Each click names its result (slot and item, or tag position), so a click the server sees twice sets the
         * same thing twice. The server reads the carried item from its own copy of the cursor, refuses slots outside
         * the shape and tag positions past the item's tags, and only then calls {@code setter} with the edited filter,
         * on the server thread; the setter should keep it, save the host ({@code setChanged}) and wake what the filter
         * controls. A recipe viewer's drag (JEI, when installed) names the dragged item in a ghost slot the same way.
         *
         * @throws IllegalArgumentException
         *             for a shape outside 0 to {@link SlotFilter#MAX_SLOTS} ghost slots and 0 to
         *             {@link SlotFilter#MAX_TAGS} tag slots, no slot at all, or more than
         *             {@link FilterValue#MAX_FILTERS} filters
         */
        @ApiStatus.Experimental
        public FilterValue filter(int slots, int tags, Function<? super H, SlotFilter<ItemKey>> getter,
                BiConsumer<? super H, SlotFilter<ItemKey>> setter) {
            checkOpen();
            Objects.requireNonNull(getter, "getter");
            Objects.requireNonNull(setter, "setter");
            if (slots < 0 || slots > SlotFilter.MAX_SLOTS || tags < 0 || tags > SlotFilter.MAX_TAGS
                    || slots + tags == 0) {
                throw new IllegalArgumentException("A filter has 0 to " + SlotFilter.MAX_SLOTS + " slots and 0 to "
                        + SlotFilter.MAX_TAGS + " tag slots, at least one in all; got " + slots + " and " + tags);
            }
            if (filters.size() >= FilterValue.MAX_FILTERS) {
                throw new IllegalArgumentException("More than " + FilterValue.MAX_FILTERS + " filters");
            }
            FilterValue handle = values.filter(filters.size(), slots, tags, getter);
            filters.add(new Filter<>(handle, getter, setter));
            handles.add(handle);
            return handle;
        }

        /**
         * Adds the standard side config tab: a side tab whose flyout shows {@link Layout#faces} of {@code port} for
         * {@code kinds} (every kind of {@code port} when none are given). At most one per definition. The screen
         * centres the panel, the tab column and the flyout together; the three must fit a GUI of
         * {@link LayoutPlan#FIT_WIDTH} by {@link LayoutPlan#FIT_HEIGHT} side by side (three kinds do beside a 176 wide
         * panel), and the definition reports a problem otherwise.
         *
         * @throws IllegalArgumentException
         *             for a port value of another definition
         * @throws IllegalStateException
         *             when called twice
         */
        @ApiStatus.Experimental
        public void sideConfig(PortValue port, ResourceType<?>... kinds) {
            sidesTab(0, port, kinds);
        }

        /**
         * The ready-made sides tab: the side config tab of {@link #sideConfig} at {@code order} in the tab column.
         * Returns the tab.
         *
         * @throws IllegalArgumentException
         *             for a port value of another definition
         * @throws IllegalStateException
         *             when the definition has a side config tab already
         */
        @ApiStatus.Experimental
        public MenuTab sidesTab(int order, PortValue port, ResourceType<?>... kinds) {
            checkOpen();
            if (!handles.contains(port)) {
                throw new IllegalArgumentException("Port value from another menu definition");
            }
            if (sideConfig != null) {
                throw new IllegalStateException("Menu " + modId + ":" + name + " has a side config tab already");
            }
            Layout.Faces faces = (Layout.Faces) Layout.faces(port, kinds);
            sideConfig = faces;
            return addTab(new MenuTab(order, SIDES_ICON, SIDES_KEY, new MenuTab.Sides(faces), null));
        }

        /**
         * A side tab of settings rows at {@code order} in the tab column, showing {@code icon} with the text of
         * {@code titleKey} as tooltip and flyout title; {@code rows} adds its section headers and rows (machine
         * settings layout C, see {@link MenuTab.Setting}). Each row's action must be this definition's (from
         * {@link #cycle}, {@link #toggle} or {@link #redstone}); the definition reports a problem otherwise. A tab with
         * no row besides headers does not show. Returns the tab.
         */
        @ApiStatus.Experimental
        public MenuTab tab(int order, TabIcon icon, String titleKey, Consumer<MenuTab.RowsBuilder> rows) {
            checkOpen();
            MenuTab.RowsBuilder builder = new MenuTab.RowsBuilder();
            rows.accept(builder);
            return addTab(new MenuTab(order, icon, titleKey, new MenuTab.Rows(builder.rows()), builder.changed()));
        }

        /**
         * A boolean of the host as a toggle: a cycle action over {@link OnOff} for a row of {@link #tab}. The server
         * calls {@code setter} with the value a click asks for, on the server thread; it should save the host and may
         * refuse by leaving it as it is.
         */
        @ApiStatus.Experimental
        public CycleAction<OnOff> toggle(Predicate<? super H> getter, BiConsumer<? super H, Boolean> setter) {
            Objects.requireNonNull(getter, "getter");
            Objects.requireNonNull(setter, "setter");
            EnumValue<OnOff> value = enumValue(OnOff.class, host -> OnOff.of(getter.test(host)));
            return cycle(value, (host, choice) -> setter.accept(host, choice.on()));
        }

        /**
         * The host's redstone mode as a cycle action for a row of {@link #tab}, offering Ignore, With signal and
         * Without signal (owner decision 2026-12-08); the server refuses Pulse from it and sets a choice through
         * {@link RedstoneControl#setMode}, which saves the host and wakes its process. {@code control} must not return
         * null.
         */
        @ApiStatus.Experimental
        public CycleAction<RedstoneMode> redstone(Function<? super H, RedstoneControl> control) {
            return redstone(control, false);
        }

        /**
         * Like {@link #redstone(Function)}, and with {@code pulse} also offering Pulse, for hosts whose control is
         * built with pulses ({@link RedstoneControl#offersPulse()}); a control without them refuses it.
         */
        @ApiStatus.Experimental
        public CycleAction<RedstoneMode> redstone(Function<? super H, RedstoneControl> control, boolean pulse) {
            Objects.requireNonNull(control, "control");
            EnumValue<RedstoneMode> value = enumValue(RedstoneMode.class, host -> control.apply(host).mode());
            return cycle(value, pulse ? REDSTONE_PULSE_CHOICES : REDSTONE_CHOICES,
                    (host, mode) -> control.apply(host).setMode(mode));
        }

        /**
         * The host's {@link PulseOverflow} (Drop or Queue) as a cycle action for a row of {@link #tab}, set through
         * {@link RedstoneControl#setOverflow}, which saves the host. {@code control} must not return null.
         */
        @ApiStatus.Experimental
        public CycleAction<PulseOverflow> pulseOverflow(Function<? super H, RedstoneControl> control) {
            Objects.requireNonNull(control, "control");
            EnumValue<PulseOverflow> value = enumValue(PulseOverflow.class, host -> control.apply(host).overflow());
            return cycle(value, (host, overflow) -> control.apply(host).setOverflow(overflow));
        }

        /**
         * The ready-made redstone tab at {@code order} without Pulse: one row of {@link #redstone(Function)}, with the
         * accent dot while the mode is not Ignore. Returns the row's action.
         */
        @ApiStatus.Experimental
        public CycleAction<RedstoneMode> redstoneTab(int order, Function<? super H, RedstoneControl> control) {
            return redstoneTab(order, control, false);
        }

        /**
         * The ready-made redstone tab at {@code order}: a row of {@link #redstone(Function, boolean)} and, with
         * {@code pulse}, a row of {@link #pulseOverflow} below it that can be used only while the mode is Pulse (the
         * server refuses it otherwise). The tab carries the accent dot while the mode is not Ignore or the overflow is
         * not Drop. Returns the mode row's action; the overflow row's is in the tab's rows ({@link #tabs()}).
         */
        @ApiStatus.Experimental
        public CycleAction<RedstoneMode> redstoneTab(int order, Function<? super H, RedstoneControl> control,
                boolean pulse) {
            CycleAction<RedstoneMode> action = redstone(control, pulse);
            EnumValue<RedstoneMode> value = action.value();
            if (!pulse) {
                tab(order, REDSTONE_ICON, REDSTONE_KEY, rows -> rows.row(REDSTONE_ROW_KEY, action)
                        .changedWhen(values -> values.get(value) != RedstoneMode.IGNORE));
                return action;
            }
            CycleAction<PulseOverflow> overflow = pulseOverflow(control);
            EnumValue<PulseOverflow> overflowValue = overflow.value();
            tab(order, REDSTONE_ICON, REDSTONE_KEY,
                    rows -> rows.row(REDSTONE_ROW_KEY, action)
                            .row(OVERFLOW_ROW_KEY, overflow, values -> values.get(value) == RedstoneMode.PULSE)
                            .changedWhen(values -> values.get(value) != RedstoneMode.IGNORE
                                    || values.get(overflowValue) != PulseOverflow.DROP));
            return action;
        }

        /**
         * The ready-made upgrades tab at {@code order}: slots {@code from} (inclusive) to {@code to} (exclusive) of
         * {@code inventory} as upgrade card slots in its flyout, placed by {@link SideTabLayout#slotX} and
         * {@link SideTabLayout#slotY} and never in the layout. They show only while the flyout is open right of the
         * panel and take what the inventory's slots take. Name the group in {@link #shiftClick} so shift-clicks put
         * cards in, and give it {@link #slotNotes} to grey out cards the host does not use (such as unresearched ones),
         * with the note's line in the item's tooltip. The tab carries the accent dot while a slot holds a card. Returns
         * the slot group.
         *
         * @throws IllegalStateException
         *             when the definition has an upgrades tab already
         */
        @ApiStatus.Experimental
        public MenuSlots upgradesTab(int order, MenuItems<H> inventory, int from, int to) {
            checkOpen();
            if (upgradeGroup != null) {
                throw new IllegalStateException("Menu " + modId + ":" + name + " has an upgrades tab already");
            }
            MenuSlots group = slots(inventory, from, to);
            upgradeGroup = group;
            addTab(new MenuTab(order, UPGRADES_ICON, UPGRADES_KEY, new MenuTab.Upgrades(group), null));
            return group;
        }

        /**
         * The ready-made guide tab at {@code order}: a button that opens page {@code page}
         * ({@code namespace:path/page.md}) of the GuideME guide {@code guide}, with no flyout. It shows only while that
         * guide has that page on the client. Returns the tab.
         */
        @ApiStatus.Experimental
        public MenuTab guideTab(int order, ResourceLocation guide, ResourceLocation page) {
            checkOpen();
            return addTab(new MenuTab(order, GUIDE_ICON, GUIDE_KEY,
                    new MenuTab.Guide(Objects.requireNonNull(guide, "guide"), Objects.requireNonNull(page, "page")),
                    null));
        }

        /**
         * The ready-made label tab at {@code order}: Lib's label flyout (text and dye colour) over the host's
         * {@link MachineLabel}, synced. Each finished edit (Enter, a colour pick, closing the flyout or the screen)
         * travels to the server once, which cleans it ({@link MachineLabel#of}) and, while the player may still use the
         * menu and the label differs, calls {@code setter} on the server thread; the setter should keep it and save the
         * host. An edit not handed over yet when the server closes the menu (the block broken, the player out of reach)
         * arrives after the menu is gone and is lost. Keep the label when the block breaks with
         * {@link MachineLabel#writeTo} and {@link MachineLabel#readFrom}. The tab carries the accent dot while there is
         * a label. {@code getter} must not return null. Returns the label's value.
         *
         * @throws IllegalStateException
         *             when the definition has a label tab already
         */
        @ApiStatus.Experimental
        public LabelValue labelTab(int order, Function<? super H, MachineLabel> getter,
                BiConsumer<? super H, MachineLabel> setter) {
            checkOpen();
            Objects.requireNonNull(getter, "getter");
            Objects.requireNonNull(setter, "setter");
            if (label != null) {
                throw new IllegalStateException("Menu " + modId + ":" + name + " has a label tab already");
            }
            LabelValue value = values.label(getter);
            handles.add(value);
            label = new Label<>(value, getter, setter);
            addTab(new MenuTab(order, LABEL_ICON, LABEL_KEY, new MenuTab.Label(value),
                    shown -> !shown.label(value).isEmpty()));
            return value;
        }

        private MenuTab addTab(MenuTab tab) {
            tabs.add(tab);
            return tab;
        }

        /** The facing of a block entity host, or {@link PortValue#NO_FACING}; read every tick, so no lookups. */
        private static int facingOf(Object host) {
            if (host instanceof BlockEntity entity) {
                BlockState state = entity.getBlockState();
                if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                    return state.getValue(BlockStateProperties.HORIZONTAL_FACING).get3DDataValue();
                }
                if (state.hasProperty(BlockStateProperties.FACING)) {
                    return state.getValue(BlockStateProperties.FACING).get3DDataValue();
                }
            }
            return PortValue.NO_FACING;
        }

        /** The block state id of a block entity host, or {@link PortValue#NO_BLOCK}. */
        private static int blockOf(Object host) {
            return host instanceof BlockEntity entity ? Block.getId(entity.getBlockState()) : PortValue.NO_BLOCK;
        }

        /** The packed position of a block entity host, or 0 (read only with a block, {@link PortValue#pos}). */
        private static long posOf(Object host) {
            return host instanceof BlockEntity entity ? entity.getBlockPos().asLong() : 0L;
        }

        /** {@code allowed} as a bit mask by mode id, without iterating the set (read every tick). */
        private static int allowedMask(Set<PortFaceMode> allowed) {
            int mask = 0;
            for (PortFaceMode mode : MODES) {
                if (allowed.contains(mode)) {
                    mask |= 1 << mode.id();
                }
            }
            return mask;
        }

        /**
         * Where shift-clicked player stacks go: these groups in this order, each filled before the next; a stack none
         * of them takes moves between the main inventory and the hotbar. Groups not named never receive shift-clicked
         * items. Replaces any earlier order.
         */
        public void shiftClick(MenuSlots... groups) {
            checkOpen();
            for (MenuSlots group : groups) {
                if (!slots.contains(group)) {
                    throw new IllegalArgumentException("Slot group from another menu definition");
                }
            }
            shiftOrder.clear();
            shiftOrder.addAll(Arrays.asList(groups));
        }

        /**
         * Notes on the slots of {@code group}: {@code getter} names a constant of {@code type} for each slot, on the
         * server every tick, and the menu syncs it with its other values. A slot whose constant is
         * {@link MenuSlotNote#dimmed() dimmed} is drawn under a dark shade, and the tooltip of its item gets the
         * constant's line in the warn colour (an upgrade card its owner's team has not researched). Display only: the
         * slot still takes and gives items as before, so the host must ignore what it should not use.
         *
         * @throws IllegalArgumentException
         *             for a group of another definition, a group that already has notes, or an enum without constants
         */
        @ApiStatus.Experimental
        public <E extends Enum<E> & MenuSlotNote> SlotNotes<E> slotNotes(MenuSlots group, Class<E> type,
                SlotNotes.Getter<? super H, E> getter) {
            checkOpen();
            Objects.requireNonNull(getter, "getter");
            if (!slots.contains(group)) {
                throw new IllegalArgumentException("Slot group from another menu definition");
            }
            for (SlotNotes<?> notes : slotNotes) {
                if (notes.group() == group) {
                    throw new IllegalArgumentException("Slot group " + group.index() + " already has notes");
                }
            }
            List<EnumValue<E>> perSlot = new ArrayList<>(group.size());
            for (int slot = group.from(); slot < group.to(); slot++) {
                int at = slot;
                EnumValue<E> value = values.enumValue(type, host -> getter.note(host, at));
                handles.add(value);
                perSlot.add(value);
            }
            SlotNotes<E> handle = new SlotNotes<>(group, perSlot);
            slotNotes.add(handle);
            return handle;
        }

        /** The lang key of the panel's title; {@code container.<modId>.<name>} by default. */
        public void title(String key) {
            checkOpen();
            titleKey = Objects.requireNonNull(key, "key");
        }

        /** The colours the screen draws in; {@link AccentTheme#LIB} by default. */
        public void theme(AccentTheme value) {
            checkOpen();
            theme = Objects.requireNonNull(value, "theme");
        }

        /**
         * Whether the menu stays open for a player; checked on the server every tick. By default a block entity host
         * keeps it open while it stands and the player is in reach (vanilla's rule), and any other host always does.
         */
        public void validWhile(BiPredicate<? super H, Player> test) {
            checkOpen();
            validWhile = Objects.requireNonNull(test, "test");
        }

        /** The panel's layout; required. */
        public void layout(Layout root) {
            checkOpen();
            layout = Objects.requireNonNull(root, "root");
        }

        /** A faces node's kinds must all be its port's. */
        private static List<String> checkFaces(Layout.Faces node) {
            List<String> problems = new ArrayList<>();
            for (ResourceType<?> kind : node.kinds()) {
                if (node.port().kindIndex(kind) < 0) {
                    problems.add("Faces of port " + node.port().index() + " show kind " + kind.id()
                            + ", which the port value does not declare");
                }
            }
            return problems;
        }

        private void checkOpen() {
            if (done) {
                throw new IllegalStateException("Menu definition " + modId + ":" + name + " already built");
            }
        }

        /**
         * The definition's own checks of {@code plan}: groups placed once with room and sharing no slot, status lines
         * over {@link MenuStatus} enums, handles from here.
         */
        private List<String> checkLayout(LayoutPlan plan) {
            List<String> problems = new ArrayList<>();
            for (int i = 0; i < slots.size(); i++) {
                MenuSlots a = slots.get(i);
                for (int j = i + 1; j < slots.size(); j++) {
                    MenuSlots b = slots.get(j);
                    if (a.items() == b.items() && a.from() < b.to() && b.from() < a.to()) {
                        problems.add("Slots " + a.index() + " and " + b.index() + " share slots of inventory "
                                + a.items().index());
                    }
                }
            }
            IdentityHashMap<MenuSlots, Integer> placed = new IdentityHashMap<>();
            int inventories = 0;
            for (LayoutPlan.Box box : plan.boxes()) {
                Object handle = switch (box.node()) {
                    case Layout.Slots node -> {
                        placed.merge(node.group(), 1, Integer::sum);
                        if (node.columns() * node.rows() < node.group().size()) {
                            problems.add("Slots " + node.group().index() + ": " + node.columns() + "x" + node.rows()
                                    + " cells for " + node.group().size() + " slots");
                        }
                        yield node.group();
                    }
                    case Layout.Tank node -> node.value();
                    case Layout.Energy node -> node.value();
                    case Layout.Progress node -> node.value();
                    case Layout.Status node -> {
                        if (!MenuStatus.class.isAssignableFrom(node.value().type())) {
                            problems.add("Status " + node.value().index() + ": " + node.value().type().getName()
                                    + " does not implement MenuStatus");
                        }
                        yield node.value();
                    }
                    case Layout.Value node -> {
                        IntValue condition = node.shownWhenNonZero();
                        if (condition != null && !handles.contains(condition)) {
                            problems.add("Layout uses a handle from another menu definition: " + node);
                        }
                        yield node.value();
                    }
                    case Layout.CycleButton node -> node.action();
                    case Layout.Filter node -> node.value();
                    case Layout.Faces node -> {
                        problems.addAll(checkFaces(node));
                        yield node.port();
                    }
                    case Layout.PlayerInventory node -> {
                        inventories++;
                        yield null;
                    }
                    case Layout.Label node -> null;
                    case Layout.Spacer node -> null;
                };
                if (handle != null && !handles.contains(handle)) {
                    problems.add("Layout uses a handle from another menu definition: " + box.node());
                }
            }
            for (MenuSlots group : slots) {
                int count = placed.getOrDefault(group, 0);
                if (group == upgradeGroup) {
                    if (count != 0) {
                        problems.add("Upgrade slots " + group.index() + " placed in the layout; their tab shows them");
                    }
                } else if (count != 1) {
                    problems.add("Slots " + group.index() + " placed " + count + " times, must be once");
                }
            }
            for (MenuTab tab : tabs) {
                if (tab.content() instanceof MenuTab.Rows rows) {
                    for (MenuTab.Row row : rows.rows()) {
                        if (row instanceof MenuTab.Setting setting && !handles.contains(setting.action())) {
                            problems.add("Tab " + tab.titleKey() + " has a row of another menu definition's action");
                        }
                    }
                }
            }
            if (inventories > 1) {
                problems.add("Player inventory placed " + inventories + " times");
            }
            Layout.Faces side = sideConfig;
            if (side != null) {
                problems.addAll(checkFaces(side));
                int outerWidth = side.width() + 2 * FLYOUT_PAD;
                int outerHeight = side.height() + FLYOUT_TITLE + 2 * FLYOUT_PAD;
                if (plan.panelWidth() + SIDE_TAB_COLUMN + outerWidth > LayoutPlan.FIT_WIDTH
                        || outerHeight > LayoutPlan.FIT_HEIGHT) {
                    problems.add("Side config flyout " + outerWidth + "x" + outerHeight
                            + " beside the panel does not fit " + LayoutPlan.FIT_WIDTH + "x" + LayoutPlan.FIT_HEIGHT);
                }
            }
            return problems;
        }
    }
}

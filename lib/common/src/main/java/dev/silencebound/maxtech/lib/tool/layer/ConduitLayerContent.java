package dev.silencebound.maxtech.lib.tool.layer;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.menu.CycleAction;
import dev.silencebound.maxtech.lib.api.menu.EnumValue;
import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.menu.MenuChoice;
import dev.silencebound.maxtech.lib.api.menu.MenuDefinition;
import dev.silencebound.maxtech.lib.api.menu.Menus;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.content.CreativeTabAdditions;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryEntry;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;

/**
 * The conduit layer, its data components and its settings menu. A shared tool every mod with conduits uses, so Lib
 * registers it (ADR-0014 amendment of 2026-12-01). Text keys live here; Lib's datagen writes the English lines.
 */
public final class ConduitLayerContent {
    private static final RegistryHelper.Registrar<DataComponentType<?>> COMPONENTS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, Registries.DATA_COMPONENT_TYPE);
    private static final String TOOLTIP = "tooltip.maxtech_lib.conduit_layer";
    private static final String MESSAGE = "message.maxtech_lib.conduit_layer.";

    public static final String DESCRIPTION_KEY = TOOLTIP;
    public static final String CONDUIT_KEY = TOOLTIP + ".conduit";
    public static final String NO_CONDUIT_KEY = TOOLTIP + ".no_conduit";
    public static final String MODE_KEY = TOOLTIP + ".mode";
    public static final String DEEP_MODE_KEY = TOOLTIP + ".mode_deep";
    public static final String START_KEY = TOOLTIP + ".start";
    public static final String LAST_RUN_KEY = TOOLTIP + ".last_run";
    public static final String START_SET_KEY = MESSAGE + "start_set";
    public static final String DROPPED_KEY = MESSAGE + "dropped";
    public static final String CONDUIT_SET_KEY = MESSAGE + "conduit_set";
    public static final String PREVIEW_KEY = MESSAGE + "preview";
    public static final String PREVIEW_PICK_UP_KEY = MESSAGE + "preview_pick_up";
    public static final String LAID_KEY = MESSAGE + "laid";
    public static final String PICKED_UP_KEY = MESSAGE + "picked_up";
    public static final String UNDONE_KEY = MESSAGE + "undone";
    public static final String STOPPED_KEY = MESSAGE + "stopped";
    public static final String NO_SOURCE_KEY = MESSAGE + "no_source";
    public static final String SHORT_KEY = MESSAGE + "short";
    public static final String NO_RUN_KEY = MESSAGE + "no_run";
    public static final String OTHER_LEVEL_KEY = MESSAGE + "other_level";
    public static final String USE_ON_CONDUIT_KEY = MESSAGE + "use_on_conduit";
    /** Per {@link LayerPlan.Problem} other than {@code NONE}: this plus the problem's lower-case name. */
    public static final String PROBLEM_KEY = MESSAGE + "problem.";
    public static final String MENU_TITLE_KEY = "container.maxtech_lib.conduit_layer";
    public static final String ACTION_LABEL_KEY = LayerSettings.Action.BUTTON_KEY + ".label";
    public static final String PATH_LABEL_KEY = LayerSettings.PathMode.BUTTON_KEY + ".label";
    public static final String ROUTE_LABEL_KEY = LayerSettings.Route.BUTTON_KEY + ".label";
    public static final String DEPTH_LABEL_KEY = LayerSettings.Depth.BUTTON_KEY + ".label";

    /** The layer's menu settings; the default when absent. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<LayerSettings>> SETTINGS = COMPONENTS
            .register("conduit_layer_settings",
                    () -> DataComponentType.<LayerSettings>builder().persistent(LayerSettings.CODEC).build());
    /** The first end of the next run, set by the first use on a block. Synced for the preview and the tooltip. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<GlobalPos>> START = COMPONENTS
            .register("conduit_layer_start", () -> DataComponentType.<GlobalPos>builder().persistent(GlobalPos.CODEC)
                    .networkSynchronized(GlobalPos.STREAM_CODEC).build());
    /** The other end, set by the second use; the run waits for a third use to confirm it. Synced for the preview. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<GlobalPos>> END = COMPONENTS
            .register("conduit_layer_end", () -> DataComponentType.<GlobalPos>builder().persistent(GlobalPos.CODEC)
                    .networkSynchronized(GlobalPos.STREAM_CODEC).build());
    /** The conduit item the layer lays; none until the player picks one. Synced for the preview and the tooltip. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<Item>> CONDUIT = COMPONENTS.register(
            "conduit_layer_conduit",
            () -> DataComponentType.<Item>builder().persistent(BuiltInRegistries.ITEM.byNameCodec())
                    .networkSynchronized(ByteBufCodecs.registry(Registries.ITEM)).build());
    /** The colour laid conduits get; uncoloured when absent. Synced for the tooltip. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<DyeColor>> COLOUR = COMPONENTS
            .register("conduit_layer_colour", () -> DataComponentType.<DyeColor>builder().persistent(DyeColor.CODEC)
                    .networkSynchronized(DyeColor.STREAM_CODEC).build());
    /** What the last run changed, so it can be taken back. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<LastRun>> LAST_RUN = COMPONENTS.register(
            "conduit_layer_last_run", () -> DataComponentType.<LastRun>builder().persistent(LastRun.CODEC).build());

    public static final RegistryEntry<Item, ConduitLayerItem> CONDUIT_LAYER = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, Registries.ITEM)
            .register("conduit_layer", id -> new ConduitLayerItem(new Item.Properties()));

    /** The settings menu: one cycle button per setting. */
    public static final MenuDefinition<LayerMenuHost> MENU = Menus.define(MaxtechLib.MOD_ID, "conduit_layer",
            LayerMenuHost.class, m -> {
                EnumValue<LayerSettings.Action> action = m.enumValue(LayerSettings.Action.class,
                        host -> host.settings().action());
                EnumValue<LayerSettings.PathMode> path = m.enumValue(LayerSettings.PathMode.class,
                        host -> host.settings().path());
                EnumValue<LayerSettings.Route> route = m.enumValue(LayerSettings.Route.class,
                        host -> host.settings().route());
                EnumValue<LayerSettings.Depth> depth = m.enumValue(LayerSettings.Depth.class,
                        host -> host.settings().depth());
                CycleAction<LayerSettings.Action> actionButton = m.cycle(action,
                        (host, value) -> host.update(host.settings().withAction(value)));
                CycleAction<LayerSettings.PathMode> pathButton = m.cycle(path,
                        (host, value) -> host.update(host.settings().withPath(value)));
                CycleAction<LayerSettings.Route> routeButton = m.cycle(route,
                        (host, value) -> host.update(host.settings().withRoute(value)));
                CycleAction<LayerSettings.Depth> depthButton = m.cycle(depth,
                        (host, value) -> host.update(host.settings().withDepth(value)));
                m.title(MENU_TITLE_KEY);
                m.validWhile(LayerMenuHost::heldBy);
                m.layout(Layout.column(Layout.SMALL_GAP, row(ACTION_LABEL_KEY, actionButton),
                        row(PATH_LABEL_KEY, pathButton), row(ROUTE_LABEL_KEY, routeButton),
                        row(DEPTH_LABEL_KEY, depthButton)));
            });

    static {
        CreativeTabAdditions.add(CreativeModeTabs.TOOLS_AND_UTILITIES, CONDUIT_LAYER);
    }

    private ConduitLayerContent() {
    }

    private static <E extends Enum<E> & MenuChoice> Layout row(String label, CycleAction<E> button) {
        return Layout.row(Layout.label(label, 64), Layout.cycleButton(button, label + ".tooltip", 96));
    }

    /** Loads the class during mod construction so the entries above are queued before registration runs. */
    public static void init() {
    }

    /** Registers the settings menu; Lib's loader side calls it once its menu backend is set. */
    public static void registerMenu() {
        MENU.register(Registrars.create(MaxtechLib.MOD_ID, Registries.MENU));
    }
}

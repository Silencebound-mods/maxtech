package dev.silencebound.maxtech.farms.machine;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.machine.PulseOverflow;
import dev.silencebound.maxtech.lib.api.machine.RedstoneControl;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.lib.api.menu.CycleAction;
import dev.silencebound.maxtech.lib.api.menu.EnumValue;
import dev.silencebound.maxtech.lib.api.menu.MenuDefinition;
import dev.silencebound.maxtech.lib.api.menu.OnOff;
import dev.silencebound.maxtech.lib.api.menu.TabIcon;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * The side tabs Farms' machine screens share (owner 2026-12-08, layout C): a Hologram tab (show, mode, side; mode and
 * side greyed while the panel is off) and a Machine tab (redstone control and, for the vats, the inside view), each
 * with the accent dot while its settings differ from a new machine's. The tab orders are the column's, top first.
 */
public final class MachineTabs {
    /** Order of the Hologram tab. */
    public static final int HOLOGRAM_ORDER = 0;
    /** Order of the Machine tab. */
    public static final int MACHINE_ORDER = 1;
    /** Order of the Sides tab, where a machine has one. */
    public static final int SIDES_ORDER = 2;
    /** Order of the Label tab. */
    public static final int LABEL_ORDER = 3;
    /** Order of the Guide tab. */
    public static final int GUIDE_ORDER = 4;

    public static final String HOLOGRAM_TAB_KEY = "gui.maxtech_farms.machine.tab.hologram";
    public static final String HOLOGRAM_HEADER_KEY = "gui.maxtech_farms.machine.tab.hologram.header";
    public static final String SHOW_KEY = "gui.maxtech_farms.machine.hologram.show";
    public static final String MODE_KEY = "gui.maxtech_farms.machine.hologram.mode";
    public static final String SIDE_KEY = "gui.maxtech_farms.machine.hologram.side";
    public static final String MACHINE_TAB_KEY = "gui.maxtech_farms.machine.tab.machine";
    public static final String MACHINE_HEADER_KEY = "gui.maxtech_farms.machine.tab.machine.header";
    public static final String REDSTONE_KEY = "gui.maxtech_farms.machine.redstone";
    public static final String OVERFLOW_KEY = "gui.maxtech_farms.machine.redstone.overflow";
    public static final String INSIDE_KEY = "gui.maxtech_farms.machine.inside_view";

    /** Farms' GuideME guide; it has no pages yet, so the Guide tabs stay hidden until it does. */
    public static final ResourceLocation GUIDE = MaxtechFarms.id("guide");

    private static final TabIcon HOLOGRAM_ICON = TabIcon
            .sprite(ResourceLocation.fromNamespaceAndPath("maxtech_lib", "accent/icon_eye"), 12, 12);
    private static final TabIcon MACHINE_ICON = TabIcon
            .sprite(ResourceLocation.fromNamespaceAndPath("maxtech_lib", "accent/icon_chip"), 12, 12);

    private MachineTabs() {
    }

    /** The Hologram tab's three rows' actions. */
    public record Hologram(CycleAction<OnOff> show, CycleAction<HologramMode> mode, CycleAction<PanelSide> side) {
    }

    /** The Machine tab's rows' actions; {@code inside} is null on a machine with nothing inside to draw. */
    public record Machine(CycleAction<RedstoneMode> redstone, @Nullable CycleAction<OnOff> inside) {
    }

    /** The guide page of the machine {@code name}: {@code maxtech_farms:<name>.md} in {@link #GUIDE}. */
    public static ResourceLocation guidePage(String name) {
        return MaxtechFarms.id(name + ".md");
    }

    /**
     * Adds the Hologram tab over the host's {@link MachineDisplay}; {@code set} gets the changed display on the server
     * thread and should keep it, save the host and send it to clients.
     */
    public static <H> Hologram hologramTab(MenuDefinition.Builder<H> m, Function<? super H, MachineDisplay> get,
            BiConsumer<? super H, MachineDisplay> set) {
        CycleAction<OnOff> show = m.toggle(host -> get.apply(host).hologram(),
                (host, on) -> set.accept(host, get.apply(host).withHologram(on)));
        EnumValue<HologramMode> modeValue = m.enumValue(HologramMode.class, host -> get.apply(host).mode());
        CycleAction<HologramMode> mode = m.cycle(modeValue,
                (host, next) -> set.accept(host, get.apply(host).withMode(next)));
        EnumValue<PanelSide> sideValue = m.enumValue(PanelSide.class, host -> get.apply(host).side());
        CycleAction<PanelSide> side = m.cycle(sideValue,
                (host, next) -> set.accept(host, get.apply(host).withSide(next)));
        m.tab(HOLOGRAM_ORDER, HOLOGRAM_ICON, HOLOGRAM_TAB_KEY,
                rows -> rows.header(HOLOGRAM_HEADER_KEY).row(SHOW_KEY, show)
                        .row(MODE_KEY, mode, values -> values.get(show.value()).on())
                        .row(SIDE_KEY, side, values -> values.get(show.value()).on())
                        .changedWhen(values -> values.get(show.value()).on()
                                || values.get(modeValue) != HologramMode.LOOKED_AT
                                || values.get(sideValue) != PanelSide.FRONT));
        return new Hologram(show, mode, side);
    }

    /**
     * Adds the Machine tab: the redstone row over {@code control} (Ignore, With signal, Without signal, Pulse) and its
     * extra pulses row and, when {@code display} is given, the inside view row over the host's {@link MachineDisplay}.
     */
    public static <H> Machine machineTab(MenuDefinition.Builder<H> m, Function<? super H, RedstoneControl> control,
            @Nullable Function<? super H, MachineDisplay> display,
            @Nullable BiConsumer<? super H, MachineDisplay> setDisplay) {
        CycleAction<RedstoneMode> redstone = m.redstone(control, true);
        CycleAction<PulseOverflow> overflow = m.pulseOverflow(control);
        CycleAction<OnOff> inside = null;
        if (display != null && setDisplay != null) {
            inside = m.toggle(host -> display.apply(host).insideView(),
                    (host, on) -> setDisplay.accept(host, display.apply(host).withInsideView(on)));
        }
        CycleAction<OnOff> insideRow = inside;
        m.tab(MACHINE_ORDER, MACHINE_ICON, MACHINE_TAB_KEY, rows -> {
            rows.header(MACHINE_HEADER_KEY).row(REDSTONE_KEY, redstone).row(OVERFLOW_KEY, overflow,
                    values -> values.get(redstone.value()) == RedstoneMode.PULSE);
            if (insideRow != null) {
                rows.row(INSIDE_KEY, insideRow);
            }
            rows.changedWhen(values -> values.get(redstone.value()) != RedstoneMode.IGNORE
                    || values.get(overflow.value()) != PulseOverflow.DROP
                    || (insideRow != null && !values.get(insideRow.value()).on()));
        });
        return new Machine(redstone, inside);
    }
}

package dev.silencebound.maxtech.storage.devicetab.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.api.client.gui.tab.LabelFlyout;
import dev.silencebound.maxtech.lib.api.client.gui.tab.SettingsFlyout;
import dev.silencebound.maxtech.lib.api.client.gui.tab.SideTabs;
import dev.silencebound.maxtech.lib.api.client.gui.tab.TabColumn;
import dev.silencebound.maxtech.lib.api.machine.PulseOverflow;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.lib.api.menu.UpgradeSlot;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.devicetab.DeviceTab;
import dev.silencebound.maxtech.storage.devicetab.DeviceTabTexts;
import dev.silencebound.maxtech.storage.label.LabelContent;
import dev.silencebound.maxtech.storage.label.LabelCopy;
import dev.silencebound.maxtech.storage.label.LabelMenu;
import dev.silencebound.maxtech.storage.label.LabelPayloads;
import dev.silencebound.maxtech.storage.logic.controller.LogicContent;
import dev.silencebound.maxtech.storage.machine.client.MenuClick;
import dev.silencebound.maxtech.storage.material.DataCrystalContent;
import dev.silencebound.maxtech.storage.network.ChannelShortage;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.NetworkInfo;
import dev.silencebound.maxtech.storage.network.PowerPriority;
import dev.silencebound.maxtech.storage.network.SwitchSource;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.priority.PriorityMenu;

import dev.silencebound.maxtech.storage.redstone.DeviceRedstone;
import dev.silencebound.maxtech.storage.redstone.RedstoneSync;
import dev.silencebound.maxtech.storage.redstone.RedstoneTexts;
import dev.silencebound.maxtech.storage.tool.quarantine.QuarantineContent;
import dev.silencebound.maxtech.storage.tool.tracepen.TracePenContent;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import org.jspecify.annotations.Nullable;

/**
 * A device screen's side tabs (B09 item 21b, owner decision 2026-10-18), Storage's set on Lib's {@link TabColumn}: in
 * the fixed order of {@link DeviceTab}, only the tabs the device has. A screen ({@link DeviceScreen}) declares them in
 * its constructor:
 * <ul>
 * <li>{@link #mode()}: the device's own settings as {@link SettingsFlyout} rows, plus {@link #redstone}; the status
 * (running, turned off by logic, paused by load shedding, offline for channels) and the power priority follow on their
 * own for a {@link LabelMenu}, as the old status tab showed them.</li>
 * <li>{@link #priority}, {@link #upgrades}, {@link #access}: with a visibility check, so a port shows its priority and
 * access only in storage mode.</li>
 * <li>The label tab comes with every {@link LabelMenu}.</li>
 * </ul>
 * Problems show as a badge on the mode tab (else the first tab): offline for channels in red, the device's own
 * ({@link #badge}), logic or load shedding in amber. Tabs whose settings differ from the defaults carry the accent dot.
 * Client only.
 */
public final class DeviceTabs extends TabColumn {
    private static final int STATUS_ASK_TICKS = 20;

    private final AbstractContainerMenu menu;
    private final boolean labelled;
    private final SettingsFlyout mode = new SettingsFlyout();
    private final TabColumn.Entry modeTab;
    private BooleanSupplier modeChanged = () -> false;
    private IntSupplier deviceState = () -> 0;
    private Supplier<SideTabs.@Nullable Badge> deviceBuild = () -> null;
    /** The device's own badge, built only when its state changes. */
    private SideTabs.@Nullable Badge deviceBadge;
    private int deviceKey;
    private int statusVersion;
    private boolean badgeBuilt;
    /**
     * The badge shown; rebuilt only when the status or the device's state changes, so ticks and frames allocate
     * nothing.
     */
    private SideTabs.@Nullable Badge shownBadge;
    private boolean statusAdded;
    /** The label last sent, so nothing is sent twice. */
    private DeviceLabel sentLabel = DeviceLabel.NONE;
    private int ticks;

    /** Tabs for {@code menu}'s screen; for a {@link LabelMenu}, asks the server for the label and the status. */
    public DeviceTabs(AbstractContainerMenu menu) {
        this.menu = menu;
        this.labelled = menu instanceof LabelMenu;
        this.modeTab = add(DeviceTab.MODE, mode).changed(() -> modeChanged.getAsBoolean());
        badge(() -> shownBadge, modeTab);
        if (labelled) {
            LabelPayloads.forget();
            ask();
            add(DeviceTab.LABEL, labelFlyout())
                    .changed(() -> LabelPayloads.shownFor(menu.containerId) && !LabelPayloads.shown().isEmpty());
        }
    }

    private TabColumn.Entry add(DeviceTab tab, SideTabs.Flyout flyout) {
        return tab(tab.order(), icon(tab), Component.translatable(tab.titleKey()), flyout);
    }

    /**
     * The label tab's flyout (M7C item 8): every change is sent at once ({@link LabelPayloads.Change}) unless it is the
     * label sent last; the server trims the text and treats an empty one as no label. It starts from the label the
     * server last showed. "Copy to all" copies the device's settings to the devices labelled the same.
     */
    private LabelFlyout labelFlyout() {
        return new LabelFlyout(new LabelFlyout.Binding() {
            @Override
            public LabelFlyout.Label start() {
                DeviceLabel label = LabelPayloads.shownFor(menu.containerId) ? LabelPayloads.shown() : DeviceLabel.NONE;
                sentLabel = label;
                return new LabelFlyout.Label(label.text(), label.colour());
            }

            @Override
            public void change(LabelFlyout.Label label) {
                DeviceLabel next = DeviceLabel.of(label.text(), label.colour());
                if (next.equals(sentLabel)) {
                    return;
                }
                sentLabel = next;
                Platform.get().network().sendToServer(new LabelPayloads.Change(menu.containerId, next));
            }
        }).texts(Component.translatable(LabelContent.TITLE_KEY), Component.translatable(LabelContent.HINT_KEY),
                Component.translatable(LabelContent.HELP_KEY)).maxLength(DeviceLabel.MAX_LENGTH)
                .button(Component.translatable(LabelCopy.BUTTON_KEY), Component.translatable(LabelCopy.HINT_KEY),
                        () -> !sentLabel.isEmpty(),
                        () -> Platform.get().network().sendToServer(new LabelCopy.Copy(menu.containerId)));
    }

    private void ask() {
        Platform.get().network().sendToServer(new LabelPayloads.Ask(menu.containerId));
    }

    /** The mode tab's flyout, for the device's own settings; add rows in the screen's constructor. */
    public SettingsFlyout mode() {
        return mode;
    }

    /** The mode tab's dot shows while {@code changed} is true (or the redstone mode is not the default). */
    public DeviceTabs modeChanged(BooleanSupplier changed) {
        BooleanSupplier before = modeChanged;
        modeChanged = () -> before.getAsBoolean() || changed.getAsBoolean();
        return this;
    }

    /**
     * Adds the redstone mode (B09 item 9) to the mode tab: a button stepping it through menu buttons {@code forwardId}
     * and {@code backId}, with the mode's hint as its tooltip, and a line while the mode keeps the device inactive.
     */
    public DeviceTabs redstone(Supplier<RedstoneSync.State> state, int forwardId, int backId) {
        return redstone(state, forwardId, backId, -1);
    }

    /**
     * {@link #redstone(Supplier, int, int)} for a device with pulse mode: below the mode, the pulse overflow (Drop or
     * Queue) as a button sending menu button {@code overflowId}, shown only in pulse mode (owner, 2026-12-08); -1 for
     * none. The tab's dot also shows while the overflow is not Drop.
     */
    public DeviceTabs redstone(Supplier<RedstoneSync.State> state, int forwardId, int backId, int overflowId) {
        mode.setting(Component.translatable(RedstoneTexts.CAPTION_KEY),
                () -> Component.translatable(RedstoneTexts.key(state.get().mode())),
                () -> MenuClick.send(menu, forwardId), () -> MenuClick.send(menu, backId),
                () -> DeviceRedstone.modeId(state.get().mode()), id -> {
                    RedstoneMode shown = DeviceRedstone.modeById(id);
                    return CommonComponents.joinLines(Component.translatable(RedstoneTexts.key(shown)),
                            Component.translatable(RedstoneTexts.hintKey(shown)).withColor(Accent.palette().label()));
                });
        if (overflowId >= 0) {
            mode.setting(Component.translatable(RedstoneTexts.OVERFLOW_CAPTION_KEY),
                    () -> Component.translatable(RedstoneTexts.key(state.get().overflow())),
                    () -> MenuClick.send(menu, overflowId), () -> MenuClick.send(menu, overflowId),
                    () -> state.get().overflow() == PulseOverflow.QUEUE ? 1 : 0, id -> {
                        PulseOverflow shown = id == 1 ? PulseOverflow.QUEUE : PulseOverflow.DROP;
                        return CommonComponents.joinLines(Component.translatable(RedstoneTexts.key(shown)), Component
                                .translatable(RedstoneTexts.hintKey(shown)).withColor(Accent.palette().label()));
                    }, () -> true, () -> state.get().mode() == RedstoneMode.PULSE);
            modeChanged(() -> state.get().overflow() != PulseOverflow.DROP);
        }
        mode.line(() -> {
            RedstoneSync.State now = state.get();
            if (now.inactive()) {
                return Component.translatable(
                        now.powered() ? RedstoneTexts.HAS_SIGNAL_KEY : RedstoneTexts.WAITS_FOR_SIGNAL_KEY);
            }
            return now.mode() == RedstoneMode.PULSE ? Component.translatable(RedstoneTexts.WAITS_FOR_PULSE_KEY) : null;
        }, () -> Accent.palette().label(), () -> true);
        return modeChanged(() -> state.get().mode() != RedstoneMode.IGNORE);
    }

    /** The shared priority tab for a {@link PriorityMenu}, shown while {@code shown} is true. */
    public <M extends AbstractContainerMenu & PriorityMenu> DeviceTabs priority(M priorityMenu, BooleanSupplier shown) {
        add(DeviceTab.PRIORITY, new PriorityFlyout<>(priorityMenu)).shown(shown)
                .changed(() -> priorityMenu.priority() != 0 || !priorityMenu.prioritiesLinked());
        return this;
    }

    /** A priority tab with its own flyout (a stock keeper's rule priority). */
    public DeviceTabs priority(SideTabs.Flyout flyout, BooleanSupplier shown, BooleanSupplier changed) {
        add(DeviceTab.PRIORITY, flyout).shown(shown).changed(changed);
        return this;
    }

    /**
     * The upgrades tab over the menu's {@code slots} upgrade slots, which read {@code flag}; {@code note} is the line
     * under them in {@code noteColour} (null for none). Its dot shows while a slot holds a card.
     */
    public DeviceTabs upgrades(List<Slot> slots, UpgradeSlot.Shown flag, @Nullable Supplier<@Nullable Component> note,
            IntSupplier noteColour) {
        upgrades(DeviceTab.UPGRADES.order(), icon(DeviceTab.UPGRADES),
                Component.translatable(DeviceTab.UPGRADES.titleKey()), slots, flag, note, noteColour);
        return this;
    }

    /** The access tab with {@code flyout}, shown while {@code shown} is true and a row of it shows. */
    public DeviceTabs access(SettingsFlyout flyout, BooleanSupplier shown, BooleanSupplier changed) {
        add(DeviceTab.ACCESS, flyout).shown(shown).changed(changed);
        return this;
    }

    /**
     * The device's own problem, shown as a badge: {@code build} makes it (null for none) and is called only when
     * {@code state}, a cheap code of what the badge depends on (data slots), changes. Client thread.
     */
    public DeviceTabs badge(IntSupplier state, Supplier<SideTabs.@Nullable Badge> build) {
        this.deviceState = state;
        this.deviceBuild = build;
        this.badgeBuilt = false;
        return this;
    }

    // --- Status ------------------------------------------------------------------------------------------------

    /** The status rows the old status tab showed, for devices the server reports a status for. */
    private void addStatusRows() {
        if (statusAdded) {
            return;
        }
        statusAdded = true;
        if (!labelled) {
            return;
        }
        mode.line(this::statusLine, this::statusColour,
                () -> LabelPayloads.shownFor(menu.containerId) && LabelPayloads.shownStatus());
        mode.line(() -> {
            SwitchSource by = LabelPayloads.shownOffBy().orElse(null);
            return LabelPayloads.shownOff() && by != null ? by.describe() : null;
        }, () -> Accent.palette().label(), () -> LabelPayloads.shownFor(menu.containerId));
        mode.setting(Component.translatable(DeviceTabTexts.POWER_CAPTION_KEY), () -> {
            int priority = LabelPayloads.shownPowerPriority();
            return Component.literal(priority + " ").append(PowerPriority.name(priority));
        }, () -> stepPower(true), () -> stepPower(false), () -> 0,
                ignored -> Component.translatable(PowerPriority.CHANGE_KEY), () -> true,
                () -> LabelPayloads.shownFor(menu.containerId) && LabelPayloads.shownPowerPriority() > 0);
    }

    private @Nullable Component statusLine() {
        ChannelShortage offline = LabelPayloads.shownOffline().orElse(null);
        if (offline != null) {
            return NetworkInfo.offlineLine(offline);
        }
        if (LabelPayloads.shownOff()) {
            return Component.translatable(NetworkInfo.SWITCHED_OFF_KEY);
        }
        if (LabelPayloads.shownPowerPaused()) {
            return Component.translatable(PowerPriority.PAUSED_KEY, LabelPayloads.shownPowerPriority());
        }
        return Component.translatable(NetworkInfo.RUNNING_KEY);
    }

    private int statusColour() {
        if (LabelPayloads.shownOffline().isPresent() || LabelPayloads.shownOff()) {
            return Accent.palette().red();
        }
        return LabelPayloads.shownPowerPaused() ? Accent.palette().amber() : Accent.palette().green();
    }

    /**
     * Steps the power priority: left towards optional, right towards essential, wrapping around; the server checks
     * access and answers with the new status.
     */
    private void stepPower(boolean forward) {
        int priority = LabelPayloads.shownPowerPriority();
        if (priority <= 0) {
            return;
        }
        int next = forward
                ? (priority >= PowerPriority.MAX ? PowerPriority.MIN : priority + 1)
                : (priority <= PowerPriority.MIN ? PowerPriority.MAX : priority - 1);
        Platform.get().network().sendToServer(new LabelPayloads.SetPowerPriority(menu.containerId, next));
    }

    /**
     * The badge on the badge tab: offline in red, then the device's own problem, then a network without power, logic
     * and load shedding in amber.
     */
    private SideTabs.@Nullable Badge badge() {
        boolean status = labelled && LabelPayloads.shownFor(menu.containerId);
        ChannelShortage offline = status ? LabelPayloads.shownOffline().orElse(null) : null;
        if (offline != null) {
            return new SideTabs.Badge(SideTabs.Level.ERROR, NetworkInfo.offlineLine(offline));
        }
        SideTabs.Badge own = deviceBadge;
        if (own != null) {
            return own;
        }
        if (status && LabelPayloads.shownUnpowered()) {
            return new SideTabs.Badge(SideTabs.Level.WARN, Component.translatable(DeviceTabTexts.NO_POWER_KEY));
        }
        if (status && LabelPayloads.shownOff()) {
            return new SideTabs.Badge(SideTabs.Level.WARN, Component.translatable(NetworkInfo.SWITCHED_OFF_KEY));
        }
        if (status && LabelPayloads.shownPowerPaused()) {
            return new SideTabs.Badge(SideTabs.Level.WARN,
                    Component.translatable(PowerPriority.PAUSED_KEY, LabelPayloads.shownPowerPriority()));
        }
        return null;
    }

    @Override
    protected void beforeLayout() {
        addStatusRows();
    }

    private static Icon icon(DeviceTab tab) {
        ItemLike item = switch (tab) {
            case MODE -> LogicContent.CARD.get();
            case PRIORITY -> DataCrystalContent.DATA_CRYSTAL_WAFER.get();
            case UPGRADES -> PortContent.SPEED_CARD.get();
            case LABEL -> TracePenContent.TRACE_PEN.get();
            case ACCESS -> QuarantineContent.QUARANTINE_TAG.get();
        };
        return Icon.item(new ItemStack(item));
    }

    /**
     * Called every client tick: asks for the status once a second, rebuilds the badge when its inputs changed and
     * returns whether the tabs or a flyout's rows changed, so the screen must lay itself out again.
     */
    @Override
    public boolean tick() {
        if (labelled && ++ticks >= STATUS_ASK_TICKS) {
            ticks = 0;
            ask();
        }
        int key = deviceState.getAsInt();
        int version = LabelPayloads.version();
        if (!badgeBuilt || key != deviceKey || version != statusVersion) {
            badgeBuilt = true;
            deviceKey = key;
            statusVersion = version;
            deviceBadge = deviceBuild.get();
            shownBadge = badge();
        }
        return super.tick();
    }
}

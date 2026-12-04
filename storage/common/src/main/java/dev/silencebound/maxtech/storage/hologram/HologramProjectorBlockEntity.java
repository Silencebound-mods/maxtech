package dev.silencebound.maxtech.storage.hologram;

import dev.silencebound.maxtech.lib.api.info.BlockInfoRequest;
import dev.silencebound.maxtech.lib.api.info.BlockInfoSink;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.misc.ComponentInputs;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.storage.api.StorageNetwork;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.display.DisplayDevice;
import dev.silencebound.maxtech.storage.display.DisplayItems;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.DisplayWalls;
import dev.silencebound.maxtech.storage.display.ScreenWorker;
import dev.silencebound.maxtech.storage.display.ScreenBlock;
import dev.silencebound.maxtech.storage.logic.controller.TeamBudget;
import dev.silencebound.maxtech.storage.network.PowerPriority;
import dev.silencebound.maxtech.storage.network.StorageDeviceBlockEntity;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.sensor.MachineReader;
import dev.silencebound.maxtech.storage.terminal.NetworkTerminal;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * One hologram projector: what its panel shows (display settings, kept on every member of a group), where the panel
 * floats ({@link ProjectorSettings}, the lead's count), the group it belongs to ({@link ProjectorGroups}) and, on the
 * lead only, the screen's {@link ScreenWorker} and its energy draw ({@link ProjectorPower}). Clients get settings,
 * group and whether the panel is lit, only when they change; the client's renderer draws the lead's panel. Never ticks.
 */
public final class HologramProjectorBlockEntity extends StorageDeviceBlockEntity
        implements
            ScreenWorker.Host,
            DisplayDevice,
            ScreenBlock {
    private static final String DISPLAY = "display";
    private static final String PAGES = "pages";
    private static final String RULES = "rules";
    private static final String PROJECTOR = "projector";
    private static final String LEAD = "lead";
    private static final String COLUMNS = "columns";
    private static final String ROWS = "rows";
    private static final String CAP_WIDTH = "cap_width";
    private static final String CAP_HEIGHT = "cap_height";
    private static final String LIT = "lit";
    /** Extra reach for an open GUI, as vanilla containers allow. */
    private static final double REACH_BUFFER = 4.0;
    /** How far from the projector a terminal opened from its panel stays usable, in blocks. */
    private static final double TERMINAL_RANGE = 16.0;

    private ProjectorPages pages = ProjectorPages.DEFAULT;
    private ProjectorSettings projector = ProjectorSettings.DEFAULT;
    /** The lead's position minus this projector's; zero on the lead. */
    private BlockPos leadOffset = BlockPos.ZERO;
    private int columns = 1;
    private int rows = 1;
    private int capWidth;
    private int capHeight;
    private boolean lit;
    private final ScreenWorker worker = new ScreenWorker(this);
    private final ProjectorPower power = new ProjectorPower(this);
    private final ProjectorRules rules = new ProjectorRules(this);
    /** What a click on a storage panel opens: a terminal on the projector's network, usable near the projector. */
    private final NetworkTerminal terminal = new NetworkTerminal(this, player -> !isRemoved()
            && player.distanceToSqr(worldPosition.getCenter()) <= TERMINAL_RANGE * TERMINAL_RANGE);
    private @Nullable DisplayView view;
    /** The client renderer's state for this projector's panel; client side. */
    private @Nullable Object renderData;
    /** Game time the local player last pressed this button panel; client side. */
    private long pressedAt = Long.MIN_VALUE;

    public HologramProjectorBlockEntity(BlockPos pos, BlockState state) {
        super(ProjectorContent.BLOCK_ENTITY.get(), pos, state);
        capWidth = ownMaxSize();
        capHeight = ownMaxSize();
    }

    @Override
    public Role role() {
        return Role.ACCESS;
    }

    /** Load shedding pauses projectors with the displays: their panels go dark until the power is back. */
    @Override
    public boolean sheddable() {
        return true;
    }

    @Override
    public int defaultPowerPriority() {
        return PowerPriority.OPTIONAL;
    }

    @Override
    public void stoppedChanged(boolean stopped) {
        if (stopped) {
            power.reset();
            setLit(false);
        } else {
            power.wake();
        }
    }

    public Direction facing() {
        return getBlockState().getValue(HologramProjectorBlock.FACING);
    }

    /** The largest panel side this projector projects on its own: 3 for the basic one, 8 for the advanced one. */
    public int ownMaxSize() {
        return getBlockState().getBlock() instanceof HologramProjectorBlock block ? block.maxSize() : 1;
    }

    /** The shown page's display settings. */
    @Override
    public DisplaySettings settings() {
        return pages.shown();
    }

    /** The group's pages and which one is shown. */
    public ProjectorPages pages() {
        return pages;
    }

    /** What logic rules changed on the panel; on the lead only (server), or as synced (client). */
    public ProjectorRules rules() {
        return rules;
    }

    /** Whether the panel shows: lit and not hidden by a rule. Client and server. */
    public boolean shown() {
        return lit && !rules.hidden();
    }

    /** Where the panel floats; the lead's count for the whole group. */
    public ProjectorSettings projector() {
        return projector;
    }

    @Override
    public BlockPos pos() {
        return worldPosition;
    }

    @Override
    public int side() {
        return -1;
    }

    /** Whether this projector leads its group: projects the panel, runs the screen, pays the energy. */
    public boolean isLead() {
        return leadOffset.equals(BlockPos.ZERO);
    }

    public BlockPos lead() {
        return worldPosition.offset(leadOffset);
    }

    /** The group's lead, or this projector while the lead is not loaded. */
    public HologramProjectorBlockEntity leadEntity() {
        return !isLead() && level != null && level.isLoaded(lead())
                && level.getBlockEntity(lead()) instanceof HologramProjectorBlockEntity first ? first : this;
    }

    /** Projectors in the group's bottom row; 1 on members other than the lead. */
    public int groupColumns() {
        return columns;
    }

    /** Projectors in the group's left column; 1 on members other than the lead. */
    public int groupRows() {
        return rows;
    }

    /** The widest panel the group projects. */
    public int capWidth() {
        return capWidth;
    }

    /** The tallest panel the group projects. */
    public int capHeight() {
        return capHeight;
    }

    /** Whether the panel is lit: on a network that pays its energy, and researched. Client and server. */
    public boolean lit() {
        return lit;
    }

    /** MU per second the group draws while lit; for the screen and the overlay. */
    public long drawPerSecond() {
        return power.drawPerSecond();
    }

    /** MU this lead drew since it loaded; for tests. */
    public long drained() {
        return power.drained();
    }

    /** The terminal a click on a storage panel opens ({@link ProjectorClicks}). */
    public NetworkTerminal terminal() {
        return terminal;
    }

    /** The lead's worker, for diagnostics and tests; idle on other projectors. */
    public ScreenWorker worker() {
        return worker;
    }

    @Override
    public DisplayView view() {
        DisplayView current = view;
        if (current == null) {
            current = new DisplayView();
            view = current;
        }
        return current;
    }

    /** The client renderer's state for this projector, null until it first draws; client side. */
    public @Nullable Object renderData() {
        return renderData;
    }

    public void setRenderData(Object data) {
        renderData = data;
    }

    /** The local player pressed this button panel at {@code gameTime}; it lights up briefly. Client side. */
    public void pressed(long gameTime) {
        pressedAt = gameTime;
    }

    /** Game time the local player last pressed this button panel; client side. */
    public long pressedAt() {
        return pressedAt;
    }

    /** A picked block (display copier) in range is read from above it; a projector has no block behind it. */
    @Override
    public @Nullable BlockPos attachedPos() {
        Optional<BlockPos> picked = settings().target();
        if (picked.isEmpty()) {
            return null;
        }
        int range = StorageServerConfig.DISPLAY_PICK_RANGE.getAsInt();
        return picked.get().distSqr(worldPosition) <= (long) range * range ? picked.get() : null;
    }

    @Override
    public boolean readAttached(MachineReader reader, ServerLevel level, long gameTime, long maxAge) {
        BlockPos at = attachedPos();
        return at != null && reader.refresh(level, at.above().asLong(), Direction.DOWN, ownerRecord(),
                TeamBudget.team(level, this), gameTime, maxAge);
    }

    /**
     * Gives the whole group's shown page {@code settings} (the display settings screen, logic's write to display).
     */
    @Override
    public void applySettings(DisplaySettings settings) {
        applyPages(leadEntity().pages.withShown(settings));
    }

    /** Gives the whole group {@code pages} (the projection screen's pages, a rule's page). Server side. */
    public void applyPages(ProjectorPages pages) {
        HologramProjectorBlockEntity first = leadEntity();
        for (int dv = 0; dv < first.rows; dv++) {
            for (int du = 0; du < first.columns; du++) {
                BlockPos pos = first.worldPosition.relative(DisplayWalls.right(first.facing()), du).above(dv);
                if (level != null && level.getBlockEntity(pos) instanceof HologramProjectorBlockEntity member) {
                    member.setPages(pages);
                }
            }
        }
        setPages(pages);
    }

    /** Sets this projector's own pages (server); the screen's worker follows a new shown page. */
    void setPages(ProjectorPages pages) {
        if (this.pages.equals(pages)) {
            return;
        }
        boolean shownChanged = !this.pages.shown().equals(pages.shown());
        this.pages = pages;
        changed();
        if (shownChanged) {
            worker.settingsChanged();
        }
    }

    /** A rule changed what the panel shows ({@link ProjectorRules}); clients follow with the next block update. */
    void rulesChanged() {
        changed();
    }

    /**
     * Sets where the panel floats, fitted to the group's size; on a lead that is the group's projection. Turning
     * {@link ProjectorSettings#standalone} on or off re-forms the groups around it. Server side.
     */
    public void setProjector(ProjectorSettings value) {
        ProjectorSettings fitted = value.standalone() == projector.standalone()
                ? value.fitted(capWidth, capHeight)
                : value;
        if (fitted.equals(projector)) {
            return;
        }
        boolean regroup = fitted.standalone() != projector.standalone();
        projector = fitted;
        changed();
        power.wake();
        if (regroup && level instanceof ServerLevel serverLevel) {
            ProjectorGroups.removed(serverLevel, worldPosition, facing());
            ProjectorGroups.reform(serverLevel, worldPosition);
        }
    }

    /** Makes this projector a member of the group led from {@code lead}; the lead's projection fits the new size. */
    void setGroup(BlockPos lead, int columns, int rows, int capWidth, int capHeight) {
        BlockPos offset = lead.subtract(worldPosition);
        boolean leads = offset.equals(BlockPos.ZERO);
        int c = leads ? columns : 1;
        int r = leads ? rows : 1;
        int w = leads ? capWidth : ownMaxSize();
        int h = leads ? capHeight : ownMaxSize();
        if (offset.equals(leadOffset) && c == this.columns && r == this.rows && w == capWidth() && h == capHeight()) {
            // Settings from a placed item or an earlier, larger group may still be too large for this group.
            ProjectorSettings fitted = projector.fitted(w, h);
            if (!fitted.equals(projector)) {
                projector = fitted;
                changed();
                power.wake();
            }
            syncWorker();
            return;
        }
        leadOffset = offset;
        this.columns = c;
        this.rows = r;
        this.capWidth = w;
        this.capHeight = h;
        projector = projector.fitted(w, h);
        if (!leads) {
            lit = false;
            worker.chart().clear();
        }
        changed();
        power.wake();
        syncWorker();
        worker.settingsChanged();
    }

    /**
     * Runs the screen's worker only on a lit lead: a dark or unresearched panel shows nothing, so it watches nothing
     * and costs nothing. Server side.
     */
    private void syncWorker() {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (isLead() && lit && !isRemoved()) {
            if (!worker.isStarted()) {
                worker.start(serverLevel);
                worker.settingsChanged();
            }
        } else {
            worker.stop();
        }
    }

    /** Lights the panel or puts it out; clients follow with the next block update. */
    void setLit(boolean lit) {
        if (this.lit != lit) {
            this.lit = lit;
            if (level != null && !level.isClientSide()) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            }
            syncWorker();
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return !isRemoved() && player.canInteractWithBlock(worldPosition, REACH_BUFFER);
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // PLATFORM-LEAK: NeoForge's IBlockEntityExtension hook, through the base class.
    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel) {
            // The worker starts once the panel lights.
            power.start();
            schedule(rules);
        }
    }

    @Override
    public void setRemoved() {
        worker.stop();
        power.removed();
        super.setRemoved();
    }

    /** A new owner may lack the research the old one had: the draw looks again. */
    @Override
    public void setOwner(OwnerRecord owner) {
        super.setOwner(owner);
        power.wake();
    }

    @Override
    public void networkChanged(@Nullable StorageNetwork network) {
        worker.networkChanged(network);
        terminal.networkChanged();
        if (network == null) {
            // The time off a network costs nothing; the next network pays the first interval in advance.
            power.reset();
            setLit(false);
        }
        power.wake();
    }

    /** Whether the panel is lit, or why not; the drawn energy with the details. */
    @Override
    public void addGlance(BlockInfoRequest request, BlockInfoSink sink) {
        HologramProjectorBlockEntity first = leadEntity();
        sink.line(Component.translatable(first.lit ? ProjectorContent.LIT_KEY : ProjectorContent.DARK_KEY));
    }

    @Override
    public void addDetails(BlockInfoRequest request, BlockInfoSink sink) {
        HologramProjectorBlockEntity first = leadEntity();
        sink.line(Component.translatable(ProjectorContent.SIZE_KEY, first.projector.width(), first.projector.height(),
                first.columns * first.rows));
        sink.line(Component.translatable(ProjectorContent.DRAW_KEY, InfoFormat.number(first.drawPerSecond())));
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (!settings().equals(DisplaySettings.DEFAULT)) {
            components.set(ModDataComponents.DISPLAY_SETTINGS.get(), settings());
        }
        if (pages.count() > 1) {
            components.set(ProjectorContent.PAGES.get(), pages);
        }
        if (!projector.equals(ProjectorSettings.DEFAULT)) {
            components.set(ProjectorContent.SETTINGS.get(), projector);
        }
    }

    @Override
    protected void applyImplicitComponents(BlockEntity.DataComponentInput portInput) {
        DataComponentHolder components = ComponentInputs.holder(portInput::get);
        super.applyImplicitComponents(portInput);
        DisplaySettings read = DisplayItems.read(components);
        ProjectorPages kept = components.get(ProjectorContent.PAGES.get());
        pages = kept != null ? kept : ProjectorPages.of(read == null ? DisplaySettings.DEFAULT : read);
        ProjectorSettings placement = components.get(ProjectorContent.SETTINGS.get());
        // An item from a larger group or an advanced projector may carry more than this projector projects alone.
        projector = (placement == null ? ProjectorSettings.DEFAULT : placement).fitted(capWidth, capHeight);
    }

    @Override
    protected void saveAdditional(CompoundTag portTag, HolderLookup.Provider portRegistries) {
        ValueOutput output = TagValueOutput.wrap(PortSaving.reporter(this), portRegistries, portTag);
        super.saveAdditional(portTag, portRegistries);
        output.store(DISPLAY, DisplaySettings.CODEC, settings());
        output.store(PAGES, ProjectorPages.CODEC, pages);
        output.store(PROJECTOR, ProjectorSettings.CODEC, projector);
        output.store(LEAD, BlockPos.CODEC, leadOffset);
        output.putInt(COLUMNS, columns);
        output.putInt(ROWS, rows);
        output.putInt(CAP_WIDTH, capWidth);
        output.putInt(CAP_HEIGHT, capHeight);
        if (isLead()) {
            worker.chart().save(output);
            ProjectorRules.Content content = rules.saved();
            if (!content.equals(ProjectorRules.Content.NONE)) {
                output.store(RULES, ProjectorRules.Content.CODEC, content);
            }
        }
    }

    @Override
    protected void loadSaved(ValueInput input) {
        super.loadSaved(input);
        DisplaySettings display = input.read(DISPLAY, DisplaySettings.CODEC).orElse(DisplaySettings.DEFAULT);
        // A projector saved before pages has its display settings as its one page.
        readShared(input.read(PAGES, ProjectorPages.CODEC).orElseGet(() -> ProjectorPages.of(display)),
                input.read(PROJECTOR, ProjectorSettings.CODEC).orElse(ProjectorSettings.DEFAULT),
                input.read(LEAD, BlockPos.CODEC).orElse(BlockPos.ZERO), Nbt.getIntOr(input, COLUMNS, 1),
                Nbt.getIntOr(input, ROWS, 1), Nbt.getIntOr(input, CAP_WIDTH, 0), Nbt.getIntOr(input, CAP_HEIGHT, 0));
        // Only the update tag carries it; a saved projector lights again once its network pays.
        lit = Nbt.getBooleanOr(input, LIT, false);
        worker.chart().load(input);
        rules.load(input.read(RULES, ProjectorRules.Content.CODEC).orElse(ProjectorRules.Content.NONE));
    }

    /** Takes saved or synced values, clamped: a saved group is never larger than {@link ProjectorGroups} allows. */
    private void readShared(ProjectorPages shared, ProjectorSettings placement, BlockPos lead, int savedColumns,
            int savedRows, int savedWidth, int savedHeight) {
        pages = shared;
        leadOffset = lead;
        columns = Math.clamp(savedColumns, 1, ProjectorGroups.MAX_SIDE);
        rows = Math.clamp(savedRows, 1, ProjectorGroups.MAX_SIDE);
        capWidth = savedWidth <= 0 ? ownMaxSize() : Math.clamp(savedWidth, 1, ProjectorSettings.MAX_SIZE);
        capHeight = savedHeight <= 0 ? ownMaxSize() : Math.clamp(savedHeight, 1, ProjectorSettings.MAX_SIZE);
        projector = placement.fitted(capWidth, capHeight);
    }

    /**
     * The chart changed; it is saved with the lead and reaches clients by payload only, so only the chunk is marked
     * unsaved.
     */
    @Override
    public void recordChanged() {
        if (level != null) {
            level.blockEntityChanged(worldPosition);
        }
    }

    /** The shown page, group, rule content and whether the panel is lit; the owner stays on the server. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        DisplaySettings.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), settings())
                .ifSuccess(encoded -> tag.put(DISPLAY, encoded));
        if (!rules.content().equals(ProjectorRules.Content.NONE)) {
            ProjectorRules.Content.CODEC.encodeStart(NbtOps.INSTANCE, rules.content())
                    .ifSuccess(encoded -> tag.put(RULES, encoded));
        }
        ProjectorSettings.CODEC.encodeStart(NbtOps.INSTANCE, projector)
                .ifSuccess(encoded -> tag.put(PROJECTOR, encoded));
        BlockPos.CODEC.encodeStart(NbtOps.INSTANCE, leadOffset).ifSuccess(encoded -> tag.put(LEAD, encoded));
        tag.putInt(COLUMNS, columns);
        tag.putInt(ROWS, rows);
        tag.putInt(CAP_WIDTH, capWidth);
        tag.putInt(CAP_HEIGHT, capHeight);
        tag.putBoolean(LIT, lit);
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}

package dev.silencebound.maxtech.storage.hologram;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.display.DisplayMenu;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.label.LabelMenu;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkAccess;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A projector group's projection screen (owner 2026-12-03: all setup here, as values, no in-world handles): size,
 * offsets and angles as steppers, the colour, face-player, scanlines and stand-alone switches, the pages, and a button
 * to the display settings for what the shown page shows. Every button is a vanilla menu button click the server checks
 * against full access and applies through {@link ProjectorSettings#step}, so a client can only ask for one step within
 * the ranges and the group's size; values travel back as data slots. No slots, no payload of its own.
 */
public final class ProjectorMenu extends AbstractContainerMenu implements LabelMenu {
    public static final int WIDTH = 176;
    public static final int HEIGHT = 216;
    /** Steppers: {@code field.id() * 4}, plus 1 for up and 2 for a large (sneaking) step. */
    public static final int STEP_BASE = 0;
    public static final int TOGGLE_FACE = 32;
    public static final int TOGGLE_SCANLINES = 33;
    public static final int TOGGLE_STANDALONE = 34;
    public static final int CYCLE_COLOUR = 35;
    public static final int OPEN_CONTENT = 36;
    public static final int CYCLE_STYLE = 37;
    public static final int PAGE_PREVIOUS = 38;
    public static final int PAGE_NEXT = 39;
    public static final int PAGE_ADD = 40;
    public static final int PAGE_REMOVE = 41;
    public static final int CYCLE_PRESS = 42;

    private static final ProjectorSettings.Field[] FIELDS = ProjectorSettings.Field.values();
    /** After the stepped fields. */
    private static final int FLAGS = 8;
    private static final int ACCENT = FLAGS + 1;
    private static final int CAP_WIDTH = FLAGS + 2;
    private static final int CAP_HEIGHT = FLAGS + 3;
    private static final int COLUMNS = FLAGS + 4;
    private static final int ROWS = FLAGS + 5;
    private static final int DRAW = FLAGS + 6;
    private static final int STYLE = FLAGS + 7;
    private static final int PAGE = FLAGS + 8;
    private static final int PAGE_COUNT = FLAGS + 9;
    private static final int PRESS = FLAGS + 10;
    private static final int SLOTS = FLAGS + 11;
    private static final int FACE_BIT = 1;
    private static final int SCANLINES_BIT = 2;
    private static final int STANDALONE_BIT = 4;
    private static final int LIT_BIT = 8;

    private final @Nullable HologramProjectorBlockEntity projector;
    private final DataSlot[] data = new DataSlot[SLOTS];

    private ProjectorMenu(int containerId, @Nullable HologramProjectorBlockEntity projector) {
        super(ProjectorContent.MENU.get(), containerId);
        this.projector = projector;
        for (int i = 0; i < SLOTS; i++) {
            data[i] = projector == null ? DataSlot.standalone() : live(projector, i);
            addDataSlot(data[i]);
        }
    }

    /** The client's menu; data slots fill it. */
    public static ProjectorMenu fromNetwork(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        buffer.readBlockPos();
        return new ProjectorMenu(containerId, null);
    }

    /** The server's menu over {@code projector}'s live settings; GameTests build it directly. */
    public static ProjectorMenu forProjector(int containerId, HologramProjectorBlockEntity projector) {
        return new ProjectorMenu(containerId, projector);
    }

    /** Opens the projection screen of {@code projector} (a group's lead) for {@code player}. */
    public static void open(ServerPlayer player, HologramProjectorBlockEntity projector, Component title) {
        Platform.get().menus().open(player,
                new SimpleMenuProvider((id, inventory, opener) -> forProjector(id, projector), title),
                buffer -> buffer.writeBlockPos(projector.getBlockPos()));
    }

    private static DataSlot live(HologramProjectorBlockEntity projector, int index) {
        return new DataSlot() {
            @Override
            public int get() {
                ProjectorSettings settings = projector.projector();
                if (index < FLAGS) {
                    return settings.get(FIELDS[index]);
                }
                return switch (index) {
                    case FLAGS -> (settings.facePlayer() ? FACE_BIT : 0) | (settings.scanlines() ? SCANLINES_BIT : 0)
                            | (settings.standalone() ? STANDALONE_BIT : 0) | (projector.lit() ? LIT_BIT : 0);
                    case ACCENT -> projector.settings().accent();
                    case CAP_WIDTH -> projector.capWidth();
                    case CAP_HEIGHT -> projector.capHeight();
                    case COLUMNS -> projector.groupColumns();
                    case ROWS -> projector.groupRows();
                    case STYLE -> settings.style().id();
                    case PAGE -> projector.pages().page();
                    case PRESS -> settings.pressLevel().id();
                    case PAGE_COUNT -> projector.pages().count();
                    // Data slots carry a short.
                    default -> (int) Math.min(Short.MAX_VALUE, projector.drawPerSecond());
                };
            }

            @Override
            public void set(int value) {
                // Server side; the screen changes values through button clicks only.
            }
        };
    }

    /** The value of {@code field} as the server last sent it. */
    public int value(ProjectorSettings.Field field) {
        return data[field.id()].get();
    }

    public boolean facePlayer() {
        return (data[FLAGS].get() & FACE_BIT) != 0;
    }

    public boolean scanlines() {
        return (data[FLAGS].get() & SCANLINES_BIT) != 0;
    }

    public boolean standalone() {
        return (data[FLAGS].get() & STANDALONE_BIT) != 0;
    }

    public boolean lit() {
        return (data[FLAGS].get() & LIT_BIT) != 0;
    }

    /** The panel's colour (RGB): the display accent. */
    public int colour() {
        int accent = data[ACCENT].get();
        return DisplaySettings.ACCENTS.getInt(Math.clamp(accent, 0, DisplaySettings.ACCENTS.size() - 1));
    }

    public int capWidth() {
        return data[CAP_WIDTH].get();
    }

    public int capHeight() {
        return data[CAP_HEIGHT].get();
    }

    public int columns() {
        return data[COLUMNS].get();
    }

    public int rows() {
        return data[ROWS].get();
    }

    /** Panel, spinning item or chart. */
    public ProjectionStyle style() {
        return ProjectionStyle.byId(data[STYLE].get());
    }

    /** The access a button press needs. */
    public AccessLevel pressLevel() {
        return AccessLevel.byId(data[PRESS].get());
    }

    /** The shown page, 0-based. */
    public int page() {
        return data[PAGE].get();
    }

    /** How many pages the group has. */
    public int pageCount() {
        return Math.max(1, data[PAGE_COUNT].get());
    }

    public int drawPerSecond() {
        return data[DRAW].get();
    }

    /** The button id that steps {@code field} up or down, large while sneaking. */
    public static int stepId(ProjectorSettings.Field field, boolean up, boolean large) {
        return STEP_BASE + field.id() * 4 + (up ? 1 : 0) + (large ? 2 : 0);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        HologramProjectorBlockEntity current = projector;
        if (current == null || current.isRemoved() || !NetworkAccess.canConfigure(player, current)) {
            return false;
        }
        ProjectorSettings settings = current.projector();
        if (id >= STEP_BASE && id < STEP_BASE + FIELDS.length * 4) {
            int step = id - STEP_BASE;
            current.setProjector(settings.step(FIELDS[step / 4], (step & 1) != 0, (step & 2) != 0, current.capWidth(),
                    current.capHeight()));
            return true;
        }
        switch (id) {
            case TOGGLE_FACE -> current.setProjector(settings.withFacePlayer(!settings.facePlayer()));
            case TOGGLE_SCANLINES -> current.setProjector(settings.withScanlines(!settings.scanlines()));
            case TOGGLE_STANDALONE -> current.setProjector(settings.withStandalone(!settings.standalone()));
            case CYCLE_STYLE -> current.setProjector(settings.withStyle(settings.style().next()));
            case CYCLE_PRESS -> current.setProjector(settings.withPressLevel(settings.nextPressLevel()));
            case PAGE_PREVIOUS -> current.applyPages(current.pages().withPage(current.pages().page() - 1));
            case PAGE_NEXT -> current.applyPages(current.pages().withPage(current.pages().page() + 1));
            case PAGE_ADD -> current.applyPages(current.pages().added());
            case PAGE_REMOVE -> current.applyPages(current.pages().removed());
            case CYCLE_COLOUR -> {
                DisplaySettings display = current.settings();
                current.applySettings(display.withAccent((display.accent() + 1) % DisplaySettings.ACCENTS.size()));
            }
            case OPEN_CONTENT -> {
                if (player instanceof ServerPlayer serverPlayer) {
                    DisplayMenu.open(serverPlayer, current, current.getBlockPos(), -1,
                            current.getBlockState().getBlock().getName());
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        HologramProjectorBlockEntity current = projector;
        return current == null || current.stillValid(player);
    }

    @Override
    public @Nullable NetworkDevice labelDevice() {
        return projector;
    }
}

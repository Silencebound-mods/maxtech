package dev.silencebound.maxtech.lib.client.menu;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.menu.MenuValueView;
import dev.silencebound.maxtech.lib.api.menu.PortValue;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.transfer.PortFaceMode;
import dev.silencebound.maxtech.lib.api.transfer.RelativeFace;
import dev.silencebound.maxtech.lib.client.gui.OverItems;
import dev.silencebound.maxtech.lib.menu.DefinedMenu;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractWidget;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonInfo;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A {@link Layout.Faces} node on screen: the block preview on top, then (with several kinds) a row of kind buttons and
 * one block net of face buttons for the chosen kind, three wide with back in the bottom right corner, named relative to
 * the host's facing ({@link RelativeFace}) or absolutely without one. Each face button shows the block next to the host
 * on that side, small, framed in the face's mode colour (push orange, pull blue, off none); the neighbours are read
 * from the client's level at most once a tick while the screen is open (a multiblock's are those of the block the menu
 * was opened on). A left click asks the server for the next mode the kind allows, a right click for the previous one;
 * with Shift a click resets the face to off, with Ctrl it steps the face and gives all six faces that mode (one server
 * action). The preview turns with a left drag, shows the chosen kind (the first at the start, kept while the screen is
 * open), and a click on one of its faces works like that face's button. Every face's tooltip names it, its kind and
 * mode; the widget narrates the hovered face. Client thread.
 */
final class FacesWidget extends ExtractWidget {
    /** The colour of a pushing face. */
    static final int PUSH = 0xFFE0802A;
    /** The colour of a pulling face. */
    static final int PULL = 0xFF2F82D8;
    /** Pixels a press may move and still count as a click on the preview, not a drag. */
    private static final double CLICK_SLOP = 3.0;
    /** GUI pixels per block in the preview: its diagonal fits the preview's height. */
    private static final float PREVIEW_SCALE = Layout.FACES_PREVIEW / 1.8F;
    /**
     * Where each relative face ({@link RelativeFace} order) sits in a net, in cells: top above front, then left, front
     * and right, bottom below front and back in the bottom right corner. The top right cell holds the kind's name when
     * there is a single kind.
     */
    private static final int[][] CELLS = {{1, 1}, {2, 2}, {0, 1}, {2, 1}, {1, 0}, {1, 2}};
    /** How far a neighbour's render sits inside its button: the mode frame's width. */
    private static final int FRAME = 2;
    /** The neighbour's render is this much of a full 16 pixel item. */
    private static final float ICON_SCALE = (Layout.FACE - 2 * FRAME) / 16.0F;
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final RelativeFace[] FACES = RelativeFace.values();

    private final Layout.Faces node;
    private final PortValue port;
    private final DefinedMenu<?> menu;
    private final AccentTheme theme;
    private float yaw;
    private float pitch;
    private int shownKind;
    private boolean turned;
    private double pressX;
    private double pressY;
    private boolean pressedPreview;
    /** The blocks next to the host by {@code get3DDataValue}, as last read, and what each face button shows. */
    private final BlockState[] neighbours = new BlockState[6];
    private final ItemStack[] icons = new ItemStack[6];
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private long readTick = Long.MIN_VALUE;
    private long readPos;

    FacesWidget(int x, int y, Layout.Faces node, DefinedMenu<?> menu, AccentTheme theme) {
        super(x, y, node.width(), node.height(), Component.translatable(FaceTexts.PREVIEW_KEY));
        this.node = node;
        this.port = node.port();
        this.menu = menu;
        this.theme = theme;
        Arrays.fill(neighbours, Blocks.AIR.defaultBlockState());
        Arrays.fill(icons, ItemStack.EMPTY);
    }

    /** Where {@code face} sits in a net: its column and row, in cells. */
    static int[] cell(RelativeFace face) {
        for (int f = 0; f < FACES.length; f++) {
            if (FACES[f] == face) {
                return CELLS[f].clone();
            }
        }
        throw new IllegalArgumentException(face.name());
    }

    /** The colour a face in {@code mode} shows, or 0 for none. */
    static int tint(PortFaceMode mode) {
        return switch (mode) {
            case PUSH -> PUSH;
            case PULL -> PULL;
            case OFF -> 0;
        };
    }

    private MenuValueView values() {
        return menu.values();
    }

    /** The facing faces are named against: the host's, or north for one without (names are then absolute). */
    private Direction reference() {
        return port.facing(values()).orElse(Direction.NORTH);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!turned) {
            Direction facing = reference();
            yaw = FacePick.startYaw(facing);
            pitch = FacePick.startPitch(facing);
            turned = true;
        }
        readNeighbours(minecraft);
        Hit hit = hit(mouseX, mouseY);
        extractPreview(graphics, hit);
        extractSwitcher(graphics, mouseX, mouseY);
        extractNet(graphics, shownKind, hit, mouseX, mouseY);
        if (hit != null) {
            graphics.setComponentTooltipForNextFrame(minecraft.font, tooltip(hit), mouseX, mouseY);
        }
    }

    private void extractPreview(GuiGraphicsExtractor graphics, @Nullable Hit hit) {
        int x = getX();
        int y = getY();
        graphics.fill(x, y, x + width, y + Layout.FACES_PREVIEW, Accent.palette().slotEdge());
        graphics.fill(x + 1, y + 1, x + width - 1, y + Layout.FACES_PREVIEW - 1, Accent.palette().slot());
        ResourceType<?> kind = node.kinds().get(shownKind);
        int blockId = port.blockState(values()).map(Block::getId).orElse(-1);
        int hovered = hit != null ? hit.face().get3DDataValue() : -1;
        graphics.submitPictureInPictureRenderState(
                new FacePreviewState(blockId, port.faces(values(), kind), hovered, yaw, pitch, x + 1, y + 1,
                        x + width - 1, y + Layout.FACES_PREVIEW - 1, PREVIEW_SCALE, graphics.peekScissorStack()));
    }

    /** The row of kind buttons, drawn only with several kinds; the chosen one is lit with an accent line under it. */
    private void extractSwitcher(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int count = node.kinds().size();
        if (count < 2) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        int top = getY() + node.switcherY();
        for (int k = 0; k < count; k++) {
            int left = getX() + switcherEdge(k, count, width);
            int w = switcherEdge(k + 1, count, width) - switcherEdge(k, count, width) - (k + 1 < count ? 1 : 0);
            boolean chosen = k == shownKind;
            boolean over = switcherAt(mouseX - getX(), mouseY - getY()) == k;
            Accent.button(graphics, minecraft.font, left, top, w, Layout.FACES_SWITCHER, kindName(node.kinds().get(k)),
                    over || chosen, mouseX, mouseY, theme);
            if (chosen) {
                graphics.fill(left + 1, top + Layout.FACES_SWITCHER - 2, left + w - 1, top + Layout.FACES_SWITCHER - 1,
                        Accent.theme(theme).text());
            }
        }
    }

    /** The left edge of kind button {@code k} of {@code count} in a row {@code total} wide. */
    static int switcherEdge(int k, int count, int total) {
        return k * total / count;
    }

    /** The kind button at node-relative {@code rx}, {@code ry}, or -1. */
    private int switcherAt(double rx, double ry) {
        int count = node.kinds().size();
        if (count < 2 || ry < node.switcherY() || ry >= node.switcherY() + Layout.FACES_SWITCHER || rx < 0
                || rx >= width) {
            return -1;
        }
        for (int k = 0; k < count; k++) {
            if (rx < switcherEdge(k + 1, count, width)) {
                return k;
            }
        }
        return -1;
    }

    private void extractNet(GuiGraphicsExtractor graphics, int k, @Nullable Hit hit, int mouseX, int mouseY) {
        ResourceType<?> kind = node.kinds().get(k);
        int top = getY() + node.netY();
        Minecraft minecraft = Minecraft.getInstance();
        if (node.kinds().size() == 1) {
            // The kind's name in the free top right corner of the net and the room right of it.
            int nameX = getX() + 2 * Layout.FACE + 2;
            Accent.text(graphics, minecraft.font, kindName(kind), nameX, top + 5, getX() + width - nameX,
                    Accent.theme(theme).text(), mouseX, mouseY);
        }
        Set<PortFaceMode> allowed = port.allowed(values(), kind);
        boolean fixed = allowed.size() <= 1;
        Direction facing = reference();
        for (int f = 0; f < FACES.length; f++) {
            Direction face = FACES[f].toAbsolute(facing);
            int cx = getX() + CELLS[f][0] * Layout.FACE;
            int cy = top + CELLS[f][1] * Layout.FACE;
            boolean over = hit != null && hit.face() == face && !hit.preview();
            Accent.face(graphics, cx, cy, Layout.FACE, Layout.FACE, over && !fixed, theme);
            int colour = tint(port.mode(values(), kind, face));
            if (colour != 0) {
                int x1 = cx + Layout.FACE;
                int y1 = cy + Layout.FACE;
                graphics.fill(cx, cy, x1, cy + FRAME, colour);
                graphics.fill(cx, y1 - FRAME, x1, y1, colour);
                graphics.fill(cx, cy + FRAME, cx + FRAME, y1 - FRAME, colour);
                graphics.fill(x1 - FRAME, cy + FRAME, x1, y1 - FRAME, colour);
            }
            ItemStack icon = icons[face.get3DDataValue()];
            if (!icon.isEmpty()) {
                PoseStack pose = graphics.graphics().pose();
                pose.pushPose();
                pose.translate(cx + FRAME, cy + FRAME, 0.0F);
                pose.scale(ICON_SCALE, ICON_SCALE, 1.0F);
                graphics.fakeItem(icon, 0, 0);
                pose.popPose();
            }
            if (fixed) {
                // Over the neighbour's render, which sits above anything drawn at the screen's own depth.
                OverItems.push(graphics);
                graphics.fill(cx + 1, cy + 1, cx + Layout.FACE - 1, cy + Layout.FACE - 1, 0x80000000);
                OverItems.pop(graphics);
            }
        }
    }

    /**
     * Reads the blocks next to the host from the client's level, at most once a tick (and when the host changes), and
     * the item each face button shows for its block: what pick-block gives, nothing for air.
     */
    private void readNeighbours(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        Optional<BlockPos> host = port.pos(values());
        Player player = minecraft.player;
        if (level == null || player == null || host.isEmpty()) {
            return;
        }
        long packed = host.get().asLong();
        long tick = level.getGameTime();
        if (tick == readTick && packed == readPos) {
            return;
        }
        readTick = tick;
        readPos = packed;
        for (Direction direction : DIRECTIONS) {
            cursor.setWithOffset(host.get(), direction);
            BlockState state = level.getBlockState(cursor);
            int at = direction.get3DDataValue();
            if (state.equals(neighbours[at])) {
                continue;
            }
            neighbours[at] = state;
            BlockPos next = cursor.immutable();
            icons[at] = state.isAir()
                    ? ItemStack.EMPTY
                    : state.getCloneItemStack(
                            new BlockHitResult(Vec3.atCenterOf(next), direction.getOpposite(), next, false), level,
                            next, player);
        }
    }

    private Component kindName(ResourceType<?> kind) {
        return Component.translatableWithFallback(FaceTexts.storedKey(kind), kind.id().getPath());
    }

    private Component faceName(Direction face) {
        Optional<Direction> facing = port.facing(values());
        if (facing.isEmpty()) {
            return Component.translatable(FaceTexts.directionKey(face));
        }
        return Component.translatable(FaceTexts.FACE_KEY,
                Component.translatable(FaceTexts.relativeKey(RelativeFace.of(facing.get(), face))),
                Component.translatable(FaceTexts.directionKey(face)));
    }

    private List<Component> tooltip(Hit hit) {
        ResourceType<?> kind = node.kinds().get(hit.kind());
        List<Component> lines = new ArrayList<>();
        lines.add(faceName(hit.face()));
        if (port.pos(values()).isPresent()) {
            BlockState neighbour = neighbours[hit.face().get3DDataValue()];
            lines.add(neighbour.isAir()
                    ? Component.translatable(FaceTexts.NO_NEIGHBOUR_KEY)
                    : Component.translatable(FaceTexts.NEIGHBOUR_KEY, neighbour.getBlock().getName()));
        }
        lines.add(Component.translatable(FaceTexts.MODE_KEY, kindName(kind),
                Component.translatable(FaceTexts.modeKey(port.mode(values(), kind, hit.face())))));
        boolean fixed = port.allowed(values(), kind).size() <= 1;
        lines.add(Component.translatable(fixed ? FaceTexts.FIXED_KEY : FaceTexts.HINT_KEY));
        if (!fixed) {
            lines.add(Component.translatable(FaceTexts.MODIFIER_KEY).withStyle(ChatFormatting.DARK_GRAY));
        }
        return lines;
    }

    /** What the mouse is over: a face of the chosen kind, in the net or on the preview; null for nothing. */
    private @Nullable Hit hit(double mouseX, double mouseY) {
        double rx = mouseX - getX();
        double ry = mouseY - getY();
        if (rx < 0 || rx >= width || ry < 0 || ry >= height) {
            return null;
        }
        if (ry < Layout.FACES_PREVIEW) {
            Direction face = FacePick.pick(yaw, pitch, PREVIEW_SCALE, rx - width / 2.0,
                    ry - Layout.FACES_PREVIEW / 2.0);
            return face == null ? null : new Hit(shownKind, face, true);
        }
        double ny = ry - node.netY();
        if (ny < 0 || ny >= Layout.FACES_NET_HEIGHT) {
            return null;
        }
        int column = (int) (rx / Layout.FACE);
        int row = (int) (ny / Layout.FACE);
        Direction facing = reference();
        for (int f = 0; f < FACES.length; f++) {
            if (CELLS[f][0] == column && CELLS[f][1] == row) {
                return new Hit(shownKind, FACES[f].toAbsolute(facing), false);
            }
        }
        return null;
    }

    @Override
    protected boolean isValidClickButton(MouseButtonInfo info) {
        return info.button() == 0 || info.button() == 1;
    }

    @Override
    public void playDownSound(SoundManager sounds) {
        // Played on a face click instead: a press that turns the preview makes no sound.
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        pressX = event.x();
        pressY = event.y();
        pressedPreview = event.y() - getY() < Layout.FACES_PREVIEW;
        int chosen = switcherAt(event.x() - getX(), event.y() - getY());
        if (chosen >= 0) {
            shownKind = chosen;
            playButtonClickSound(Minecraft.getInstance().getSoundManager());
            pressedPreview = false;
        } else if (event.button() == 1 || !pressedPreview) {
            ask(hit(event.x(), event.y()), event.button() == 1);
            pressedPreview = false;
        }
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dx, double dy) {
        if (pressedPreview && event.button() == 0) {
            yaw += (float) dx * FacePick.DEGREES_PER_PIXEL;
            pitch = Math.clamp(pitch + (float) dy * FacePick.DEGREES_PER_PIXEL, -FacePick.MAX_PITCH,
                    FacePick.MAX_PITCH);
        }
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        if (pressedPreview && event.button() == 0 && Math.abs(event.x() - pressX) <= CLICK_SLOP
                && Math.abs(event.y() - pressY) <= CLICK_SLOP) {
            ask(hit(event.x(), event.y()), false);
        }
        pressedPreview = false;
    }

    /**
     * What a click on a face asks for: {@code mode} on one face, or on all six when {@code all}.
     *
     * @param mode
     *            the mode wanted
     * @param all
     *            whether it goes to every face of the kind
     */
    record Step(PortFaceMode mode, boolean all) {
    }

    /**
     * The step a click on a face with mode {@code current} asks for, or null for none: Shift resets the face to off,
     * Ctrl steps like a plain click (back for {@code back}) and gives every face that mode, a plain click only steps
     * the face.
     */
    static @Nullable Step step(PortFaceMode current, Set<PortFaceMode> allowed, boolean back, boolean shift,
            boolean ctrl) {
        if (allowed.size() <= 1) {
            return null;
        }
        if (shift) {
            return current == PortFaceMode.OFF ? null : new Step(PortFaceMode.OFF, false);
        }
        PortFaceMode wanted = back ? previous(current, allowed) : current.next(allowed);
        return wanted == current ? null : new Step(wanted, ctrl);
    }

    /** Asks the server for the hit face's next or previous mode, with Shift or Ctrl held its reset or whole side. */
    private void ask(@Nullable Hit hit, boolean back) {
        Minecraft minecraft = Minecraft.getInstance();
        if (hit == null || minecraft.gameMode == null) {
            return;
        }
        ResourceType<?> kind = node.kinds().get(hit.kind());
        Step step = step(port.mode(values(), kind, hit.face()), port.allowed(values(), kind), back,
                Screen.hasShiftDown(), Screen.hasControlDown());
        if (step == null) {
            return;
        }
        int id = step.all()
                ? menu.allFacesButton(port, kind, step.mode())
                : menu.faceButton(port, kind, hit.face(), step.mode());
        if (id >= 0) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
            playButtonClickSound(minecraft.getSoundManager());
        }
    }

    /** The mode before {@code mode} in the order off, push, pull among {@code allowed}. */
    static PortFaceMode previous(PortFaceMode mode, Set<PortFaceMode> allowed) {
        PortFaceMode step = mode;
        // With three modes, two steps forward are one step back.
        for (int i = 0; i < 2; i++) {
            PortFaceMode next = step.next(allowed);
            if (next == mode) {
                return step;
            }
            step = next;
        }
        return step;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }

    /** A face under the mouse: the chosen kind's position, the absolute face, and whether it is on the preview. */
    private record Hit(int kind, Direction face, boolean preview) {
    }
}

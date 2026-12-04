package dev.silencebound.maxtech.storage.tool.goggles;

import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.highlight.HighlightRequest;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.analyzer.AnalyzerReport;
import dev.silencebound.maxtech.storage.analyzer.RouteTrace;
import dev.silencebound.maxtech.storage.api.StorageDevice;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.part.CablePart;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * What the network goggles show (M6e, PRD 7.2 Diagnostics): an action bar line for the node the wearer looks at (its
 * zone, segment load and channels, route length) and a through-wall overlay of the network around the wearer: route
 * segments coloured by load as the analyzer draws them, a white box where a zone starts and an amber box on each
 * painted zone border. In {@link GogglesMode#DEVICES} the overlay is a box on every device instead, coloured by its
 * role ({@link #roleColour}); a cable part's box sits on its face. Built on the goggles' cadence from cached network
 * state, only for networks the wearer may access. Server thread.
 */
public final class GogglesView {
    /** The overlay's channel; each refresh replaces the last. */
    public static final ResourceLocation CHANNEL = MaxtechStorage.id("goggles");
    /** How far from the wearer the overlay draws nodes, per axis; smaller than the analyzer's, as it is resent. */
    public static final int RADIUS = 24;
    /** Most shapes one overlay sends, a quarter of Lib's limit, since the goggles resend it. */
    public static final int MAX_SHAPES = HighlightRequest.MAX_SHAPES / 4;
    static final int ZONE_START_COLOUR = 0xFFFFFFFF;
    static final int BORDER_COLOUR = 0xFFFFA000;
    static final int CONTROLLER_COLOUR = 0xFF46B2BD;
    static final int STORAGE_COLOUR = 0xFF55DD55;
    static final int ACCESS_COLOUR = 0xFFFFFF55;
    static final int TRANSFER_COLOUR = 0xFFFF8833;
    static final int OTHER_COLOUR = 0xFFBB77FF;
    private static final double BLOCK_HALF = 0.52;
    private static final double PART_HALF = 0.2;
    private static final double PART_OFFSET = 0.32;
    static final String READOUT_KEY = "info." + MaxtechStorage.MOD_ID + ".goggles.readout";
    static final String READOUT_ROOT_KEY = "info." + MaxtechStorage.MOD_ID + ".goggles.readout_root";
    static final String BORDER_KEY = "info." + MaxtechStorage.MOD_ID + ".goggles.border";

    private GogglesView() {
    }

    /** The action bar line for {@code node} in {@code network}. */
    public static Component readout(NetworkState network, long node) {
        int zone = network.zone(node);
        MutableComponent line;
        if (network.routeParent(node) == Long.MIN_VALUE) {
            line = Component.translatable(READOUT_ROOT_KEY, InfoFormat.number(network.id()), InfoFormat.number(zone));
        } else {
            RouteTrace trace = RouteTrace.of(network, node);
            line = Component.translatable(READOUT_KEY, InfoFormat.number(network.id()), InfoFormat.number(zone),
                    InfoFormat.number(network.segmentLoad(node)), InfoFormat.number(network.segmentCapacity(node)),
                    InfoFormat.number(trace.segments().size()) + (trace.truncated() ? "+" : ""));
        }
        if (network.isZoneBorder(node)) {
            line.append(Component.translatable(BORDER_KEY));
        }
        return line;
    }

    /** The overlay of {@code network} around {@code centre}, lasting {@code ticks}. */
    public static HighlightRequest overlay(NetworkState network, BlockPos centre, int ticks) {
        HighlightRequest.Builder builder = HighlightRequest.builder(CHANNEL).duration(ticks).throughWalls(true);
        LongIterator it = network.nodes().iterator();
        while (it.hasNext() && builder.size() < MAX_SHAPES - 2) {
            long node = it.nextLong();
            if (!near(node, centre)) {
                continue;
            }
            if (network.isZoneBorder(node)) {
                builder.block(BlockPos.of(node), BORDER_COLOUR);
            }
            long parent = network.routeParent(node);
            if (parent != Long.MIN_VALUE) {
                builder.line(centre(node), centre(parent), AnalyzerReport.loadColour(network.segmentLoad(node)));
                if (network.zone(node) != network.zone(parent) && !network.isZoneBorder(node)) {
                    builder.block(BlockPos.of(node), ZONE_START_COLOUR);
                }
            }
        }
        return builder.build();
    }

    /** The devices of {@code network} around {@code centre}, a box each coloured by role, lasting {@code ticks}. */
    public static HighlightRequest devices(NetworkState network, BlockPos centre, int ticks) {
        HighlightRequest.Builder builder = HighlightRequest.builder(CHANNEL).duration(ticks).throughWalls(true);
        for (NetworkDevice device : network.devices()) {
            if (builder.size() >= MAX_SHAPES) {
                break;
            }
            long node = device.nodePos();
            if (device.isRemoved() || !near(node, centre)) {
                continue;
            }
            int colour = roleColour(device.role());
            double x = BlockPos.getX(node) + 0.5;
            double y = BlockPos.getY(node) + 0.5;
            double z = BlockPos.getZ(node) + 0.5;
            if (device instanceof CablePart part) {
                Direction face = part.face();
                x += face.getStepX() * PART_OFFSET;
                y += face.getStepY() * PART_OFFSET;
                z += face.getStepZ() * PART_OFFSET;
                builder.box(x - PART_HALF, y - PART_HALF, z - PART_HALF, x + PART_HALF, y + PART_HALF, z + PART_HALF,
                        colour);
            } else {
                builder.box(x - BLOCK_HALF, y - BLOCK_HALF, z - BLOCK_HALF, x + BLOCK_HALF, y + BLOCK_HALF,
                        z + BLOCK_HALF, colour);
            }
        }
        return builder.build();
    }

    /** The box colour for a device of {@code role}. */
    public static int roleColour(StorageDevice.Role role) {
        return switch (role) {
            case CONTROLLER -> CONTROLLER_COLOUR;
            case STORAGE -> STORAGE_COLOUR;
            case ACCESS -> ACCESS_COLOUR;
            case TRANSFER -> TRANSFER_COLOUR;
            case OTHER -> OTHER_COLOUR;
        };
    }

    private static boolean near(long pos, BlockPos centre) {
        return Math.abs(BlockPos.getX(pos) - centre.getX()) <= RADIUS
                && Math.abs(BlockPos.getY(pos) - centre.getY()) <= RADIUS
                && Math.abs(BlockPos.getZ(pos) - centre.getZ()) <= RADIUS;
    }

    static Vec3 centre(long pos) {
        return new Vec3(BlockPos.getX(pos) + 0.5, BlockPos.getY(pos) + 0.5, BlockPos.getZ(pos) + 0.5);
    }
}

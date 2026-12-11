package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.mixer.MixerBlockEntity;
import dev.silencebound.maxtech.farms.rack.RackController;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.VatCage;
import dev.silencebound.maxtech.farms.vat.VatControllerBlockEntity;
import dev.silencebound.maxtech.lib.api.conduit.ConduitConnections;
import dev.silencebound.maxtech.lib.api.conduit.ConduitFaceMode;
import dev.silencebound.maxtech.lib.api.conduit.ConduitHost;
import dev.silencebound.maxtech.lib.api.conduit.Conduits;
import dev.silencebound.maxtech.lib.api.network.Network;
import dev.silencebound.maxtech.lib.api.network.NetworkGraph;
import dev.silencebound.maxtech.lib.api.network.NetworkLogic;
import dev.silencebound.maxtech.lib.api.network.NetworkManager;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/**
 * The lab network type's logic in one level: keeps a {@link LabNetwork} per Lib network and finds the hub and fluid
 * ports next to its tubes when the topology changes ({@link #onRebuilt}) or a tube's neighbour comes or goes (the tube
 * conduit attaches to blocks, so Lib invalidates it; a hub letting go of its lab invalidates the tubes beside it).
 * Nothing moves per tick: nutrient and output move when a port or specimen calls in, MU in the lab's energy network,
 * which sleeps until something changes. The tick only finishes a pending look at the neighbours. Each look also sets
 * the tubes' contents ({@link LabNetwork#refreshContents}); merges and splits tell the lab where its tubes went, so a
 * hub on them keeps running.
 */
final class LabNetworkLogic implements NetworkLogic {
    private static final Direction[] SIDES = Direction.values();

    private final ServerLevel level;
    private final Int2ObjectOpenHashMap<LabNetwork> labs = new Int2ObjectOpenHashMap<>();
    private final ObjectArrayList<LabHubBlockEntity> hubs = new ObjectArrayList<>();
    private final ObjectArrayList<FluidPortBlockEntity> ports = new ObjectArrayList<>();
    private final ObjectArrayList<MixerBlockEntity> mixers = new ObjectArrayList<>();
    private final ObjectArrayList<LabSpecimen> specimens = new ObjectArrayList<>();
    private final ObjectArrayList<LabMachine> benches = new ObjectArrayList<>();
    /** What {@link #benches} holds, so a bench found twice (a rack's cells, a tube beside one) is listed once. */
    private final ReferenceOpenHashSet<LabMachine> benchSet = new ReferenceOpenHashSet<>();
    private final ObjectArrayList<RackController<?>> racks = new ObjectArrayList<>();
    private @Nullable NetworkGraph graph;

    LabNetworkLogic(ServerLevel level) {
        this.level = level;
    }

    /** The lab of {@code network}, if it was seen. */
    @Nullable
    LabNetwork lab(Network network) {
        return labs.get(network.id());
    }

    private LabNetwork labOf(Network network) {
        LabNetwork lab = labs.get(network.id());
        if (lab == null) {
            lab = new LabNetwork(level, network);
            labs.put(network.id(), lab);
        }
        return lab;
    }

    private void drop(Network network) {
        LabNetwork lab = labs.remove(network.id());
        if (lab != null) {
            lab.dispose();
        }
    }

    @Override
    public void onNetworkCreated(Network network) {
        labOf(network);
    }

    @Override
    public void onNetworkRemoved(Network network) {
        drop(network);
    }

    @Override
    public void onMerged(Network survivor, Network absorbed) {
        LabNetwork gone = labs.get(absorbed.id());
        if (gone != null) {
            gone.addSuccessor(survivor);
        }
        drop(absorbed);
        labOf(survivor).markDirty();
    }

    @Override
    public void onSplit(Network original, Network part) {
        labOf(original).addSuccessor(part);
        labOf(original).markDirty();
        labOf(part).markDirty();
    }

    @Override
    public void onNodeInvalidated(Network network, long pos) {
        labOf(network).markDirty();
    }

    @Override
    public void onRebuilt(Network network) {
        rescan(network, labOf(network));
    }

    @Override
    public void onPausedChanged(Network network, boolean paused) {
        labOf(network).energy().setPaused(paused);
    }

    @Override
    public void tick(Network network) {
        LabNetwork lab = labs.get(network.id());
        if (lab != null && lab.isDirty()) {
            rescan(network, lab);
        }
    }

    /**
     * Looks at every tube's neighbours for hubs, ports, mixers, benches, bridges and specimen blocks, marks the tube
     * faces towards them and hands what it found to the lab. Runs on topology and neighbour events only.
     */
    private void rescan(Network network, LabNetwork lab) {
        hubs.clear();
        ports.clear();
        mixers.clear();
        specimens.clear();
        benches.clear();
        benchSet.clear();
        racks.clear();
        for (LongIterator it = network.nodes().iterator(); it.hasNext();) {
            long pos = it.nextLong();
            if (!Conduits.isChunkPresent(level, BlockPos.getX(pos), BlockPos.getZ(pos))) {
                continue;
            }
            ConduitHost tube = Conduits.host(level, BlockPos.of(pos)).orElse(null);
            if (tube != null) {
                scanTube(tube, pos);
            }
        }
        lab.update(hubs, ports, mixers, specimens, benches, racks);
        hubs.clear();
        ports.clear();
        mixers.clear();
        specimens.clear();
        benches.clear();
        benchSet.clear();
        racks.clear();
        lab.refreshContents(graph());
    }

    private NetworkGraph graph() {
        NetworkGraph current = graph;
        if (current == null) {
            current = NetworkManager.get(level).graph(LabTubes.NETWORK);
            graph = current;
        }
        return current;
    }

    private void scanTube(ConduitHost tube, long pos) {
        int faces = 0;
        for (Direction side : SIDES) {
            int bit = ConduitConnections.bit(side);
            long next = BlockPos.offset(pos, side);
            if (!Conduits.isChunkPresent(level, BlockPos.getX(next), BlockPos.getZ(next))) {
                // Kept while the neighbour's chunk is away, so the tube's look does not flicker.
                faces |= tube.blockFaces() & bit;
                continue;
            }
            if (tube.faceMode(side) == ConduitFaceMode.DISABLED) {
                continue;
            }
            BlockEntity neighbour = level.getBlockEntity(BlockPos.of(next));
            if (neighbour instanceof LabHubBlockEntity hub && !hub.isRemoved()) {
                faces |= bit;
                if (!hubs.contains(hub)) {
                    hubs.add(hub);
                }
            } else if (neighbour instanceof FluidPortBlockEntity port && !port.isRemoved()) {
                faces |= bit;
                if (!ports.contains(port)) {
                    ports.add(port);
                }
            } else if (neighbour instanceof MixerBlockEntity mixer && !mixer.isRemoved()) {
                faces |= bit;
                if (!mixers.contains(mixer)) {
                    mixers.add(mixer);
                }
            } else if (neighbour instanceof LabMachine bench && !bench.isRemoved()) {
                faces |= bit;
                if (benchSet.add(bench)) {
                    benches.add(bench);
                }
            } else if (neighbour instanceof RackController<?> rack && !rack.isRemoved()) {
                // A soil rack joins through its controller only; each formed plot is a specimen of its own.
                faces |= bit;
                if (!racks.contains(rack)) {
                    racks.add(rack);
                }
                rack.collectPlots(specimens);
                // Its Gene Bridge cells run on this lab too, without a tube of their own (FM7 item 4).
                rack.collectBridges(benches, benchSet);
            } else if ((neighbour == null || neighbour instanceof VatControllerBlockEntity)
                    && VatCage.isVatBlock(level.getBlockState(BlockPos.of(next)))) {
                // Any block of a vat joins it (cages have no block entity); a lab counts each vat once, however many
                // blocks touch its tubes.
                GelVat vat = VatCage.vatAt(level, BlockPos.of(next)).orElse(null);
                if (vat != null) {
                    faces |= bit;
                    if (!specimens.contains(vat)) {
                        specimens.add(vat);
                    }
                }
            } else if (neighbour instanceof LabSpecimen specimen && !neighbour.isRemoved()) {
                // Single-block kinds (the mineral vat) are their own block entity; a mineral vat brings its cluster.
                faces |= bit;
                specimen.collectCluster(specimens);
            }
        }
        tube.setBlockFaces(LabTubes.NETWORK_ID, faces);
    }
}

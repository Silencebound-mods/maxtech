package dev.silencebound.maxtech.lib.neoforge.compat.arsnouveau;

import com.hollingsworth.arsnouveau.api.source.ISourceCap;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.SimulatingResourceBridge;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.SimulatingTypeHandler;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.TypeHandler;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.capabilities.BlockCapability;
import org.jspecify.annotations.Nullable;

/**
 * Ars Nouveau's {@link ISourceCap} as the Source type's handler: one pool, {@code int} amounts, simulate and execute
 * through a flag, no transactions, so Lib moves Source foreign side last. Everything Ars offers the capability on is
 * reached: jars, Source-using machines (the imbuement chamber), sourcelinks and relays; Source that moves outside the
 * capability (relay links) is not.
 */
final class ArsSourceAccess implements SimulatingTypeHandler.Access<ArsSource, ISourceCap> {
    /**
     * Ars Nouveau's sided Source capability ({@code CapabilityRegistry.SOURCE_CAPABILITY}, {@code ars_nouveau:source}),
     * created by name so its registry class, which names much of Ars, never loads here; NeoForge returns the same
     * instance for the same name and type.
     */
    static final BlockCapability<ISourceCap, @Nullable Direction> CAPABILITY = BlockCapability
            .createSided(ResourceLocation.fromNamespaceAndPath("ars_nouveau", "source"), ISourceCap.class);

    private ArsSourceAccess() {
    }

    /** The bridge Lib registers for the Source type; jars ignore the side they are asked from. */
    static SimulatingResourceBridge<ArsSource, ISourceCap> bridge() {
        return SimulatingResourceBridge.of(CAPABILITY, new ArsSourceAccess(), TypeHandler.Mode.SIMULATE_EXECUTE,
                SimulatingTypeHandler.INT_LIMIT);
    }

    @Override
    public int size(ISourceCap handler) {
        return 1;
    }

    @Override
    public @Nullable ArsSource resourceAt(ISourceCap handler, int index) {
        return handler.getSource() > 0 ? ArsSource.INSTANCE : null;
    }

    @Override
    public long amountAt(ISourceCap handler, int index) {
        return handler.getSource();
    }

    @Override
    public long insert(ISourceCap handler, ArsSource key, long amount, boolean simulate) {
        return handler.receiveSource((int) amount, simulate);
    }

    @Override
    public long extract(ISourceCap handler, ArsSource key, long amount, boolean simulate) {
        return handler.extractSource((int) amount, simulate);
    }
}

package dev.silencebound.maxtech.lib.neoforge.compat.mekanism;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.TypeHandler;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.SimulatingResourceBridge;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.SimulatingTypeHandler;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.ItemCapability;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Mekanism's {@link IChemicalHandler} as the chemical kind's handler: simulate and execute through {@link Action}, no
 * transactions, so Lib moves chemicals foreign side last. Inserts and extracts go to whichever tanks Mekanism picks.
 */
final class MekanismChemicalAccess implements SimulatingTypeHandler.Access<Chemical, IChemicalHandler> {
    /**
     * Mekanism's sided block capability ({@code mekanism.common.capabilities.Capabilities.CHEMICAL}, which is not in
     * its api jar); NeoForge returns the same instance for the same name and type, so this is Mekanism's own.
     */
    static final BlockCapability<IChemicalHandler, @Nullable Direction> CAPABILITY = BlockCapability
            .createSided(ResourceLocation.fromNamespaceAndPath("mekanism", "chemical_handler"), IChemicalHandler.class);
    /** Mekanism's chemical capability on items (its tanks), created by the same name as the block one. */
    static final ItemCapability<IChemicalHandler, @Nullable Void> ITEM_CAPABILITY = ItemCapability
            .createVoid(ResourceLocation.fromNamespaceAndPath("mekanism", "chemical_handler"), IChemicalHandler.class);
    /**
     * The largest amount asked of or reported by a handler: creative tanks report {@code Long.MAX_VALUE}, and sums over
     * many of them must not overflow (Applied Mekanistics #88 clamps to the same 2^42).
     */
    static final long LIMIT = 1L << 42;
    private static final Logger LOGGER = LogUtils.getLogger();

    MekanismChemicalAccess() {
    }

    /** The bridge Lib registers for the chemical kind. */
    static SimulatingResourceBridge<Chemical, IChemicalHandler> bridge() {
        return SimulatingResourceBridge.of(CAPABILITY, new MekanismChemicalAccess(), TypeHandler.Mode.SIMULATE_EXECUTE,
                LIMIT, MekanismSides::faces).withItems(ITEM_CAPABILITY);
    }

    @Override
    public int size(IChemicalHandler handler) {
        return handler.getChemicalTanks();
    }

    @Override
    public @Nullable Chemical resourceAt(IChemicalHandler handler, int index) {
        ChemicalStack stack = handler.getChemicalInTank(index);
        return stack.isEmpty() ? null : stack.getChemical();
    }

    @Override
    public long amountAt(IChemicalHandler handler, int index) {
        return handler.getChemicalInTank(index).getAmount();
    }

    @Override
    public long insert(IChemicalHandler handler, Chemical key, long amount, boolean simulate) {
        ChemicalStack left = handler.insertChemical(stack(key, amount), action(simulate));
        return left.isEmpty() ? amount : amount - left.getAmount();
    }

    @Override
    public long extract(IChemicalHandler handler, Chemical key, long amount, boolean simulate) {
        ChemicalStack out = handler.extractChemical(stack(key, amount), action(simulate));
        if (out.isEmpty()) {
            return 0;
        }
        if (!out.is(key)) {
            // A handler that gave another chemical than asked: put it back rather than void it.
            if (!simulate) {
                ChemicalStack left = handler.insertChemical(out, Action.EXECUTE);
                if (!left.isEmpty()) {
                    LOGGER.error("Chemical handler {} gave {} instead of {} and took back all but {}", handler, out,
                            key, left);
                }
            }
            return 0;
        }
        return out.getAmount();
    }

    /**
     * A stack of {@code key}; Mekanism deprecates the constructor that takes the chemical itself. A new one per call:
     * Mekanism's api does not promise that a handler copies the stack it is given rather than keeping it.
     */
    private static ChemicalStack stack(Chemical key, long amount) {
        return new ChemicalStack(MekanismAPI.CHEMICAL_REGISTRY.wrapAsHolder(key), amount);
    }

    private static Action action(boolean simulate) {
        return simulate ? Action.SIMULATE : Action.EXECUTE;
    }
}

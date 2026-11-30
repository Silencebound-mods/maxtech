package dev.silencebound.maxtech.lib.neoforge.compat.mekanism;

import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;

/**
 * {@link MekanismChemicalAccess} against a chemical handler that answers an extract with another chemical than asked:
 * nothing counts as moved and the other chemical goes back, not into the void. Loaded only with Mekanism.
 */
public final class MekanismWrongChemical {
    private MekanismWrongChemical() {
    }

    public static void test(GameTestHelper helper) {
        Chemical hydrogen = chemical("hydrogen");
        Chemical oxygen = chemical("oxygen");
        OneTank tank = new OneTank(new ChemicalStack(MekanismAPI.CHEMICAL_REGISTRY.wrapAsHolder(oxygen), 100));
        MekanismChemicalAccess access = new MekanismChemicalAccess();
        helper.assertValueEqual(access.extract(tank, hydrogen, 50, true), 0L, "simulated: nothing of hydrogen");
        helper.assertValueEqual(access.extract(tank, hydrogen, 50, false), 0L, "executed: nothing of hydrogen");
        helper.assertTrue(tank.stack.is(oxygen), "the tank lost its oxygen");
        helper.assertValueEqual(tank.stack.getAmount(), 100L, "the oxygen given by mistake went back");
        helper.succeed();
    }

    private static Chemical chemical(String path) {
        return MekanismAPI.CHEMICAL_REGISTRY.get(ResourceLocation.fromNamespaceAndPath("mekanism", path));
    }

    /** One tank of up to 1000 mB whose extract by stack gives whatever it holds, asked for or not. */
    private static final class OneTank implements IChemicalHandler {
        ChemicalStack stack;

        OneTank(ChemicalStack stack) {
            this.stack = stack;
        }

        @Override
        public int getChemicalTanks() {
            return 1;
        }

        @Override
        public ChemicalStack getChemicalInTank(int tank) {
            return stack;
        }

        @Override
        public void setChemicalInTank(int tank, ChemicalStack value) {
            stack = value;
        }

        @Override
        public long getChemicalTankCapacity(int tank) {
            return 1000;
        }

        @Override
        public boolean isValid(int tank, ChemicalStack value) {
            return true;
        }

        @Override
        public ChemicalStack insertChemical(int tank, ChemicalStack value, Action action) {
            if (!stack.isEmpty() && !stack.is(value.getChemicalHolder())) {
                return value;
            }
            long moved = Math.min(value.getAmount(), 1000 - stack.getAmount());
            if (action.execute() && moved > 0) {
                stack = value.copyWithAmount(stack.getAmount() + moved);
            }
            return value.copyWithAmount(value.getAmount() - moved);
        }

        @Override
        public ChemicalStack extractChemical(int tank, long amount, Action action) {
            long moved = Math.min(amount, stack.getAmount());
            ChemicalStack out = stack.copyWithAmount(moved);
            if (action.execute()) {
                stack = stack.copyWithAmount(stack.getAmount() - moved);
            }
            return out;
        }

        @Override
        public ChemicalStack extractChemical(ChemicalStack wanted, Action action) {
            return extractChemical(0, wanted.getAmount(), action);
        }
    }
}

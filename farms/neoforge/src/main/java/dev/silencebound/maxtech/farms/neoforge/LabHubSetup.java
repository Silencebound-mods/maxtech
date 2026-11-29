package dev.silencebound.maxtech.farms.neoforge;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.hub.HubHandlers;
import dev.silencebound.maxtech.farms.nutrient.CanisterFluidHandler;
import dev.silencebound.maxtech.farms.nutrient.CanisterItem;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.lib.api.energy.EnergyEndpoint;
import dev.silencebound.maxtech.lib.api.energy.EnergyNetworks;
import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.neoforge.api.inventory.Handlers;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/**
 * Loader glue for the lab hub, the fluid port, the mixer and the canisters: the hub's tank, items and FE input as
 * NeoForge capabilities on every side, its MU store for Lib's energy diagnostics, the port's insert-only fluid input,
 * and the creative tab. The handlers all come from the blocks' own storage, so this is the only place that names
 * NeoForge's capabilities for them.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
final class LabHubSetup {
    private static final BlockCapability<EnergyEndpoint, @Nullable Direction> ENDPOINT = BlockCapability
            .createSided(EnergyNetworks.ENDPOINT_CAPABILITY, EnergyEndpoint.class);

    private LabHubSetup() {
    }

    /** Hands Lib's inventory handlers to Farms' common code; once, during mod construction. */
    static void init() {
        HubHandlers.install(new HubHandlers.Bridge() {
            @Override
            public ResourceHandler<ItemResource> items(ItemSlots slots) {
                return Handlers.items(slots);
            }

            @Override
            public ResourceHandler<FluidResource> fluids(FluidTank tank) {
                return Handlers.fluids(tank);
            }

            @Override
            public boolean insertAll(ItemSlots slots, int from, int to, List<ItemStack> stacks,
                    TransactionContext transaction) {
                return Handlers.insertAll(Handlers.machineItems(slots), from, to, stacks, transaction);
            }

            @Override
            public boolean extractExactly(FluidTank tank, FluidKey key, long amount, TransactionContext transaction) {
                return Handlers.machineTank(tank).extractExactly(key, amount, transaction);
            }
        });
    }

    @SubscribeEvent
    static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Fluid.BLOCK, FarmsContent.LAB_HUB_ENTITY.get(),
                (hub, side) -> hub.storage().fluidHandler());
        event.registerBlockEntity(Capabilities.Item.BLOCK, FarmsContent.LAB_HUB_ENTITY.get(),
                (hub, side) -> hub.storage().itemHandler());
        event.registerBlockEntity(Capabilities.Energy.BLOCK, FarmsContent.LAB_HUB_ENTITY.get(),
                (hub, side) -> hub.feHandler());
        event.registerBlockEntity(ENDPOINT, FarmsContent.LAB_HUB_ENTITY.get(), (hub, side) -> hub.energy());
        event.registerBlockEntity(Capabilities.Fluid.BLOCK, FarmsContent.FLUID_PORT_ENTITY.get(),
                (port, side) -> port.fluidHandler());
        event.registerBlockEntity(Capabilities.Fluid.BLOCK, FarmsContent.MIXER_ENTITY.get(),
                (mixer, side) -> mixer.fluidHandler());
        event.registerBlockEntity(ENDPOINT, FarmsContent.MIXER_ENTITY.get(), (mixer, side) -> mixer.energy());
        event.registerItem(Capabilities.Fluid.ITEM,
                (stack, access) -> new CanisterFluidHandler(access,
                        ((CanisterItem) stack.getItem()).tier().capacityMb()),
                FarmsContent.CANISTER_SMALL.get(), FarmsContent.CANISTER_MEDIUM.get(),
                FarmsContent.CANISTER_LARGE.get());
    }
}

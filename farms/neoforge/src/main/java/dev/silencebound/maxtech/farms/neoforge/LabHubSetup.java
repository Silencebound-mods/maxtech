package dev.silencebound.maxtech.farms.neoforge;

import dev.silencebound.maxtech.farms.breeding.BreedingContent;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeBlock;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeBlockEntity;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.hub.HubHandlers;
import dev.silencebound.maxtech.farms.nutrient.CanisterFluidHandler;
import dev.silencebound.maxtech.farms.nutrient.CanisterItem;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.lib.api.energy.EnergyEndpoint;
import dev.silencebound.maxtech.lib.api.energy.EnergyNetworks;
import dev.silencebound.maxtech.lib.api.info.BlockInfoProvider;
import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.neoforge.api.inventory.Handlers;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.jspecify.annotations.Nullable;

/**
 * Loader glue for the lab hub, the fluid port, the mixer, the bio-forge and the canisters: the hub's tank, items and FE
 * input as NeoForge capabilities on every side, its MU store for Lib's energy diagnostics, the port's insert-only fluid
 * input, the bio-forge's items by side (as a furnace's) and the creative tab. The handlers all come from the blocks'
 * own storage, so this is the only place that names NeoForge's capabilities for them.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
final class LabHubSetup {
    private static final BlockCapability<EnergyEndpoint, @Nullable Direction> ENDPOINT = BlockCapability
            .createSided(EnergyNetworks.ENDPOINT_CAPABILITY, EnergyEndpoint.class);

    /** Lib's block info capability, which its Jade plugin and scanner read; a bridge cell's upper half answers too. */
    private static final BlockCapability<BlockInfoProvider, @Nullable Direction> INFO = BlockCapability
            .createSided(BlockInfoProvider.BLOCK_CAPABILITY, BlockInfoProvider.class);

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
            public ResourceHandler<ItemResource> machineItems(ItemSlots slots) {
                return Handlers.machineItems(slots);
            }

            @Override
            public ResourceHandler<FluidResource> fluids(FluidTank tank) {
                return Handlers.fluids(tank);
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
        event.registerBlockEntity(Capabilities.Fluid.BLOCK, BreedingContent.GENE_BRIDGE_ENTITY.get(),
                (bridge, side) -> bridge.fluidHandler());
        event.registerBlockEntity(Capabilities.Item.BLOCK, BreedingContent.GENE_BRIDGE_ENTITY.get(),
                (bridge, side) -> bridge.itemHandler());
        event.registerBlock(INFO, (level, pos, state, entity, side) -> {
            BlockEntity bridge = GeneBridgeBlock.isUpper(state) ? level.getBlockEntity(pos.below()) : entity;
            return bridge instanceof GeneBridgeBlockEntity found ? found : null;
        }, BreedingContent.GENE_BRIDGE.get());
        event.registerBlockEntity(Capabilities.Fluid.BLOCK, StallContent.CONTROLLER_ENTITY.get(),
                (row, side) -> row.fluidHandler());
        event.registerBlockEntity(Capabilities.Item.BLOCK, StallContent.CONTROLLER_ENTITY.get(),
                (row, side) -> row.itemHandler());
        event.registerBlockEntity(Capabilities.Item.BLOCK, BioForgeContent.BIO_FORGE_ENTITY.get(),
                (forge, side) -> forge.itemHandler(side));
        event.registerItem(Capabilities.Fluid.ITEM,
                (stack, access) -> new CanisterFluidHandler(access,
                        ((CanisterItem) stack.getItem()).tier().capacityMb()),
                FarmsContent.CANISTER_SMALL.get(), FarmsContent.CANISTER_MEDIUM.get(),
                FarmsContent.CANISTER_LARGE.get());
    }
}

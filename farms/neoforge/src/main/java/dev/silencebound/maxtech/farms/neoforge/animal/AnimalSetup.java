package dev.silencebound.maxtech.farms.neoforge.animal;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.animal.AnimalProduct;
import dev.silencebound.maxtech.farms.animal.AnimalProducts;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.datamaps.AdvancedDataMapType;
import net.neoforged.neoforge.registries.datamaps.DataMapValueMerger;
import net.neoforged.neoforge.registries.datamaps.DataMapsUpdatedEvent;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * The animal products data map ({@link AnimalProducts#ID}) on NeoForge's data maps: a list per entity type that later
 * packs add to ({@link DataMapValueMerger#listMerger}; {@code "replace": true} swaps it), handed to common code. Not
 * synced: stalls roll on the server. Also turns on NeoForge's milk fluid, which cows' milk comes out as.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class AnimalSetup {
    /** The products data map type. */
    public static final AdvancedDataMapType<EntityType<?>, List<AnimalProduct>, ?> PRODUCTS = AdvancedDataMapType
            .builder(AnimalProducts.ID, Registries.ENTITY_TYPE, AnimalProduct.LIST_CODEC)
            .merger(DataMapValueMerger.listMerger()).build();

    private AnimalSetup() {
    }

    /** Turns on the milk fluid and hands the data map to common code; once, during mod construction. */
    public static void init() {
        NeoForgeMod.enableMilkFluid();
        AnimalProducts.install(type -> {
            List<AnimalProduct> products = BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(type).getData(PRODUCTS);
            return products == null ? List.of() : products;
        });
    }

    @SubscribeEvent
    static void registerDataMaps(RegisterDataMapTypesEvent event) {
        event.register(PRODUCTS);
    }

    @SubscribeEvent
    static void dataMapsUpdated(DataMapsUpdatedEvent event) {
        if (event.getRegistryKey().equals(Registries.ENTITY_TYPE)) {
            AnimalProducts.clear();
        }
    }

    @SubscribeEvent
    static void serverStopped(ServerStoppedEvent event) {
        AnimalProducts.clear();
    }
}

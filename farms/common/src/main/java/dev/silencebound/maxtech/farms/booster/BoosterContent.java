package dev.silencebound.maxtech.farms.booster;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.List;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * The boosters' content (FM7 item 5a): the three catalyst vials, the component that counts a catalyst's cycles, and the
 * tag of what a climate card slot takes ({@code maxtech_farms:climate_cards}, empty until climate cards come).
 */
public final class BoosterContent {
    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechFarms.MOD_ID, Registries.ITEM);
    private static final Registrar<DataComponentType<?>> COMPONENTS = Registrars.create(MaxtechFarms.MOD_ID,
            Registries.DATA_COMPONENT_TYPE);

    /** The highest catalyst tier. */
    public static final int MAX_TIER = 3;

    /** Successful cycles a catalyst has been used for; absent on a new one. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<Integer>> CATALYST_USES = COMPONENTS
            .register("catalyst_uses",
                    () -> DataComponentType.<Integer>builder().persistent(Codec.intRange(0, Integer.MAX_VALUE))
                            .networkSynchronized(ByteBufCodecs.VAR_INT).build());

    public static final RegistryEntry<Item, CatalystItem> CATALYST_I = catalyst(1);
    public static final RegistryEntry<Item, CatalystItem> CATALYST_II = catalyst(2);
    public static final RegistryEntry<Item, CatalystItem> CATALYST_III = catalyst(3);

    /** What a specimen block's climate card slot takes. */
    public static final TagKey<Item> CLIMATE_CARDS = TagKey.create(Registries.ITEM, MaxtechFarms.id("climate_cards"));

    private BoosterContent() {
    }

    /** Loads the class so its entries are queued before registration; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }

    /** The catalysts, tier I first. */
    public static List<RegistryEntry<Item, CatalystItem>> catalysts() {
        return List.of(CATALYST_I, CATALYST_II, CATALYST_III);
    }

    /** The item id path of the catalyst of {@code tier}: {@code catalyst_i} to {@code catalyst_iii}. */
    public static String catalystName(int tier) {
        return "catalyst_" + "i".repeat(tier);
    }

    private static RegistryEntry<Item, CatalystItem> catalyst(int tier) {
        return ITEMS.register(catalystName(tier),
                (ResourceLocation id) -> new CatalystItem(new Item.Properties().stacksTo(1), tier));
    }
}

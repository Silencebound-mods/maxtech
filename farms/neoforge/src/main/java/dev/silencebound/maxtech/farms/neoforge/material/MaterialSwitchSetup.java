package dev.silencebound.maxtech.farms.neoforge.material;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.material.StandIns;
import dev.silencebound.maxtech.farms.mineral.MineralCultures;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.common.crafting.IngredientType;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Registers the material switch's condition and ingredient types and loads the stand-in files
 * ({@link StandIns#DIRECTORY}) and the mineral vat's culture tables ({@link MineralCultures#DIRECTORY}) with the
 * server's datapacks.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class MaterialSwitchSetup {
    public static final RegistryEntry<MapCodec<? extends ICondition>, MapCodec<MaterialModeCondition>> CONDITION = Registrars
            .<MapCodec<? extends ICondition>>create(MaxtechFarms.MOD_ID, NeoForgeRegistries.Keys.CONDITION_CODECS)
            .register("material_mode", () -> MaterialModeCondition.CODEC);
    public static final RegistryEntry<IngredientType<?>, IngredientType<MaterialIngredient>> INGREDIENT = Registrars
            .<IngredientType<?>>create(MaxtechFarms.MOD_ID, NeoForgeRegistries.Keys.INGREDIENT_TYPES)
            .register("material", () -> new IngredientType<>(MaterialIngredient.CODEC));

    private MaterialSwitchSetup() {
    }

    /** Loads the class so the types register during mod construction. */
    public static void init() {
    }

    @SubscribeEvent
    static void addReloadListener(AddReloadListenerEvent event) {
        event.addListener(new StandInLoader());
        event.addListener(new CultureLoader());
    }

    private static final class StandInLoader extends SimpleJsonResourceReloadListener {
        StandInLoader() {
            super(new Gson(), StandIns.DIRECTORY);
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources,
                ProfilerFiller profiler) {
            StandIns.load(files);
        }
    }

    private static final class CultureLoader extends SimpleJsonResourceReloadListener {
        CultureLoader() {
            super(new Gson(), MineralCultures.DIRECTORY);
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources,
                ProfilerFiller profiler) {
            MineralCultures.load(files);
        }
    }
}

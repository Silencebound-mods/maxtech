package dev.silencebound.maxtech.storage.showcase;

import dev.silencebound.maxtech.lib.api.showcase.FloorColor;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseArea;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import dev.silencebound.maxtech.lib.showcase.ShowcaseEnvironment;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Registers Storage's showcase areas and stations with Lib during Storage's construction, and collects their English
 * texts for the language provider. Stations of an optional mod register always and list only while it is loaded
 * ({@code requires}); their builds find the mod's blocks by registry id, so no class of it loads.
 */
public final class StorageShowcase {
    static final ResourceLocation STORAGE = MaxtechStorage.id("storage");
    static final ResourceLocation NETWORKS = MaxtechStorage.id("networks");
    static final ResourceLocation DEVICES = MaxtechStorage.id("devices");
    static final ResourceLocation LOGIC = MaxtechStorage.id("logic");
    static final ResourceLocation CRAFTING = MaxtechStorage.id("crafting");
    static final ResourceLocation COMPAT = MaxtechStorage.id("compat");
    static final ResourceLocation MEKANISM = MaxtechStorage.id("mekanism");

    private static final Map<String, String> ENGLISH = new LinkedHashMap<>();
    private static boolean registered;

    private StorageShowcase() {
    }

    /** Registers every area and station; once, during Storage's construction. */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        area(STORAGE, "Storage and access", FloorColor.GREY);
        area(NETWORKS, "Building networks", FloorColor.CYAN);
        area(DEVICES, "Ports and devices", FloorColor.ORANGE);
        area(LOGIC, "Logic and displays", FloorColor.GREEN);
        area(CRAFTING, "Crafting", FloorColor.BLUE);
        area(COMPAT, "Other mods", FloorColor.PURPLE);
        area(MEKANISM, "Mekanism", FloorColor.RED);
        Checks.translations();
        StorageStations.register();
        NetworkStations.register();
        DeviceStations.register();
        LogicStations.register();
        CraftingStations.register();
        CompatStations.register();
        MekanismStations.register();
    }

    private static void area(ResourceLocation id, String title, FloorColor color) {
        String key = "showcase." + MaxtechStorage.MOD_ID + ".area." + id.getPath();
        english(key, title);
        Showcases.registerArea(new ShowcaseArea(id, Component.translatable(key), color));
    }

    /** Notes the English of {@code key}. */
    static synchronized void english(String key, String text) {
        String before = ENGLISH.putIfAbsent(key, text);
        if (before != null && !before.equals(text)) {
            throw new IllegalStateException("Showcase text " + key + " has two English versions");
        }
    }

    /** The English of every station's texts, for the language provider; registers the stations first. */
    public static synchronized Map<String, String> translations() {
        register();
        Map<String, String> out = new LinkedHashMap<>(ENGLISH);
        out.putAll(ShowcaseAliases.translations());
        return out;
    }

    /** Whether this is a dev build, where building a station completes its builder's research. */
    static boolean devBuild() {
        return ShowcaseEnvironment.dev();
    }
}

package dev.silencebound.maxtech.storage.neoforge;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.neoforge.api.research.ResearchLootModifier;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.research.ResearchContent;
import dev.silencebound.maxtech.storage.research.source.SourceContent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Loader glue for research: Lib's research loot modifier registered under Storage's ids for the skip token
 * ({@code research.skipTokens.lootChance}) and the research notes ({@code research.sources.notes.lootChance}), in every
 * vanilla chest loot table. The tree's registry, advancement points and the login check are Lib's; the librarian trade
 * is added by {@code shim.ResearchTrades}.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ResearchSetup {
    /** A skip token in structure chests. */
    public static final ResearchLootModifier.Kind SKIP_TOKEN = ResearchLootModifier.kind(ResearchContent.SKIP_TOKEN,
            StorageServerConfig.RESEARCH_TOKEN_LOOT_CHANCE);
    /** Research notes in structure chests. */
    public static final ResearchLootModifier.Kind NOTES = ResearchLootModifier.kind(SourceContent.RESEARCH_NOTES,
            StorageServerConfig.NOTES_LOOT_CHANCE);

    private ResearchSetup() {
    }

    @SubscribeEvent
    static void register(RegisterEvent event) {
        event.<MapCodec<? extends IGlobalLootModifier>>register(
                NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, MaxtechStorage.id("skip_token"),
                SKIP_TOKEN::codec);
        event.<MapCodec<? extends IGlobalLootModifier>>register(
                NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, MaxtechStorage.id("research_notes"),
                NOTES::codec);
    }
}

package dev.silencebound.maxtech.storage.neoforge.datagen;

import dev.silencebound.maxtech.lib.shim.misc.ItemStackTemplate;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.neoforge.ResearchNotesLootModifier;
import dev.silencebound.maxtech.storage.research.source.SourceContent;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.TagsProvider;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.data.GlobalLootModifierProvider;

/**
 * Research source data: the librarian's research notes trade (a {@code villager_trade} entry plus the tag that puts it
 * into the level-3 librarian trade set) and the research notes loot modifier. The trade's price is data, not config:
 * villager trades are a datapack registry, which a pack overrides like any trade.
 */
public final class ResearchSourceDatagen {
    static RegistrySetBuilder add(RegistrySetBuilder builder) {
        return builder;
    }

    /** {@code data/maxtech_storage/loot_modifiers/research_notes.json}. */
    static final class LootModifiers extends GlobalLootModifierProvider {
        LootModifiers(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
            super(output, registries, MaxtechStorage.MOD_ID);
        }

        @Override
        protected void start() {
            add("research_notes", ResearchNotesLootModifier.create());
        }

        /** The research data's loot modifier provider has the default name for this mod. */
        @Override
        public String getName() {
            return super.getName() + " (research sources)";
        }
    }
}

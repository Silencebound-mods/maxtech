package dev.silencebound.maxtech.lib.neoforge.datagen;

import dev.silencebound.maxtech.lib.content.BlockDeclaration;
import dev.silencebound.maxtech.lib.content.Content;
import dev.silencebound.maxtech.lib.content.FluidTagDeclaration;
import dev.silencebound.maxtech.lib.content.ItemDeclaration;
import dev.silencebound.maxtech.lib.content.ItemTagDeclaration;
import dev.silencebound.maxtech.lib.content.RecipeContext;
import dev.silencebound.maxtech.lib.content.ContentExtension;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.data.loot.LootTableProvider;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.neoforged.neoforge.common.data.LanguageProvider;
import net.neoforged.neoforge.data.event.GatherDataEvent;

/**
 * Turns a mod's {@link Content} declarations into datagen output. A mod's datagen calls {@link #providers} from its
 * {@code GatherDataEvent.Client} handler; each provider writes what the declarations say, and a mod that writes more by
 * hand passes a subclass of the matching {@code Content*Provider} (one model, language and tag provider per mod, since
 * providers of the same kind share a name or an output file).
 */
public final class ContentDatagen {
    private ContentDatagen() {
    }

    /** The providers for {@code content}; override any of them, then {@link Providers#register} them. */
    public static Providers providers(Content content) {
        return new Providers(content);
    }

    /**
     * The builders whose declarations a mod's datagen writes: its own, then those its {@link ContentExtension}s add,
     * such as a material mod's builder for what an addon's materials bring with them. Those items are in the material
     * mod's namespace, but their files ship with the addon, so the material mod's generated files hold only its own.
     */
    static List<Content> declarations(Content content) {
        List<Content> declarations = new ArrayList<>();
        declarations.add(content);
        for (ContentExtension extension : ContentExtension.all()) {
            declarations.addAll(extension.declarations(content.modId()));
        }
        return declarations;
    }

    /** Every declared block; the model provider validates that each gets a block state. */
    static List<Holder<Block>> knownBlocks(Content content) {
        List<Holder<Block>> blocks = new ArrayList<>();
        for (BlockDeclaration<?> block : blocks(content)) {
            blocks.add(block.entry().holder());
        }
        return blocks;
    }

    /** Every declared item, block items included; the model provider validates that each gets a model. */
    static List<Holder<Item>> knownItems(Content content) {
        List<Holder<Item>> items = new ArrayList<>();
        for (ItemDeclaration<?> item : items(content)) {
            items.add(item.entry().holder());
        }
        return items;
    }

    /** The blocks of every builder in {@link #declarations}. */
    static List<BlockDeclaration<?>> blocks(Content content) {
        List<BlockDeclaration<?>> blocks = new ArrayList<>();
        for (Content declaring : declarations(content)) {
            blocks.addAll(declaring.blocks());
        }
        return blocks;
    }

    /** The items of every builder in {@link #declarations}. */
    static List<ItemDeclaration<?>> items(Content content) {
        List<ItemDeclaration<?>> items = new ArrayList<>();
        for (Content declaring : declarations(content)) {
            items.addAll(declaring.items());
        }
        return items;
    }

    static void language(Content content, LanguageProvider language) {
        for (BlockDeclaration<?> block : blocks(content)) {
            String name = block.lang();
            if (name != null) {
                language.add(block.entry().get(), name);
            }
        }
        for (ItemDeclaration<?> item : items(content)) {
            String name = item.lang();
            if (name != null) {
                language.add(item.entry().get(), name);
            }
        }
        for (Content declaring : declarations(content)) {
            for (Map.Entry<String, String> line : declaring.translations().entrySet()) {
                language.add(line.getKey(), line.getValue());
            }
        }
    }

    /** Hands each declared block tag to {@code tag}, in declaration order (tag files keep it). */
    static void blockTags(Content content, BiConsumer<TagKey<Block>, Block> tag) {
        for (BlockDeclaration<?> block : blocks(content)) {
            for (TagKey<Block> key : block.tags()) {
                tag.accept(key, block.entry().get());
            }
        }
    }

    /** Hands each declared item tag to {@code tag}, in declaration order (tag files keep it). */
    static void itemTags(Content content, BiConsumer<TagKey<Item>, Item> tag) {
        for (ItemDeclaration<?> item : items(content)) {
            for (TagKey<Item> key : item.tags()) {
                tag.accept(key, item.entry().get());
            }
        }
    }

    /** Hands each declared fluid tag entry to {@code tag}, in declaration order. */
    static void fluidTags(Content content, BiConsumer<TagKey<Fluid>, Fluid> tag) {
        for (Content declaring : declarations(content)) {
            for (FluidTagDeclaration declaration : declaring.fluidTags()) {
                tag.accept(declaration.tag(), declaration.fluid().get());
            }
        }
    }

    /**
     * Hands each tag declared on its own to {@code tag} with the tags it includes, in declaration order; a tag
     * including none is still handed over, so it is written empty.
     */
    static void standaloneItemTags(Content content, BiConsumer<TagKey<Item>, List<TagKey<Item>>> tag) {
        for (Content declaring : declarations(content)) {
            for (ItemTagDeclaration declaration : declaring.itemTags()) {
                tag.accept(declaration.tag(), declaration.includes());
            }
        }
    }

    static void recipes(Content content, HolderGetter<Item> items, RecipeOutput output) {
        RecipeContext context = new RecipeContext(items, output, RecipeConditions::withoutMod);
        for (ItemDeclaration<?> item : items(content)) {
            item.buildRecipes(context);
        }
    }

    /**
     * The data providers for one mod's content. By default they write only what the declarations say; a mod passes its
     * own subclass of a provider to add what it writes by hand, and extra loot sub-providers.
     */
    public static final class Providers {
        private final Content content;
        private GatherDataEvent.DataProviderFromOutput<? extends ContentModelProvider> models;
        private GatherDataEvent.DataProviderFromOutput<? extends ContentLanguageProvider> language;
        private GatherDataEvent.DataProviderFromOutputLookup<? extends ContentBlockTagsProvider> blockTags;
        private GatherDataEvent.DataProviderFromOutputLookup<? extends ContentItemTagsProvider> itemTags;
        private GatherDataEvent.DataProviderFromOutputLookup<? extends ContentFluidTagsProvider> fluidTags;
        private final List<LootTableProvider.SubProviderEntry> loot = new ArrayList<>();

        private Providers(Content content) {
            this.content = content;
            this.models = output -> new ContentModelProvider(output, content);
            this.language = output -> new ContentLanguageProvider(output, content);
            this.blockTags = (output, registries) -> new ContentBlockTagsProvider(output, registries, content);
            this.itemTags = (output, registries) -> new ContentItemTagsProvider(output, registries, content);
            this.fluidTags = (output, registries) -> new ContentFluidTagsProvider(output, registries, content);
            this.loot.add(new LootTableProvider.SubProviderEntry(
                    registries -> new ContentBlockLoot(content, registries), LootContextParamSets.BLOCK));
        }

        public Providers models(GatherDataEvent.DataProviderFromOutput<? extends ContentModelProvider> models) {
            this.models = models;
            return this;
        }

        public Providers language(GatherDataEvent.DataProviderFromOutput<? extends ContentLanguageProvider> language) {
            this.language = language;
            return this;
        }

        public Providers blockTags(
                GatherDataEvent.DataProviderFromOutputLookup<? extends ContentBlockTagsProvider> blockTags) {
            this.blockTags = blockTags;
            return this;
        }

        public Providers itemTags(
                GatherDataEvent.DataProviderFromOutputLookup<? extends ContentItemTagsProvider> itemTags) {
            this.itemTags = itemTags;
            return this;
        }

        public Providers fluidTags(
                GatherDataEvent.DataProviderFromOutputLookup<? extends ContentFluidTagsProvider> fluidTags) {
            this.fluidTags = fluidTags;
            return this;
        }

        /** A loot sub-provider for tables the declarations don't cover, written with the declared ones. */
        public Providers loot(LootTableProvider.SubProviderEntry entry) {
            loot.add(entry);
            return this;
        }

        /** Registers models, language, block, item and fluid tags, crafting recipes and loot with {@code event}. */
        public void register(GatherDataEvent event) {
            event.createProvider(models).textures(event.getResourceManager(PackType.CLIENT_RESOURCES));
            event.createProvider(language);
            event.createProvider(blockTags);
            event.createProvider(itemTags);
            event.createProvider(fluidTags);
            event.createProvider((output, registries) -> new ContentRecipeProvider.Runner(output, registries, content));
            List<LootTableProvider.SubProviderEntry> tables = List.copyOf(loot);
            event.createProvider((output, registries) -> new LootTableProvider(output, Set.of(), tables, registries));
        }
    }
}

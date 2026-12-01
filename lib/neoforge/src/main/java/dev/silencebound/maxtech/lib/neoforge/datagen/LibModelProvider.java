package dev.silencebound.maxtech.lib.neoforge.datagen;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.facade.FacadeContent;
import dev.silencebound.maxtech.lib.neoforge.client.FacadeItemModel;
import dev.silencebound.maxtech.lib.tool.layer.ConduitLayerContent;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.PackOutput;
import net.neoforged.neoforge.client.model.generators.CustomLoaderBuilder;
import net.neoforged.neoforge.client.model.generators.ItemModelBuilder;
import net.neoforged.neoforge.client.model.generators.ItemModelProvider;
import net.neoforged.neoforge.common.data.ExistingFileHelper;

/**
 * Lib's item models: the facade's custom one, {@code maxtech_lib:item/facade} naming the {@link FacadeItemModel}
 * loader, and the cable layer's flat one. GameTest entries in Lib's namespace never ship and have none.
 */
final class LibModelProvider extends ItemModelProvider {
    LibModelProvider(PackOutput output) {
        // Parents and textures are not validated.
        super(output, MaxtechLib.MOD_ID, new ExistingFileHelper(List.of(), Set.of(), false, null, null));
    }

    @Override
    protected void registerModels() {
        getBuilder(BuiltInRegistries.ITEM.getKey(FacadeContent.FACADE.get()).withPrefix("item/").toString())
                .customLoader(FacadeLoader::new);
        basicItem(ConduitLayerContent.CONDUIT_LAYER.get());
    }

    private static final class FacadeLoader extends CustomLoaderBuilder<ItemModelBuilder> {
        FacadeLoader(ItemModelBuilder parent, ExistingFileHelper files) {
            super(FacadeItemModel.Unbaked.ID, parent, files, false);
        }
    }
}

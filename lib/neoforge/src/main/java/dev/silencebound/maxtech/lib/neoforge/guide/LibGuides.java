package dev.silencebound.maxtech.lib.neoforge.guide;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.guide.GuideBook;
import dev.silencebound.maxtech.lib.guide.GuidePages;
import dev.silencebound.maxtech.lib.neoforge.api.guide.Guides;
import guideme.Guide;
import guideme.GuideBuilder;
import guideme.GuidesCommon;
import guideme.PageAnchor;
import guideme.compiler.TagCompiler;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * The GuideME side of {@link Guides}: declares each registered guide with MaxTech's tags and the website export's
 * rewrite of them ({@link GuideWebExport}), and opens a {@link GuideBook}'s guide on the using client; the server only
 * sees the use succeed. Client only.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
public final class LibGuides {
    private LibGuides() {
    }

    /**
     * Makes {@link Guides#register} declare guides and gives common code ({@link GuidePages}, a menu's guide tab) its
     * page lookup; from Lib's client constructor, before any addon's.
     */
    public static void install() {
        Guides.declareWith(LibGuides::declare);
        GuidePages.install(new GuidePages.Pages() {
            @Override
            public boolean exists(ResourceLocation guide, ResourceLocation page) {
                Guide found = guideme.Guides.getById(guide);
                return found != null && found.pageExists(page);
            }

            @Override
            public void open(ResourceLocation guide, ResourceLocation page) {
                Player player = Minecraft.getInstance().player;
                if (player != null) {
                    GuidesCommon.openGuide(player, guide, PageAnchor.page(page));
                }
            }
        });
    }

    /**
     * Declares the guide {@code id}, during mod construction, so GuideME loads its pages on the first resource reload.
     * GuideME reads the hot reload property {@code guideme.<ns>.<path>.sources} here.
     */
    static Guide declare(ResourceLocation id) {
        GuideBuilder builder = Guide.builder(id);
        for (TagCompiler tag : tagCompilers()) {
            builder.extension(TagCompiler.EXTENSION_POINT, tag);
        }
        return builder.build();
    }

    /**
     * MaxTech's own tags on top of GuideME's: {@code <Config>} and {@code <GuideTasks>}. A new list on each call, since
     * GuideME refuses one instance twice in a guide; a mod's page check builds its own.
     */
    public static List<TagCompiler> tagCompilers() {
        return List.of(new ConfigTagCompiler(), new TasksTagCompiler());
    }

    @SubscribeEvent
    static void openBook(PlayerInteractEvent.RightClickItem event) {
        if (event.getLevel().isClientSide() && event.getItemStack().getItem() instanceof GuideBook book) {
            GuidesCommon.openGuide(event.getEntity(), book.guide());
        }
    }
}

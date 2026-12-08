package dev.silencebound.maxtech.lib.guide;

import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * Guide pages for common code: whether a GuideME page exists and opening it, for a menu definition's guide tab. GuideME
 * lives in Lib's NeoForge client, which installs the real lookup during Lib's construction; until then, and on a
 * dedicated server, no page exists. Client thread.
 */
public final class GuidePages {
    /** What the NeoForge client installs. */
    public interface Pages {
        /** Whether guide {@code guide} is loaded and has page {@code page}. */
        boolean exists(ResourceLocation guide, ResourceLocation page);

        /** Opens {@code page} of {@code guide}. */
        void open(ResourceLocation guide, ResourceLocation page);
    }

    private static volatile @Nullable Pages pages;

    private GuidePages() {
    }

    /** Installs the lookup; Lib's NeoForge client, once. */
    public static void install(Pages installed) {
        pages = installed;
    }

    /** Whether {@code page} of {@code guide} exists; false before a lookup was installed. */
    public static boolean exists(ResourceLocation guide, ResourceLocation page) {
        Pages current = pages;
        return current != null && current.exists(guide, page);
    }

    /** Opens {@code page} of {@code guide} when it exists; does nothing otherwise. */
    public static void open(ResourceLocation guide, ResourceLocation page) {
        Pages current = pages;
        if (current != null && current.exists(guide, page)) {
            current.open(guide, page);
        }
    }
}

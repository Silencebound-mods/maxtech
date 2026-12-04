package dev.silencebound.maxtech.storage.neoforge.guide;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.silencebound.maxtech.lib.neoforge.guide.TasksTagCompiler;
import guideme.Guide;
import guideme.Guides;
import guideme.internal.siteexport.ExportFeedbackSink;
import guideme.internal.siteexport.SiteExporter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Exports a guide for its website, then quits the game: the {@code runExportGuide} run (guide website section of
 * {@code storage/neoforge/build.gradle.kts}) sets {@value #GUIDE_PROPERTY} to the guide's id and {@value #DIR_PROPERTY}
 * to the folder. GuideME 21.1.22 has the exporter ({@code guideme.internal.siteexport.SiteExporter}: pages, item icons,
 * recipes, scenes) but nothing that starts it (its {@code /guidemec export} is a stub), so this starts it the way AE2
 * does on 1.21.1, once the first resource load is done, and then rewrites the export with {@link GuideWebExport}.
 * Nothing happens without the property. Client only; the export runs on the client thread.
 */
public final class GuideSiteExport {
    /** The id of the guide to export, {@code <modid>:guide}. */
    public static final String GUIDE_PROPERTY = "maxtech.guideExport";
    /** The folder the export is written to. */
    public static final String DIR_PROPERTY = "maxtech.guideExportDir";
    private static final Logger LOG = LoggerFactory.getLogger(GuideSiteExport.class);

    private GuideSiteExport() {
    }

    /** From a mod's client constructor: listens for the first finished resource load when an export is asked for. */
    public static void startIfRequested() {
        String guide = System.getProperty(GUIDE_PROPERTY, "");
        String dir = System.getProperty(DIR_PROPERTY, "");
        if (guide.isEmpty() || dir.isEmpty()) {
            return;
        }
        ResourceLocation id = ResourceLocation.parse(guide);
        Path output = Path.of(dir);
        AtomicBoolean started = new AtomicBoolean();
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            Minecraft client = Minecraft.getInstance();
            if (client.getOverlay() instanceof LoadingOverlay || started.getAndSet(true)) {
                return;
            }
            boolean done = export(client, id, output);
            if (!done) {
                // Like GuideME's own export: a failed export fails the run.
                System.exit(1);
            }
            client.stop();
        });
    }

    private static boolean export(Minecraft client, ResourceLocation id, Path output) {
        Guide guide = Guides.getById(id);
        if (guide == null) {
            LOG.error("Guide website: no guide {} to export", id);
            return false;
        }
        String modVersion = ModList.get().getModContainerById(id.getNamespace())
                .map(container -> container.getModInfo().getVersion().toString()).orElse("unknown");
        AtomicBoolean failed = new AtomicBoolean();
        new SiteExporter(client, output, guide) {
            @Override
            protected String getModVersion() {
                return modVersion;
            }
        }.export(new ExportFeedbackSink() {
            @Override
            public void sendFeedback(Component message) {
                LOG.info("Guide website: {}", message.getString());
            }

            @Override
            public void sendError(Component message) {
                LOG.error("Guide website: the export of {} failed: {}", id, message.getString());
                failed.set(true);
            }
        });
        if (failed.get()) {
            return false;
        }
        GuideWebExport rewrite = new GuideWebExport(GuideSiteExport::defaultKeyName,
                Component.translatable(TasksTagCompiler.NONE_KEY).getString());
        try {
            rewriteExport(output, rewrite);
        } catch (IOException | RuntimeException e) {
            LOG.error("Guide website: cannot rewrite the export of {}", id, e);
            return false;
        }
        LOG.info("Guide website: exported {} to {}", id, output);
        return true;
    }

    /**
     * Rewrites the guide data the export's {@code index.json} names ({@code guideDataPath}, gzipped JSON) in place. The
     * file keeps its content-hashed name; the generator reads it through {@code index.json} only.
     */
    public static void rewriteExport(Path exportDir, GuideWebExport rewrite) throws IOException {
        JsonObject index;
        try (Reader reader = Files.newBufferedReader(exportDir.resolve("index.json"), StandardCharsets.UTF_8)) {
            index = JsonParser.parseReader(reader).getAsJsonObject();
        }
        Path data = exportDir.resolve(index.get("guideDataPath").getAsString());
        JsonObject guide;
        try (Reader reader = new InputStreamReader(new GZIPInputStream(Files.newInputStream(data)),
                StandardCharsets.UTF_8)) {
            guide = JsonParser.parseReader(reader).getAsJsonObject();
        }
        rewrite.rewriteGuide(guide);
        try (Writer writer = new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(data)),
                StandardCharsets.UTF_8)) {
            writer.write(guide.toString());
        }
    }

    /** The name of the default key of the key mapping {@code id}; empty for an unknown mapping. */
    private static Optional<String> defaultKeyName(String id) {
        for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
            if (mapping.getName().equals(id)) {
                return Optional.of(mapping.getDefaultKey().getDisplayName().getString());
            }
        }
        return Optional.empty();
    }
}

package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.vat.VatSize;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import org.slf4j.Logger;

/**
 * Dev tool that writes Farms' vat size tags for vanilla mobs ({@code /maxtech_farms vat_sizes} in a dev client, or
 * {@code -PmeasureVatSizes=true} with {@code -PquickPlay=<world>}, which measures once the world is open and quits).
 * The server cannot see models, so a mob whose model reaches past its hitbox (a cow's head and body are longer than its
 * 0.9 wide hitbox) would stick out of its vat. The tool draws every vanilla mob once, still and facing south as a vat
 * shows it, takes its model's bounds ({@link ModelBounds}) and sizes the vat from the larger of hitbox and model: the
 * width from the longer side of the footprint, the height from the hitbox unless the model reaches more than two pixels
 * above it. For every mob whose box comes out bigger than its hitbox's, it writes {@code vat_size/<w>x<w>x<h>.json}
 * into {@code farms/common/src/main/resources/data/maxtech_farms/tags/entity_type/} (the folder is the tool's: old
 * files go). Slimes are left out (their size is the specimen's), as are mobs too big for any vat (they shrink by their
 * hitbox). Dev runs only; never in a built jar.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
public final class VatSizeTool {
    /** Where the tags go; set by the Farms build for its client runs. */
    private static final String OUT = "maxtech_farms.vatSizesOut";
    /** Measure as soon as a world is open, then quit. */
    private static final String AUTO = "maxtech_farms.measureVatSizes";
    /** A model this little wider than a box does not need the next one: a pixel. */
    private static final float SLACK = 1.0F / 16.0F;
    /** How far a model must reach above the hitbox's box to make it a block taller: two pixels ("clearly"). */
    private static final float TALL_SLACK = 2.0F / 16.0F;
    /** Ticks in a world before the automatic run, so every renderer is ready. */
    private static final int AUTO_DELAY = 40;
    private static final Logger LOG = LogUtils.getLogger();

    private static int ticksInWorld;
    private static boolean autoDone;

    private VatSizeTool() {
    }

    @SubscribeEvent
    static void register(RegisterClientCommandsEvent event) {
        if (FMLEnvironment.production) {
            return;
        }
        event.getDispatcher()
                .register(Commands.literal(MaxtechFarms.MOD_ID).then(Commands.literal("vat_sizes").executes(context -> {
                    String result = run();
                    Minecraft minecraft = Minecraft.getInstance();
                    if (minecraft.player != null) {
                        minecraft.player.displayClientMessage(Component.literal(result), false);
                    }
                    return 1;
                })));
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (autoDone || FMLEnvironment.production || !Boolean.getBoolean(AUTO)) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        if (++ticksInWorld < AUTO_DELAY) {
            return;
        }
        autoDone = true;
        LOG.info("[vat_sizes] {}", run());
        minecraft.stop();
    }

    /** Measures, writes the tags and says what it did. */
    private static String run() {
        Minecraft minecraft = Minecraft.getInstance();
        Level level = minecraft.level;
        String out = System.getProperty(OUT);
        if (level == null || out == null) {
            return "vat_sizes needs a world and the " + OUT + " property (set by the Farms build)";
        }
        ModelBounds bounds = new ModelBounds();
        Map<String, List<String>> tags = new TreeMap<>();
        // The default cap, so the shipped tags do not depend on this dev game's config.
        int cap = FarmsServerConfig.vatMaxSizeDefault();
        int measured = 0;
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (!id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)) {
                continue;
            }
            Entity entity = type.create(level);
            if (!(entity instanceof Mob) || entity instanceof Slime) {
                continue;
            }
            face(entity);
            if (!bounds.measure(minecraft.getEntityRenderDispatcher(), entity, 0F)) {
                LOG.warn("[vat_sizes] {}: nothing drawn", id);
                continue;
            }
            measured++;
            float hitWidth = type.getWidth();
            float hitHeight = type.getHeight();
            VatSize hitbox = VatSize.of(hitWidth, hitHeight);
            float footprint = Math.max(bounds.maxX() - bounds.minX(), bounds.maxZ() - bounds.minZ());
            float tall = bounds.maxY() - bounds.minY();
            float height = tall - TALL_SLACK > Math.ceil(hitHeight) ? tall - TALL_SLACK : hitHeight;
            VatSize model = VatSize.of(Math.max(hitWidth, footprint - SLACK), height);
            LOG.info("[vat_sizes] {}: hitbox {} x {} ({}), model {} x {} x {} high ({})", id, hitWidth, hitHeight,
                    hitbox.text(), bounds.maxX() - bounds.minX(), bounds.maxZ() - bounds.minZ(), tall, model.text());
            logBaby(minecraft, level, bounds, type, id);
            if (!hitbox.fits(cap) || model.equals(hitbox)) {
                continue;
            }
            tags.computeIfAbsent(model.text(), key -> new ArrayList<>()).add(id.toString());
        }
        if (measured == 0) {
            // Renderers not ready: keep the shipped tags rather than delete them all.
            return "vat_sizes measured no mob; the tags are unchanged";
        }
        try {
            write(Path.of(out), tags);
        } catch (IOException e) {
            LOG.error("[vat_sizes] could not write the tags", e);
            return "vat_sizes failed: " + e.getMessage();
        }
        return "vat_sizes wrote " + tags + " to " + out;
    }

    /** Logs the model size of {@code type}'s baby, for comparing babies with their adults' tags. */
    private static void logBaby(Minecraft minecraft, Level level, ModelBounds bounds, EntityType<?> type,
            ResourceLocation id) {
        if (!(type.create(level) instanceof Mob baby)) {
            return;
        }
        baby.setBaby(true);
        if (!baby.isBaby()) {
            return;
        }
        face(baby);
        if (bounds.measure(minecraft.getEntityRenderDispatcher(), baby, 0F)) {
            LOG.info("[vat_sizes] {} baby: hitbox {} x {}, model {} x {} x {} high", id, baby.getBbWidth(),
                    baby.getBbHeight(), bounds.maxX() - bounds.minX(), bounds.maxZ() - bounds.minZ(),
                    bounds.maxY() - bounds.minY());
        }
    }

    /** Turns {@code entity} to face south, as {@link VatView#face} turns a vat's mob. */
    private static void face(Entity entity) {
        entity.setYRot(0F);
        entity.yRotO = 0F;
        if (entity instanceof LivingEntity living) {
            living.yBodyRot = 0F;
            living.yBodyRotO = 0F;
            living.yHeadRot = 0F;
            living.yHeadRotO = 0F;
        }
    }

    private static void write(Path folder, Map<String, List<String>> tags) throws IOException {
        Files.createDirectories(folder);
        try (Stream<Path> old = Files.list(folder)) {
            for (Path file : (Iterable<Path>) old::iterator) {
                if (file.getFileName().toString().endsWith(".json")) {
                    Files.delete(file);
                }
            }
        }
        for (Map.Entry<String, List<String>> tag : tags.entrySet()) {
            StringBuilder json = new StringBuilder("{\n  \"values\": [\n");
            List<String> ids = tag.getValue();
            ids.sort(null);
            for (int i = 0; i < ids.size(); i++) {
                json.append("    \"").append(ids.get(i)).append('"').append(i + 1 < ids.size() ? ",\n" : "\n");
            }
            json.append("  ]\n}");
            Files.writeString(folder.resolve(tag.getKey() + ".json"), json, StandardCharsets.UTF_8);
        }
    }
}

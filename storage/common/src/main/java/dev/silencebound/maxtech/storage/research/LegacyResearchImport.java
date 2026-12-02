package dev.silencebound.maxtech.storage.research;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.research.LegacyImport;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.save.LegacySavedData;
import dev.silencebound.maxtech.lib.save.SavedDataFiles;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.save.StorageSaveFormats;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

/**
 * Reads the research progress Storage saved itself before its tree moved to Lib (Storage 0.13 and earlier), for Lib's
 * one-time import ({@link LegacyImport}): the teams in {@code data/maxtech_storage_research.dat} and what they scanned
 * and analysed in {@code data/maxtech_storage_research_sources.dat}, each from its backup when the file is missing or
 * broken. The discovered items and fluids, the credited advancements and the scanned and analysed ids become the seen
 * sets {@link StorageResearch#DISCOVERED_ITEMS}, {@link StorageResearch#DISCOVERED_FLUIDS},
 * {@link Research#SEEN_ADVANCEMENTS}, {@link StorageResearch#SCANNED} and {@link StorageResearch#ANALYSED}. The files
 * are only read, so an older Storage still loads them. Server thread.
 */
public final class LegacyResearchImport {
    /** The research file's name in the Overworld's data folder, without {@code .dat}. */
    public static final String RESEARCH_FILE = LegacySavedData.legacyName(MaxtechStorage.id("research"));
    /** The source file's name, without {@code .dat}. */
    public static final String SOURCES_FILE = LegacySavedData.legacyName(MaxtechStorage.id("research_sources"));

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String VALUE = "port_value";

    /** One team as Storage saved it. */
    private record OldTeam(UUID anchor, long created, List<UUID> members, List<ResourceLocation> completed,
            Map<String, Long> counters, long points, long tokenProgress, int tokens, List<ResourceLocation> items,
            List<ResourceLocation> fluids, List<ResourceLocation> advancements) {
        static final Codec<OldTeam> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("anchor").forGetter(OldTeam::anchor),
                Codec.LONG.optionalFieldOf("created", 0L).forGetter(OldTeam::created),
                UUIDUtil.CODEC.listOf().optionalFieldOf("members", List.of()).forGetter(OldTeam::members),
                ResourceLocation.CODEC.listOf().optionalFieldOf("completed", List.of()).forGetter(OldTeam::completed),
                Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("counters", Map.of()).forGetter(
                        OldTeam::counters),
                Codec.LONG.optionalFieldOf("points", 0L).forGetter(OldTeam::points),
                Codec.LONG.optionalFieldOf("token_progress", 0L).forGetter(OldTeam::tokenProgress),
                Codec.INT.optionalFieldOf("tokens", 0).forGetter(OldTeam::tokens),
                ResourceLocation.CODEC.listOf().optionalFieldOf("discovered_items", List.of())
                        .forGetter(OldTeam::items),
                ResourceLocation.CODEC.listOf().optionalFieldOf("discovered_fluids", List.of())
                        .forGetter(OldTeam::fluids),
                ResourceLocation.CODEC.listOf().optionalFieldOf("advancements", List.of())
                        .forGetter(OldTeam::advancements))
                .apply(instance, OldTeam::new));
    }

    /** What one team scanned and analysed, keyed by its anchor. */
    private record OldSources(UUID team, List<ResourceLocation> scanned, List<ResourceLocation> analysed) {
        static final Codec<OldSources> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("team").forGetter(OldSources::team),
                ResourceLocation.CODEC.listOf().optionalFieldOf("scanned", List.of()).forGetter(OldSources::scanned),
                ResourceLocation.CODEC.listOf().optionalFieldOf("analysed", List.of()).forGetter(OldSources::analysed))
                .apply(instance, OldSources::new));
    }

    private static final Codec<List<OldTeam>> TEAMS = StorageSaveFormats.SAVED_DATA.codec(MaxtechStorage.id("research"),
            OldTeam.CODEC.listOf());
    private static final Codec<List<OldSources>> SOURCES = StorageSaveFormats.SAVED_DATA
            .codec(MaxtechStorage.id("research_sources"), OldSources.CODEC.listOf());

    private LegacyResearchImport() {
    }

    /** The legacy teams of {@code server}'s world, oldest first; Lib calls it once per world. */
    public static List<LegacyImport.Team> load(MinecraftServer server) {
        Path root = server.getWorldPath(LevelResource.ROOT).normalize();
        return read(LegacySavedData.legacyFolder(Level.OVERWORLD, root), server.registryAccess());
    }

    /**
     * The legacy teams in the data folder {@code folder}, oldest first, with the sets they scanned and analysed; empty
     * when neither file nor its backup is there. A file that cannot be read throws, so Lib leaves the import for the
     * next start rather than starting without the progress.
     */
    public static List<LegacyImport.Team> read(Path folder, HolderLookup.Provider registries) {
        List<OldTeam> teams = decode(folder, RESEARCH_FILE, TEAMS, registries).orElse(List.of());
        List<OldSources> sources = decode(folder, SOURCES_FILE, SOURCES, registries).orElse(List.of());
        Map<UUID, OldSources> sourcesOf = new LinkedHashMap<>();
        for (OldSources team : sources) {
            sourcesOf.put(team.team(), team);
        }
        List<OldTeam> sorted = new ArrayList<>(teams);
        sorted.sort((a, b) -> Long.compare(a.created(), b.created()));
        List<LegacyImport.Team> result = new ArrayList<>(sorted.size() + sourcesOf.size());
        long newest = -1;
        for (OldTeam team : sorted) {
            newest = Math.max(newest, team.created());
            OldSources scanned = sourcesOf.remove(team.anchor());
            Map<String, List<ResourceLocation>> seen = new LinkedHashMap<>();
            put(seen, StorageResearch.DISCOVERED_ITEMS, team.items());
            put(seen, StorageResearch.DISCOVERED_FLUIDS, team.fluids());
            put(seen, Research.SEEN_ADVANCEMENTS, team.advancements());
            if (scanned != null) {
                put(seen, StorageResearch.SCANNED, scanned.scanned());
                put(seen, StorageResearch.ANALYSED, scanned.analysed());
            }
            Set<UUID> members = new LinkedHashSet<>(team.members());
            members.add(team.anchor());
            result.add(new LegacyImport.Team(team.anchor(), team.created(), members, team.completed(), team.counters(),
                    team.points(), team.tokenProgress(), team.tokens(), seen));
        }
        // Sources of an anchor without a saved team (never possible in Storage, but kept rather than dropped).
        for (OldSources orphan : sourcesOf.values()) {
            Map<String, List<ResourceLocation>> seen = new LinkedHashMap<>();
            put(seen, StorageResearch.SCANNED, orphan.scanned());
            put(seen, StorageResearch.ANALYSED, orphan.analysed());
            result.add(new LegacyImport.Team(orphan.team(), ++newest, Set.of(orphan.team()), List.of(), Map.of(), 0, 0,
                    0, seen));
        }
        return result;
    }

    private static void put(Map<String, List<ResourceLocation>> seen, String name, List<ResourceLocation> ids) {
        if (!ids.isEmpty()) {
            seen.put(name, ids);
        }
    }

    /** {@code name}'s saved value in {@code folder}, else its backup's; empty when neither exists. */
    private static <T> Optional<T> decode(Path folder, String name, Codec<T> codec, HolderLookup.Provider registries) {
        Path file = folder.resolve(name + ".dat");
        Path backup = SavedDataFiles.backupOf(file);
        IllegalStateException failure = null;
        for (Path candidate : new Path[]{file, backup}) {
            if (!Files.isRegularFile(candidate)) {
                continue;
            }
            try {
                CompoundTag data = NbtIo.readCompressed(candidate, NbtAccounter.unlimitedHeap()).getCompound("data");
                Tag saved = data.contains(VALUE) && data.size() == 1 ? data.get(VALUE) : data;
                return Optional.of(codec.parse(registries.createSerializationContext(NbtOps.INSTANCE), saved)
                        .getOrThrow(IllegalStateException::new));
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Could not read the old research save {}", candidate, e);
                failure = new IllegalStateException("Old research save " + candidate + " could not be read", e);
            }
        }
        if (failure != null) {
            throw failure;
        }
        return Optional.empty();
    }
}

package dev.silencebound.maxtech.lib.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Reading balance files from packs ({@link BalanceData#read}); the merge itself is {@link BalanceFilesTest}. */
class BalanceDataTest {
    @TempDir
    Path dir;

    @Test
    void readsFilesOfEveryPackAndMergesLaterPacksLast() throws IOException {
        Path first = pack("first", "ns/maxtech_lib/balance/b.json", "{\"scheduler.ownerBudgetMicros\": 100}");
        write(first, "ns/maxtech_lib/balance/a.json", "{\"scheduler.ownerBudgetMicros\": 50, \"x\": 1}");
        Path second = pack("second", "other/maxtech_lib/balance/a.json", "{\"scheduler.ownerBudgetMicros\": 300}");

        try (CloseableResourceManager manager = manager(first, second)) {
            var sources = BalanceData.read(manager, "balance", List.of("maxtech_lib")).getOrDefault("maxtech_lib",
                    List.of());

            assertEquals(3, sources.size());
            var overlay = BalanceFiles.overlay(sources, new BalanceFilesTest.Spec(), "preset");
            assertEquals(300, overlay.values().get("scheduler.ownerBudgetMicros"), "the later pack wins");
            assertEquals(1, overlay.problems().size(), "the unknown key of the first pack: " + overlay.problems());
            List<BalanceFiles.Source> firstPack = new ArrayList<>();
            for (BalanceFiles.Source source : sources) {
                if (source.pack() == 0) {
                    firstPack.add(source);
                }
            }
            var firstOnly = BalanceFiles.overlay(firstPack, new BalanceFilesTest.Spec(), "preset");
            assertEquals(100, firstOnly.values().get("scheduler.ownerBudgetMicros"), "b.json after a.json in a pack");
        }
    }

    @Test
    void badJsonAndNonObjectsAreSkippedWithoutHidingTheOthers() throws IOException {
        Path pack = pack("p", "ns/maxtech_lib/balance/broken.json", "{\"scheduler.ownerBudgetMicros\": ");
        write(pack, "ns/maxtech_lib/balance/list.json", "[1, 2]");
        write(pack, "ns/maxtech_lib/balance/good.json", "{\"networks.allowAnchors\": false}");
        write(pack, "ns/other_mod/balance/ignored.json", "{\"networks.allowAnchors\": true}");

        try (CloseableResourceManager manager = manager(pack)) {
            var sources = BalanceData.read(manager, "balance", List.of("maxtech_lib")).getOrDefault("maxtech_lib",
                    List.of());

            assertEquals(1, sources.size());
            assertEquals(Map.of("networks.allowAnchors", new JsonPrimitive(false)), sources.get(0).values());
            assertTrue(sources.get(0).name().endsWith("good"), sources.get(0).name());
        }
    }

    private Path pack(String name, String file, String content) throws IOException {
        Path root = dir.resolve(name);
        Files.createDirectories(root);
        write(root, file, content);
        return root;
    }

    private static void write(Path root, String file, String content) throws IOException {
        Path path = root.resolve("data").resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, content);
    }

    private static CloseableResourceManager manager(Path... roots) {
        List<PackResources> packs = new ArrayList<>();
        for (Path root : roots) {
            String id = String.valueOf(root.getFileName());
            packs.add(new PathPackResources(
                    new PackLocationInfo(id, Component.literal(id), PackSource.DEFAULT, Optional.empty()), root));
        }
        return new MultiPackResourceManager(PackType.SERVER_DATA, packs);
    }
}

package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.neoforge.guide.GuideConfigText;
import dev.silencebound.maxtech.lib.neoforge.guide.LibGuides;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.dev.GuideScenes;
import dev.silencebound.maxtech.storage.guide.GuideContent;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import guideme.compiler.MdAstNodeAdapter;
import guideme.compiler.PageCompiler;
import guideme.compiler.ParsedGuidePage;
import guideme.compiler.TagCompiler;
import guideme.extensions.ExtensionCollection;
import guideme.internal.extensions.DefaultExtensions;
import guideme.libs.mdast.mdx.model.MdxJsxAttribute;
import guideme.libs.mdast.mdx.model.MdxJsxAttributeNode;
import guideme.libs.mdast.mdx.model.MdxJsxElementFields;
import guideme.libs.mdast.model.MdAstNode;
import guideme.libs.mdast.model.MdAstParent;
import guideme.scene.SceneTagCompiler;
import guideme.scene.element.SceneElementTagCompiler;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import net.neoforged.neoforge.resource.ResourcePackLoader;
import net.neoforged.neoforgespi.language.IModFileInfo;

/**
 * Storage's pages through GuideME's own Markdown parser ({@code PageCompiler.parse}), on the server: every page parses,
 * every tag is one GuideME or Lib ({@link LibGuides#tagCompilers()}) draws, scene elements sit only in a
 * {@code <GameScene>}, every {@code <Config>} names a config value (Storage's server config, or another mod's with its
 * namespace), every scene {@code <Block>} names a block with the properties written, and every
 * {@code <ImportStructure>} file ships and holds its blocks. GuideME compiles pages only on a client, where it draws an
 * unknown tag as red text instead of failing; this catches it in CI.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class GuideMeGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_7x2x3");
    private static final String[] NAMES = {"guide_guideme_tags"};
    /** The structure files a page may import: the scenes {@link GuideScenes} builds ({@code guide_scene_*}). */
    private static final Set<String> SCENE_FILES = sceneFiles();
    /** The facings whose front the default scene camera sees ({@code Page#facing}). */
    private static final Set<String> SCENE_FACINGS = Set.of("north", "east", "up");
    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechStorage.MOD_ID,
                    dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION);

    static {
        FUNCTIONS.register(NAMES[0], () -> GuideMeGameTests::tags);
    }

    private GuideMeGameTests() {
    }

    private static Set<String> sceneFiles() {
        Set<String> files = new HashSet<>();
        for (GuideScenes.Scene scene : GuideScenes.Scene.values()) {
            files.add(scene.file());
        }
        return Set.copyOf(files);
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("guideme"));
        for (String name : NAMES) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(ResourceKey.create(
                            dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechStorage.id(name)), new TestData<>(environment, STRUCTURE, 20, 0, true)));
        }
    }

    private static void tags(GameTestHelper helper) {
        ExtensionCollection.Builder builder = ExtensionCollection.builder();
        DefaultExtensions.addAll(builder, Set.of());
        for (TagCompiler tag : LibGuides.tagCompilers()) {
            builder.add(TagCompiler.EXTENSION_POINT, tag);
        }
        ExtensionCollection extensions = builder.build();
        Set<String> tags = new HashSet<>();
        for (TagCompiler compiler : extensions.get(TagCompiler.EXTENSION_POINT)) {
            tags.addAll(compiler.getTagNames());
        }
        Set<String> sceneElements = new HashSet<>();
        for (SceneElementTagCompiler compiler : extensions.get(SceneElementTagCompiler.EXTENSION_POINT)) {
            sceneElements.addAll(compiler.getTagNames());
        }
        helper.assertTrue(tags.contains("Config") && tags.contains("ItemLink"), "tag names found: " + tags);

        List<String> problems = new ArrayList<>();
        Map<ResourceLocation, byte[]> assets = new TreeMap<>();
        Map<ResourceLocation, String> pages = readGuideFolder(assets, problems);
        helper.assertTrue(pages.size() >= 40, "found " + pages.size() + " pages");
        Set<String> used = new HashSet<>();
        for (Map.Entry<ResourceLocation, String> page : pages.entrySet()) {
            ParsedGuidePage parsed;
            try {
                parsed = PageCompiler.parse(MaxtechStorage.MOD_ID, "en_us", page.getKey(), page.getValue());
            } catch (RuntimeException e) {
                problems.add(page.getKey() + ": GuideME cannot parse it (" + e.getMessage() + ")");
                continue;
            }
            Page context = new Page(page.getKey(), tags, sceneElements, assets, used, problems);
            context.walk(parsed.getAstRoot(), false);
        }
        helper.assertTrue(used.contains(SceneTagCompiler.TAG_NAME), "the pages show a <GameScene>");
        helper.assertValueEqual(List.of(), problems, "GuideME page problems");
        helper.succeed();
    }

    /** One page's walk: which tags it may use, the structure files beside the pages, and where problems go. */
    private record Page(ResourceLocation id, Set<String> tags, Set<String> sceneElements,
            Map<ResourceLocation, byte[]> assets, Set<String> used, List<String> problems) {
        void walk(Object node, boolean inScene) {
            if (node instanceof MdxJsxElementFields el) {
                String name = Objects.requireNonNullElse(el.name(), "");
                used.add(name);
                if (inScene) {
                    if (!sceneElements.contains(name)) {
                        problems.add(id + ": <" + name + "> is no scene element GuideME knows");
                    }
                    sceneElement(el);
                } else if (!tags.contains(name)) {
                    problems.add(id + ": <" + name + "> is no tag GuideME or Lib draws");
                } else if (name.equals("Config")) {
                    config(el);
                }
                boolean scene = name.equals(SceneTagCompiler.TAG_NAME);
                for (Object child : el.children()) {
                    if (scene && !(child instanceof MdxJsxElementFields)) {
                        // GuideME's scene skips anything that is not an element, such as an annotation written on
                        // one line, which Markdown wraps in a paragraph.
                        problems.add(id + ": <GameScene> holds content GuideME skips; write each element on its"
                                + " own lines");
                    }
                    walk(child, scene);
                }
            } else if (node instanceof MdAstParent<?> parent) {
                for (Object child : parent.children()) {
                    walk(child, false);
                }
            }
        }

        private void config(MdxJsxElementFields el) {
            String key = el.getAttributeString("key", "");
            if (GuideConfigText.value(key, id.getNamespace()).isEmpty()) {
                problems.add(id + ": <Config> " + key + " is no config value");
            }
            attributesOnly(el, Set.of("key", "unit"));
        }

        private void sceneElement(MdxJsxElementFields el) {
            switch (Objects.requireNonNullElse(el.name(), "")) {
                case "Block" -> block(el);
                case "ImportStructure" -> structure(el.getAttributeString("src", ""));
                default -> {
                }
            }
        }

        private void block(MdxJsxElementFields el) {
            String idText = el.getAttributeString("id", "");
            ResourceLocation blockId = idText.contains(":")
                    ? ResourceLocation.tryParse(idText)
                    : ResourceLocation.tryBuild(id.getNamespace(), idText);
            Optional<Block> block = blockId == null ? Optional.empty() : BuiltInRegistries.BLOCK.getOptional(blockId);
            if (block.isEmpty()) {
                problems.add(id + ": <Block> " + idText + " is no block");
                return;
            }
            for (MdxJsxAttributeNode node : el.attributes()) {
                if (node instanceof MdxJsxAttribute attribute && attribute.name.startsWith("p:")) {
                    String property = attribute.name.substring(2);
                    Property<?> found = block.get().getStateDefinition().getProperty(property);
                    if (found == null || found.getValue(attribute.getStringValue()).isEmpty()) {
                        problems.add(
                                id + ": <Block> " + idText + " has no " + property + "=" + attribute.getStringValue());
                    }
                    facing("<Block> " + idText, property, attribute.getStringValue());
                }
            }
        }

        private void structure(String src) {
            byte[] bytes = assets.get(id.withPath(src));
            if (bytes == null || !SCENE_FILES.contains(src)) {
                problems.add(id + ": <ImportStructure> " + src + " is not shipped or no GuideScenes scene");
                return;
            }
            try {
                CompoundTag root = NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.unlimitedHeap());
                if (dev.silencebound.maxtech.lib.shim.saving.Nbt.getListOrEmpty(root, "blocks").isEmpty()) {
                    problems.add(id + ": " + src + " holds no blocks");
                }
                for (int i = 0; i < dev.silencebound.maxtech.lib.shim.saving.Nbt.getListOrEmpty(root, "palette")
                        .size(); i++) {
                    String name = dev.silencebound.maxtech.lib.shim.saving.Nbt.getStringOr(
                            dev.silencebound.maxtech.lib.shim.saving.Nbt.getCompoundOrEmpty(
                                    dev.silencebound.maxtech.lib.shim.saving.Nbt.getListOrEmpty(root, "palette"), i),
                            "Name", "");
                    ResourceLocation blockId = ResourceLocation.tryParse(name);
                    if (blockId == null || BuiltInRegistries.BLOCK.getOptional(blockId).isEmpty()) {
                        problems.add(id + ": " + src + " names the unknown block " + name);
                    }
                    CompoundTag properties = dev.silencebound.maxtech.lib.shim.saving.Nbt.getCompoundOrEmpty(
                            dev.silencebound.maxtech.lib.shim.saving.Nbt.getCompoundOrEmpty(
                                    dev.silencebound.maxtech.lib.shim.saving.Nbt.getListOrEmpty(root, "palette"), i),
                            "Properties");
                    facing(src + " " + name, "facing",
                            dev.silencebound.maxtech.lib.shim.saving.Nbt.getStringOr(properties, "facing", "north"));
                }
            } catch (IOException e) {
                problems.add(id + ": " + src + " cannot be read (" + e.getMessage() + ")");
            }
        }

        /**
         * GuideME's default scene camera (yaw 225, pitch 30, {@code CameraSettings}) shows a block's north, east and
         * top faces, and our models put a block's front on the side its {@code facing} names, so any other facing turns
         * the front away from the reader. A scene with its own {@code <IsometricCamera>} would need its own rule.
         */
        private void facing(String what, String property, String value) {
            if (property.equals("facing") && !SCENE_FACINGS.contains(value)) {
                problems.add(id + ": " + what + " faces " + value + ", away from the scene camera; use one of "
                        + SCENE_FACINGS);
            }
        }

        private void attributesOnly(MdxJsxElementFields el, Set<String> allowed) {
            for (MdxJsxAttributeNode node : el.attributes()) {
                if (node instanceof MdxJsxAttribute attribute && !allowed.contains(attribute.name)) {
                    problems.add(id + ": <" + el.name() + "> has no attribute " + attribute.name);
                }
            }
        }
    }

    /**
     * Every file under the guide's folder in every loaded mod, as GuideME lists them: pages ({@code .md}, outside
     * language folders) returned, other files into {@code assets}. Client assets read through each mod file's pack,
     * since a server has no client resources.
     */
    static Map<ResourceLocation, String> readGuideFolder(Map<ResourceLocation, byte[]> assets, List<String> problems) {
        String folder = "guides/" + GuideContent.GUIDE.getNamespace() + "/" + GuideContent.GUIDE.getPath();
        Map<ResourceLocation, String> pages = new TreeMap<>();
        PackLocationInfo location = new PackLocationInfo("maxtech_guideme_check", Component.empty(), PackSource.DEFAULT,
                Optional.empty());
        for (IModFileInfo file : ModList.get().getModFiles()) {
            try (PackResources pack = ResourcePackLoader.createPackForMod(file).openPrimary(location)) {
                for (String namespace : pack.getNamespaces(PackType.CLIENT_RESOURCES)) {
                    pack.listResources(PackType.CLIENT_RESOURCES, namespace, folder, (resourceId, resource) -> {
                        ResourceLocation id = resourceId.withPath(resourceId.getPath().substring(folder.length() + 1));
                        try (InputStream in = resource.get()) {
                            byte[] bytes = in.readAllBytes();
                            if (!id.getPath().endsWith(".md")) {
                                assets.put(id, bytes);
                            } else if (!id.getPath().startsWith("_")) {
                                pages.put(id, new String(bytes, StandardCharsets.UTF_8));
                            }
                        } catch (IOException e) {
                            problems.add(id + ": cannot read (" + e.getMessage() + ")");
                        }
                    });
                }
            }
        }
        return pages;
    }
}

package dev.silencebound.maxtech.storage.neoforge.guide;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.silencebound.maxtech.lib.neoforge.guide.ConfigTagCompiler;
import dev.silencebound.maxtech.lib.neoforge.guide.GuideConfigText;
import dev.silencebound.maxtech.lib.neoforge.guide.TasksTagCompiler;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Makes a MaxTech guide's own tags readable on the guide website. The website generator (GuideME 26.1's, see the guide
 * website section of {@code storage/neoforge/build.gradle.kts}) draws only GuideME's built-in tags, so this rewrites
 * the exported guide JSON before the generator reads it: {@code <Config key unit />} becomes the config's
 * <b>default</b> value with its unit in bold (the website belongs to no server), {@code <KeyBind id />} the key's
 * default binding, and {@code <GuideTasks />} the text it shows outside a world. A bare attribute such as
 * {@code <GameScene interactive>} gets the value {@code "true"}, since GuideME exports it without one and its JSON
 * reader then fails; scene annotations are dropped ({@link #DROPPED}). Runs once in the export client.
 */
public final class GuideWebExport {
    /** The tags this rewrites; every other tag on a page must be one GuideME's website draws. */
    public static final Set<String> TAGS = Set.of(ConfigTagCompiler.TAG_NAME, "KeyBind", TasksTagCompiler.TAG_NAME);
    /**
     * Scene annotations, left out of the website: GuideME 26.1's published jar has their attribute records without
     * constructors, so the generator fails on any page that has one. The scene itself stays.
     */
    public static final Set<String> DROPPED = Set.of("DiamondAnnotation", "BoxAnnotation", "LineAnnotation");
    private static final Logger LOG = LoggerFactory.getLogger(GuideWebExport.class);
    private static final String TEXT_ELEMENT = "mdxJsxTextElement";
    private static final String FLOW_ELEMENT = "mdxJsxFlowElement";
    private static final String ATTRIBUTE = "mdxJsxAttribute";

    private final Function<String, Optional<String>> keyNames;
    private final String tasksText;

    /**
     * @param keyNames
     *            a key mapping's id to the name of its default key, empty for an unknown id
     * @param tasksText
     *            what replaces {@code <GuideTasks />}
     */
    public GuideWebExport(Function<String, Optional<String>> keyNames, String tasksText) {
        this.keyNames = keyNames;
        this.tasksText = tasksText;
    }

    /** Rewrites every page of an exported guide ({@code guide.json.gz}'s root object) in place. */
    public void rewriteGuide(JsonObject guide) {
        if (guide.get("pages") instanceof JsonObject pages) {
            for (Map.Entry<String, JsonElement> page : pages.entrySet()) {
                if (page.getValue() instanceof JsonObject exported && exported.get("astRoot") != null) {
                    rewritePage(page.getKey(), exported.get("astRoot"));
                }
            }
        }
    }

    /** Rewrites one page's tree in place; {@code pageId} ({@code maxtech_storage:cells.md}) names its page. */
    public void rewritePage(String pageId, JsonElement astRoot) {
        rewrite(namespace(pageId), astRoot);
    }

    private void rewrite(String namespace, JsonElement node) {
        if (node instanceof JsonArray array) {
            for (int i = 0; i < array.size(); i++) {
                JsonElement child = array.get(i);
                if (child instanceof JsonObject object && string(object, "type").equals(FLOW_ELEMENT)
                        && DROPPED.contains(string(object, "name"))) {
                    array.remove(i);
                    i--;
                    continue;
                }
                Optional<JsonObject> replacement = child instanceof JsonObject object
                        ? replacement(namespace, object)
                        : Optional.empty();
                if (replacement.isPresent()) {
                    array.set(i, replacement.get());
                } else {
                    rewrite(namespace, child);
                }
            }
        } else if (node instanceof JsonObject object) {
            if (string(object, "type").equals(ATTRIBUTE) && !object.has("value")) {
                // A bare attribute (<GameScene interactive>) is exported without a value, which GuideME's JSON reader
                // fails on; it means true.
                object.addProperty("value", "true");
            }
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                rewrite(namespace, entry.getValue());
            }
        }
    }

    /** The node that replaces a MaxTech tag; empty for anything else, or a tag whose value is unknown. */
    private Optional<JsonObject> replacement(String namespace, JsonObject node) {
        String type = string(node, "type");
        if (!type.equals(TEXT_ELEMENT) && !type.equals(FLOW_ELEMENT)) {
            return Optional.empty();
        }
        String name = string(node, "name");
        if (name.equals(TasksTagCompiler.TAG_NAME)) {
            return Optional.of(element("paragraph", textNode(tasksText)));
        }
        Optional<String> text = switch (name) {
            case ConfigTagCompiler.TAG_NAME -> configText(attribute(node, "key"), attribute(node, "unit"), namespace);
            case "KeyBind" -> keyNames.apply(attribute(node, "id"));
            default -> Optional.empty();
        };
        if (text.isEmpty()) {
            if (TAGS.contains(name)) {
                LOG.warn("Guide website: <{}> has no value to show; left for the website to report", name);
            }
            return Optional.empty();
        }
        JsonObject strong = element("strong", textNode(text.get()));
        return Optional.of(type.equals(FLOW_ELEMENT) ? element("paragraph", strong) : strong);
    }

    /**
     * The default of a config value as a page in {@code namespace} shows it ({@link GuideConfigText}); empty for an
     * unknown key.
     */
    public static Optional<String> configText(String key, String unit, String namespace) {
        return GuideConfigText.value(key, namespace)
                .map(value -> GuideConfigText.text(value.defaultValue(), unit).getString());
    }

    private static String namespace(String pageId) {
        int colon = pageId.indexOf(':');
        return colon < 0 ? "" : pageId.substring(0, colon);
    }

    private static String attribute(JsonObject node, String name) {
        if (node.get("attributes") instanceof JsonArray attributes) {
            for (JsonElement attribute : attributes) {
                if (attribute instanceof JsonObject object && string(object, "name").equals(name)) {
                    return string(object, "value");
                }
            }
        }
        return "";
    }

    private static String string(JsonObject node, String member) {
        JsonElement value = node.get(member);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    private static JsonObject textNode(String text) {
        JsonObject node = new JsonObject();
        node.addProperty("type", "text");
        node.addProperty("value", text);
        return node;
    }

    private static JsonObject element(String type, JsonObject child) {
        JsonObject node = new JsonObject();
        node.addProperty("type", type);
        JsonArray children = new JsonArray();
        children.add(child);
        node.add("children", children);
        return node;
    }
}

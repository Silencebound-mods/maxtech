package dev.silencebound.maxtech.storage.neoforge.compat.ftbquests;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * The FTB Quests compat's ids and texts. Plain data without FTB classes, so datagen writes the lang lines without FTB
 * Quests on the classpath. FTB Quests names a task type {@code ftbquests.task.<namespace>.<path>} and a reward type
 * {@code ftbquests.reward.<namespace>.<path>}.
 */
public final class FtbQuestsLang {
    /** FTB Quests' mod id. */
    public static final String MOD_ID = "ftbquests";
    public static final ResourceLocation NETWORK_TASK = MaxtechStorage.id("network_stock");
    public static final ResourceLocation RESEARCH_TASK = MaxtechStorage.id("research");
    public static final ResourceLocation RESEARCH_REWARD = MaxtechStorage.id("research");
    /** A network task's title: amount and resource name. */
    public static final String NETWORK_TITLE = "ftbquests.task." + MaxtechStorage.MOD_ID + ".network_stock.title";
    /** A research task's and reward's title: the entry's name. */
    public static final String RESEARCH_TITLE = "ftbquests.task." + MaxtechStorage.MOD_ID + ".research.title";
    public static final String GRANT_TITLE = "ftbquests.reward." + MaxtechStorage.MOD_ID + ".research.title";

    private FtbQuestsLang() {
    }

    static String taskKey(ResourceLocation id) {
        return "ftbquests.task." + id.getNamespace() + "." + id.getPath();
    }

    static String rewardKey(ResourceLocation id) {
        return "ftbquests.reward." + id.getNamespace() + "." + id.getPath();
    }

    /** The English lines by key, for datagen. */
    public static Map<String, String> translations() {
        Map<String, String> out = new LinkedHashMap<>();
        out.put(taskKey(NETWORK_TASK), "Have in your team's networks");
        out.put(taskKey(RESEARCH_TASK), "Finish research");
        out.put(rewardKey(RESEARCH_REWARD), "Grant research");
        out.put(NETWORK_TITLE, "Have %s %s in your networks");
        out.put(RESEARCH_TITLE, "Finish research: %s");
        out.put(GRANT_TITLE, "Research: %s");
        return out;
    }
}

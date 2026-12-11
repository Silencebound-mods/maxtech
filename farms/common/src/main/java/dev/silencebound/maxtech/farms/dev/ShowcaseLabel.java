package dev.silencebound.maxtech.farms.dev;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import java.util.List;
import java.util.Locale;

/** The signs that name the parts of a station, up to four lines each; the English texts feed the language provider. */
@SuppressWarnings("ImmutableEnumChecker") // List.of is unmodifiable; the checker only knows Guava's lists
enum ShowcaseLabel {
    LAB_HUB("Lab hub", "Nutrient tank", "and MU store;", "open it"), LAB_TUBES("Lab tubes", "Join the hub",
            "and machines", "into one lab"), LAB_PORT("Fluid port", "Pipes push", "medium in to",
                    "the hub tank"), LAB_MIXER("Mixer", "Bone meal and", "water make", "basic medium"), LAB_REFUSE(
                            "Wrong item?", "The mixer", "refuses it:", "try the flesh"), LAB_CHEST("Chest",
                                    "Bone meal and", "rotten flesh,", "put in a mixer"), LAB_CANISTERS("Canisters",
                                            "1k, 4k, 16k mB", "Use them on", "mixer or hub"),

    MEDIA_BASIC("Basic", "medium", "Classes I, II", "(Overworld)"), MEDIA_ENRICHED("Enriched", "medium",
            "Classes I to IV", "(Nether)"), MEDIA_ADVANCED("Advanced", "medium", "Classes I to V",
                    "(End)"), MEDIA_COW("Cow", "Class I", "Runs on any", "medium"), MEDIA_PAUSED("Iron golem",
                            "Class III", "Above basic:", "vat is paused"), MEDIA_ENDERMAN("Enderman", "Class II",
                                    "Runs on", "enriched"), MEDIA_GOLEM("Iron golem", "Class III", "Runs on",
                                            "enriched"), MEDIA_WARDEN("Warden", "Class V", "Only advanced", "runs it"),

    UP_HUB("Lab hub", "Full tank of", "basic medium", "for every vat"), UP_PLAIN("No card", "Base cycle,",
            "one kill per", "cycle"), UP_SPEED("Speed card", "Shorter cycle,", "same cost per", "kill"), UP_BATCH(
                    "Batch card", "More kills per", "cycle, at the", "cost of as many"), UP_PLAYER_KILL("Player-kill",
                            "card: skulls", "and heads can",
                            "drop"), UP_STACK("Stacked", "Two speed and", "one batch card", "add up"), UP_RATES(
                                    "Rate modes", "Switch them in",
                                    "the vat screen"), UP_NORMAL("Normal", "Standard cycle", "and cost"), UP_BOOST(
                                            "Boost", "Faster cycle,", "more nutrient",
                                            "per cycle"), UP_AUTO("Auto", "Boosts while", "the tank is", "well filled"),

    DROPS_HUB("Lab hub", "Open it: the", "output shows", "the drops"), DROPS_PLAIN("Wither skel.", "No card:",
            "skulls never", "drop here"), DROPS_CARD("Wither skel.", "With the card:", "skulls can",
                    "drop"), DROPS_CREEPER("Creeper", "Plain drops", "only; discs", "need a catalyst"),

    XP_HUB("Lab hub", "Holds kill XP", "Sneak + use", "takes it"), XP_VAT("Cow vat", "Kills give XP", "only if config",
            "xpDrops is on"), XP_ON("limits.xpDrops", "is ON: the vat", "fills the hub",
                    "with XP"), XP_OFF("limits.xpDrops", "is OFF: this", "hub was filled", "by the showcase"),

    SAMPLER_CHEST("Chest", "Sampler, vials", "and upgrades", "in here"), SAMPLER_HUB("Lab hub", "Charges the",
            "sampler inside", "Sneak: take it"), SAMPLER_COW("Cow", "Class I", "Hold use to",
                    "sample"), SAMPLER_ENDERMAN("Enderman", "Class II"), SAMPLER_GOLEM("Iron golem",
                            "Class III"), SAMPLER_WARDEN("Warden", "Class V", "Above every", "medium"), SAMPLER_STAND(
                                    "Armor stand", "Not a mob:", "the sampler", "refuses it"), SAMPLER_BEDS(
                                            "Mineral beds", "Sample them with", "the mineral", "upgrade"),

    RESEARCH_HUB("Lab hub", "Pays the bench", "and the vat"), RESEARCH_VAT("Cow vat", "Each cycle earns",
            "research points"), RESEARCH_BENCH("Experiment bench", "Use it: Research", "tab, Experiment", "tab"),

    MINERALS_HUB("Lab hub", "Advanced", "medium: every", "mineral grows"), MINERALS_OVERWORLD("Phosphorite",
            "Overworld", "Open from",
            "the start"), MINERALS_NETHER("Cinderite", "Nether", "Needs", "Contain. II"), MINERALS_END("Void salt",
                    "End", "Needs", "Contain. III"), MINERALS_SEED("Crystal seed", "Its own", "mineral;",
                            "no gate"), MINERALS_BENCH("Experiment bench", "Research tab:", "Minerals"),

    CROPS_HUB("Lab hub", "Enriched", "medium for", "every plot"), CROPS_CONTROLLER("Rack controller", "One per rack;",
            "use it for", "the screen"), CROPS_WHEAT("Zone Wheat", "Lower shelf,", "front row"), CROPS_OAK("Zone Oak",
                    "Lower shelf,", "back row"), CROPS_TOP_FRONT("Top shelf", "Own plants:", "carrots, wart",
                            "(wart: Cont. II)"), CROPS_TOP_BACK("Top shelf", "Birch sapling;", "paint the rest",
                                    "with the tool"), CROPS_TOOL("Chest", "Zone tool,", "bound to",
                                            "the rack"), CROPS_BENCH("Experiment bench", "Research tab:", "Crops"),

    ANIMALS_HUB("Lab hub", "Advanced", "medium for", "every stall"), ANIMALS_CONTROLLER("Row controller", "Tool cards",
            "are inside;", "use it"), ANIMALS_COW("Cow", "Full size", "in a normal", "stall"), ANIMALS_SHEEP(
                    "Red sheep", "Keeps its", "wool colour"), ANIMALS_CHICKEN("Chicken", "Every animal", "keeps its",
                            "own size"), ANIMALS_HORSE("Horse", "Big stall:", "two wide,", "three long"), ANIMALS_BACK(
                                    "Back row", "White sheep,", "pig, goat,", "mooshroom"), ANIMALS_CHEST("Chest",
                                            "Empty buckets,", "bottles", "and bowls"), ANIMALS_BENCH("Experiment bench",
                                                    "Research tab:", "Animals"), BREEDING_HUB("Lab hub", "Powers the",
                                                            "bridges"), BREEDING_BRIDGE("Gene Bridge", "Breeds the",
                                                                    "two vats beside",
                                                                    "it; parents pause"), BREEDING_REFUSED(
                                                                            "Gene Bridge", "Different", "minerals:",
                                                                            "refused"), BREEDING_CHEST("Chest",
                                                                                    "Gel bucket",
                                                                                    "and canister"), BRIDGE_CELL_HUB(
                                                                                            "Lab hub",
                                                                                            "Powers the cells",
                                                                                            "through their",
                                                                                            "rack"), BRIDGE_CELL_STALLS(
                                                                                                    "Stall row cell",
                                                                                                    "Breeds the two",
                                                                                                    "cows beside it;",
                                                                                                    "they pause"), BRIDGE_CELL_END(
                                                                                                            "Row-end cell",
                                                                                                            "Needs a plot",
                                                                                                            "on both sides"), BRIDGE_CELL_RACK(
                                                                                                                    "Soil rack cell",
                                                                                                                    "Breeds the two",
                                                                                                                    "wheat trays",
                                                                                                                    "beside it"), BOOSTERS_NONE(
                                                                                                                            "Creeper",
                                                                                                                            "No catalyst:",
                                                                                                                            "no discs"), BOOSTERS_I(
                                                                                                                                    "Creeper",
                                                                                                                                    "Catalyst I:",
                                                                                                                                    "a quarter",
                                                                                                                                    "of the discs"), BOOSTERS_III(
                                                                                                                                            "Creeper",
                                                                                                                                            "Catalyst III:",
                                                                                                                                            "every disc"), BOOSTERS_CLIMATE(
                                                                                                                                                    "Creeper",
                                                                                                                                                    "Desert card:",
                                                                                                                                                    "biome drops",
                                                                                                                                                    "(none here)"), BOOSTERS_CHEST(
                                                                                                                                                            "Chest",
                                                                                                                                                            "Climate cards",
                                                                                                                                                            "and catalysts");

    private final List<String> lines;

    ShowcaseLabel(String... lines) {
        this.lines = List.of(lines);
    }

    /** The lang key of line {@code line} (0 to 3). */
    String key(int line) {
        return "showcase." + MaxtechFarms.MOD_ID + ".label." + name().toLowerCase(Locale.ROOT) + "." + (line + 1);
    }

    /** The English text of line {@code line} (0 to 3); empty past the last line. */
    String english(int line) {
        return line < lines.size() ? lines.get(line) : "";
    }
}

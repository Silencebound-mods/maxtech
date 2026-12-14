package dev.silencebound.maxtech.farms.dev;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import java.util.List;
import java.util.Locale;

/**
 * One pad of the showcase, each showing one idea. The English texts live here so the language provider and the builder
 * share them; the three sign hints are short enough to fit a sign.
 */
public enum ShowcaseStation {
    LAB, MEDIA, UPGRADES, DROPS, XP, SAMPLER, RESEARCH, MINERALS, CROPS, ANIMALS, BREEDING, BRIDGE_CELL, BOOSTERS;

    /** The command argument and lang key part. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String nameKey() {
        return key("name");
    }

    /** Sign line {@code line} (1 to 3). */
    public String hintKey(int line) {
        return key("hint" + line);
    }

    public String summaryKey() {
        return key("summary");
    }

    /** The English name. */
    String english() {
        return switch (this) {
            case LAB -> "Lab basics";
            case MEDIA -> "Media and classes";
            case UPGRADES -> "Vat upgrades";
            case DROPS -> "Drop tiers";
            case XP -> "Hub XP";
            case SAMPLER -> "Sampler";
            case RESEARCH -> "Research";
            case MINERALS -> "Minerals research";
            case CROPS -> "Crops research";
            case ANIMALS -> "Animals";
            case BREEDING -> "Breeding";
            case BRIDGE_CELL -> "Bridge cells";
            case BOOSTERS -> "Boosters";
        };
    }

    /** The sign's three hint lines. */
    List<String> hints() {
        return switch (this) {
            case LAB -> List.of("Hub, tubes, port,", "mixer, canisters;", "try the flesh");
            case MEDIA -> List.of("Three media, one", "vat above basic", "is paused");
            case UPGRADES -> List.of("Cards side by", "side; rate modes", "in the back row");
            case DROPS -> List.of("Skulls need the", "player-kill card;", "creeper: Boosters");
            case XP -> List.of("Hub holds kill XP;", "sneak + use", "takes it");
            case SAMPLER -> List.of("Tablet, vials and", "upgrades in the", "chest; scan mobs");
            case RESEARCH -> List.of("Open the bench:", "Research tab; the", "mode is untouched");
            case MINERALS -> List.of("Mineral vats earn", "Minerals points;", "bench: Minerals");
            case CROPS -> List.of("Rack plots earn", "Crops points;", "bench: Crops");
            case ANIMALS -> List.of("Stalls earn Animals", "points; bench:", "Animals");
            case BREEDING -> List.of("Gene Bridges", "between two vats;", "click for status");
            case BRIDGE_CELL -> List.of("Bridge cells in", "a stall row and a", "soil rack");
            case BOOSTERS -> List.of("Catalysts open", "creeper discs;", "cards: biomes");
        };
    }

    String summary() {
        return switch (this) {
            case LAB -> "A lab hub with its nutrient tank, lab tubes, a fluid port, a mixer making basic medium and"
                    + " another beside a chest of bone meal and rotten flesh (the mixer refuses the flesh), and a chest"
                    + " of canisters and a bucket.";
            case MEDIA -> "Three labs, one per medium: basic (classes I-II) with a cow and an iron golem that is"
                    + " paused, enriched (I-IV) with an enderman and an iron golem, advanced (I-V) with a warden.";
            case UPGRADES -> "Gel vats with no card, speed, batch and player-kill cards and stacked cards side by"
                    + " side, and three vats on the rate modes Normal, Boost and Auto.";
            case DROPS -> "A wither skeleton vat without and one with the player-kill card (skulls drop only with it)"
                    + " and a creeper vat whose conditional drops need a catalyst (see the Boosters station).";
            case XP -> "A lab hub filled with experience and a cow vat; limits.xpDrops decides whether the vat adds"
                    + " to it, and a sign says which. Sneak and use the hub to take the experience.";
            case SAMPLER -> "A chest with the sampler tablet (full and empty), vials and every upgrade, a lab hub"
                    + " charging a sampler, and mobs of classes I, II, III and V and an armor stand to scan.";
            case RESEARCH -> "A small lab owned by the player who built it: a hub, a tube, a cow vat and an experiment"
                    + " bench. Open the bench for the Research tab. Research is off by default; set research.mode to tree to gate things.";
            case MINERALS -> "A small lab on advanced medium owned by the player who built it: mineral vats with"
                    + " phosphorite, cinderite, void salt and a crystal seed, and an experiment bench. Without the"
                    + " Minerals tab's Containment II and III the cinderite and void salt vats wait for research; the"
                    + " others earn Minerals points and count towards the tab's rows.";
            case CROPS -> "A lab on enriched medium owned by the player who built it: a soil rack of two shelf rows,"
                    + " two layers each, with an aisle between them, a wheat zone and an oak zone on the lower"
                    + " shelves, carrots, nether wart and a birch sapling on the upper ones, a chest with a zone tool"
                    + " bound to the rack, and an experiment bench. The wart waits for the Crops tab's Containment II;"
                    + " the other plots earn Crops points and count towards the tab's rows.";
            case ANIMALS -> "A lab on advanced medium with a stall row: two rows of five stalls across an aisle and a"
                    + " controller at the row's end, holding a cow, a red sheep, a chicken and a horse in the front row"
                    + " and a white sheep, a pig, a goat and a mooshroom in the back row, an empty stall at each end,"
                    + " and the five tool cards in the controller, owned by the player who built it, and an experiment"
                    + " bench. Clients draw each animal live, idling in its stall. The stalls earn Animals points and"
                    + " count towards the tab's rows; tool cards the tab has not unlocked stay locked.";
            case BREEDING ->
                "A lab on basic medium owned by the player who built it: a Gene Bridge with gel between two"
                        + " phosphorite vats of different values and traits, which pause while it breeds one offspring into"
                        + " its output slot (an empty hand takes it out), a second bridge between a phosphorite and a"
                        + " cinderite vat that refuses them, and a chest with a gel bucket and a gel canister (sneak-use"
                        + " puts the canister into a bridge's canister slot).";
            case BRIDGE_CELL -> "A lab on basic medium owned by the player who built it, with Gene Bridge cells: a"
                    + " stall row with two cows and a cell between them, a second cell at the row's end that waits for"
                    + " a plot on its other side, and a soil rack with two wheat trays and a cell between them. Each"
                    + " cell holds gel and breeds its two plots on the lab's MU, which pauses them while it runs; its"
                    + " offspring waits in its output slot (an empty hand takes it out).";
            case BOOSTERS -> "Creeper vats without a catalyst, with catalyst I (a quarter of the discs) and with"
                    + " catalyst III (every disc), a creeper vat with a desert climate card (vanilla mob loot has no"
                    + " biome conditions, so it opens nothing there), and a chest of blank and recorded climate cards"
                    + " and catalysts. Use a blank card to record the biome you stand in.";
        };
    }

    private String key(String path) {
        return "showcase." + MaxtechFarms.MOD_ID + "." + id() + "." + path;
    }
}

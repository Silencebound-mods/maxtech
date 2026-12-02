package dev.silencebound.maxtech.storage.dev;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * One pad of the showcase, each showing one idea. The English texts live here so the language provider and the builder
 * share them; the three sign hints are short enough to fit a sign. The stations of an optional mod's group (the
 * {@code mekanism_*} ones) are offered only while that mod is loaded ({@link #group()}).
 */
public enum ShowcaseStation {
    CORE, ACCESS, CHESTS, PRIORITY, PORTS, P2P, DISPLAY, WORLD, CABLES, CHANNELS, HUBS, CONTROLLERS, SUBNET, ANTENNAS, BRIDGES, MACHINES, ENERGY, CPUS, CRAFTING, KEEPER, CARD, TOOLS, LOGIC, SCRIPT, PROGRESS, CREATE, BUILDERS, MEKANISM_CELLS, MEKANISM_SEPARATOR, MEKANISM_BUS, MEKANISM_TERMINAL, MEKANISM_CRAFTING, MEKANISM_DISPLAY, MEKANISM_RADIOACTIVE, MEKANISM_ORE, MEKANISM_FUEL, MEKANISM_UNIVERSAL;

    /**
     * The mod whose group the station belongs to ({@code mekanism}), or empty for the main showcase. A group's stations
     * build and list only with their mod loaded, and the full showcase leaves them out.
     */
    public Optional<String> group() {
        return name().startsWith("MEKANISM_") ? Optional.of(ShowcaseMods.MEKANISM) : Optional.empty();
    }

    /** Whether the command offers the station: a main one always, a group's only with its mod loaded. */
    public boolean available() {
        return group().map(ShowcaseMods::loaded).orElse(true);
    }

    /** The stations of the main showcase (no group), in order. */
    public static List<ShowcaseStation> main() {
        return inGroup(Optional.empty());
    }

    /** The stations of {@code mod}'s group, in order. */
    public static List<ShowcaseStation> group(String mod) {
        return inGroup(Optional.of(mod));
    }

    private static List<ShowcaseStation> inGroup(Optional<String> group) {
        List<ShowcaseStation> out = new ArrayList<>();
        for (ShowcaseStation station : values()) {
            if (station.group().equals(group)) {
                out.add(station);
            }
        }
        return out;
    }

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

    /**
     * Whether the station has a Storage network with a controller to check; the machines station has generators
     * instead.
     */
    public boolean networked() {
        return this != MACHINES;
    }

    /** The English name, as the step wall shows it. */
    public String english() {
        return switch (this) {
            case CORE -> "Core network";
            case ACCESS -> "Terminals";
            case CHESTS -> "Chests";
            case PRIORITY -> "Priority";
            case PORTS -> "Ports, interface";
            case P2P -> "P2P";
            case DISPLAY -> "Display, condition";
            case WORLD -> "World devices";
            case CABLES -> "Cables";
            case CHANNELS -> "Channels";
            case HUBS -> "Hubs";
            case CONTROLLERS -> "Controllers";
            case SUBNET -> "Subnet";
            case ANTENNAS -> "Antennas, wireless";
            case BRIDGES -> "AE2 and RS bridges";
            case MACHINES -> "Machines";
            case ENERGY -> "Energy";
            case CPUS -> "CPU clusters";
            case CRAFTING -> "Autocrafting";
            case KEEPER -> "Stock keeper";
            case CARD -> "Crafting card";
            case TOOLS -> "Tools";
            case LOGIC -> "Logic";
            case SCRIPT -> "Layout script";
            case PROGRESS -> "Crafting progress";
            case CREATE -> "Create stock link";
            case BUILDERS -> "Building tools";
            case MEKANISM_CELLS -> "Chemical cells";
            case MEKANISM_SEPARATOR -> "Electrolytic separator";
            case MEKANISM_BUS -> "Storage bus on a tank";
            case MEKANISM_TERMINAL -> "Chemicals in terminals";
            case MEKANISM_CRAFTING -> "Chemical autocrafting";
            case MEKANISM_DISPLAY -> "Chemical display, logic";
            case MEKANISM_RADIOACTIVE -> "Radioactive refusal";
            case MEKANISM_ORE -> "Ore processing";
            case MEKANISM_FUEL -> "Reactor fuel";
            case MEKANISM_UNIVERSAL -> "Universal cell";
        };
    }

    /** The sign's three hint lines. */
    List<String> hints() {
        return switch (this) {
            case CORE -> List.of("Open the terminal", "Drives: 4 cell tiers", "Fluid cell: 2nd drive");
            case ACCESS -> List.of("Two terminals", "side by side;", "labels name them");
            case CHESTS -> List.of("Network chest and", "storage chest:", "put dirt in each");
            case PRIORITY -> List.of("Hopper > port > net", "Highest priority", "with room fills first");
            case PORTS -> List.of("Block port, port", "part, interface:", "chests in front");
            case P2P -> List.of("Hopper feeds the", "input; logs come", "out at the output");
            case DISPLAY -> List.of("Wall graphs cobble", "Lamp lights over", "64 cobblestone");
            case WORLD -> List.of("Placer places,", "breaker breaks,", "collector collects");
            case CABLES -> List.of("Rows: plain covered", "smart fiber", "Tiers 1-4 left>right");
            case CHANNELS -> List.of("Tier-1 cable: 8", "channels; the last", "two terminals wait");
            case HUBS -> List.of("Hubs of tier 3, 2,", "1: 64, 32 and 16", "channels each");
            case CONTROLLERS -> List.of("Front: two", "controllers;", "back: none");
            case SUBNET -> List.of("Subnet controller", "merges with the", "main network");
            case ANTENNAS -> List.of("Antennas paired;", "chest: wireless", "terminal");
            case BRIDGES -> List.of("AE2 grid: west", "RS network: east", "Both in the terminal");
            case MACHINES -> List.of("Each generator", "burns coal and", "feeds its machine");
            case ENERGY -> List.of("Generator feeds", "controller, then", "the cells");
            case CPUS -> List.of("CPU tiers 1 to 3", "open each core", "to see its parts");
            case CRAFTING -> List.of("Request sticks in", "the terminal; the", "CPU runs the job");
            case KEEPER -> List.of("Stock keeper keeps", "32 sticks; watch", "it craft them");
            case CARD -> List.of("Export port with", "a crafting card", "smelts iron ingots");
            case TOOLS -> List.of("Chests: every tool", "Uplink, belt, tablet", "bound to this net");
            case LOGIC -> List.of("Edit the 8 graphs", "Levers and button", "drive them");
            case SCRIPT -> List.of("One wall, one script:", "every widget; edit", "it on the screen");
            case PROGRESS -> List.of("A job lacks 3 raw", "iron; the walls show", "blockers and steps");
            case CREATE -> List.of("Packager reads the", "stock link; ticker", "orders from the net");
            case BUILDERS -> List.of("Uplink, gadget and", "wand in the chest;", "builds pull the net");
            case MEKANISM_CELLS -> List.of("Chemical cells of", "four tiers; fill a", "tank in the terminal");
            case MEKANISM_SEPARATOR -> List.of("Export port: water", "in; import ports", "pull the two gases");
            case MEKANISM_BUS -> List.of("Port in storage", "mode mounts the", "chemical tank");
            case MEKANISM_TERMINAL -> List.of("Types tab: tick", "Chemicals; tanks", "fill and empty");
            case MEKANISM_CRAFTING -> List.of("Interface feeds the", "infuser: hydrogen", "and chlorine");
            case MEKANISM_DISPLAY -> List.of("Wall graphs", "hydrogen; lamp lit", "over 10,000 mB");
            case MEKANISM_RADIOACTIVE -> List.of("Cells refuse", "radioactive", "chemicals");
            case MEKANISM_ORE -> List.of("Raw iron and oxygen", "to clumps, dirty", "dust, then dust");
            case MEKANISM_FUEL -> List.of("Centrifuge makes", "fuel; the tank is", "kept at 4,000 mB");
            case MEKANISM_UNIVERSAL -> List.of("One universal cell", "holds items, fluids", "and chemicals");
        };
    }

    String summary() {
        return switch (this) {
            case CORE -> "A controller of two blocks with upgrade cards, two drives (item cells of four tiers, a fluid"
                    + " cell), a terminal and a security module.";
            case ACCESS -> "A terminal and a crafting terminal on one network with a drive.";
            case CHESTS -> "A network chest, which puts what is dropped into it in the network, and a storage chest,"
                    + " which keeps its own items, with a drive and a terminal.";
            case PRIORITY -> "An import port fed by a hopper and a chest, a drive at priority 2147483647, a bulk drive"
                    + " at 0 and a drive at -100: new items go to the highest priority with room, and at equal priority"
                    + " a type already stored goes where it is first.";
            case PORTS -> "A block port and a port part importing from chests, and an interface stocking cobblestone,"
                    + " with a drive.";
            case P2P -> "An item P2P pair: a hopper under a chest feeds the input, the output fills the chest in front"
                    + " of it.";
            case DISPLAY -> "A display wall graphing cobblestone and a condition switch that lights a lamp over 64"
                    + " cobblestone, with a drive.";
            case WORLD -> "A placer putting cobblestone down, a breaker breaking stone and a collector taking the"
                    + " drops, with a drive.";
            case CABLES -> "Every cable look in tiers 1 to 4, a red cable and a cable under a stone brick facade.";
            case CHANNELS -> "A tier-1 cable (8 channels) with ten terminals on it, so the two placed last are offline"
                    + " and name the full cable.";
            case HUBS -> "Hubs of tiers 3, 2 and 1 (64, 32 and 16 channels) nested on one branch, each with three"
                    + " terminals around it.";
            case CONTROLLERS -> "A second controller in the same network on standby, which takes over when the first"
                    + " is broken; and a network without a controller, which holds 8 channels in all.";
            case SUBNET -> "A subnet controller in merged mode at the end of the main network's cable, with its own"
                    + " drive and terminal.";
            case ANTENNAS -> "Wireless access and antenna mounts, a paired antenna pair with a terminal on the far end,"
                    + " and a bound, charged wireless terminal in a chest.";
            case BRIDGES -> "A Storage network with a bridge to a powered AE2 grid (west) and one to a Refined Storage"
                    + " network (east), each stocked with items of its own, so each side lists the other's items. A"
                    + " mod that is not loaded gets a sign naming its dev-run flag (-PwithAe2=true, -PwithRs=true).";
            case MACHINES -> "A lithograph, a fabricator and an assembler, each with its own fuel generator beside it,"
                    + " a full buffer and inputs for one recipe.";
            case ENERGY -> "A network run on MU from a fuel generator alone, no creative source: the generator uses no"
                    + " channel (nor do the cells) and fills the controller's buffer first, then energy cells of tiers"
                    + " 1 to 3 take what is left. A chest holds a signal probe and a network analyzer for the readouts."
                    + " Another mod's FE block next to a cell would feed the network at Lib's FE rate.";
            case CPUS -> "CPU clusters of tiers 1 to 3, the second with a cache, each with storage and a lane.";
            case CRAFTING -> "A terminal, a CPU, a Crafter and a Recipe Library whose book holds planks to sticks:"
                    + " request sticks from planks.";
            case KEEPER -> "A stock keeper keeping 32 sticks, crafted by a Crafter from the Recipe Book.";
            case CARD -> "An export port with a crafting card that smelts iron ingots into its chest, through an"
                    + " interface on a furnace whose detected recipe is in the Recipe Book.";
            case TOOLS -> "Chests with every Storage tool (bound and charged where that matters), bulk drive and void"
                    + " items; a bulk drive on the network.";
            case LOGIC -> "Logic Controller with eight ready graphs: one per action, one on a sensor crossing and one"
                    + " with a counter and latch. Labelled ports, drive and condition switches in logic mode, a sensor"
                    + " block on a chest, a sensor part on a lever and a display wall showing logic notices. The lever"
                    + " on the controller turns the intake port on and sets the drive's priority, the button on the"
                    + " outbox port moves 16 cobblestone out, three flips of the lever above the cable light the latch"
                    + " lamp, and sticks are crafted whenever fewer than 16 are stored.";
            case SCRIPT -> "A display wall running a layout script with every widget (rows, columns, text, ticker, big"
                    + " number, eta, sparkline, histogram, progress, bar, light, gauge, ring, stacked, icon, grid and"
                    + " table) on cobblestone and iron that two port loops keep moving, with a drive.";
            case PROGRESS ->
                "An autocraft job for 8 iron ingots with only 5 raw iron in the network, smelted through an"
                        + " interface and a furnace with its recipe in the Recipe Book: one display wall shows the blockers view, one the step list.";
            case CREATE -> "Needs Create (-PwithCreate=true). A network stock link with a Create packager facing it, a"
                    + " Create stock link on the packager and a stock ticker on the same logistics network: the"
                    + " ticker lists and orders the Storage network's items. Without Create, a sign names the flag.";
            case BUILDERS -> "Needs Building Gadgets and/or Construction Wands (-PwithBuildingGadgets=true,"
                    + " -PwithConstructionWand=true). A chest with a bound pocket uplink and the tools; signs explain"
                    + " that building takes blocks from the network through the uplink. A mod that is not loaded gets"
                    + " a sign naming its flag.";
            case MEKANISM_CELLS -> "Needs Mekanism (-PwithMekanism=true). Chemical cells of four tiers in one drive, an"
                    + " item, a fluid and a chemical cell in another, a terminal listing six chemicals and a chest of"
                    + " empty chemical tanks to fill from it.";
            case MEKANISM_SEPARATOR -> "Needs Mekanism. An electrolytic separator run from the network: an export"
                    + " port feeds it water from a fluid cell, two import ports pull the hydrogen and the oxygen into"
                    + " chemical cells. A creative energy cube powers it.";
            case MEKANISM_BUS -> "Needs Mekanism. A port in storage mode on a chemical tank of ethene: the network"
                    + " lists the tank's ethene and takes from it directly.";
            case MEKANISM_TERMINAL -> "Needs Mekanism. A terminal on a network of chemicals:"
                    + " the types tab filters them, a click with an empty tank fills it, a full brine tank empties"
                    + " into the network.";
            case MEKANISM_CRAFTING -> "Needs Mekanism. An interface feeding a chemical infuser hydrogen and"
                    + " chlorine for hydrogen chloride, its recipe in the Recipe Book and a CPU; a job for 500 mB starts once the network is"
                    + " up.";
            case MEKANISM_DISPLAY -> "Needs Mekanism. A display wall graphing hydrogen and a Logic Controller whose"
                    + " graph lights a lamp over 10,000 mB of hydrogen (out again under 8,000 mB).";
            case MEKANISM_RADIOACTIVE ->
                "Needs Mekanism. Two import ports, one on a chemical tank of hydrogen, one on a"
                        + " radioactive waste barrel: the hydrogen goes into the chemical and universal cells, the nuclear"
                        + " waste stays in its barrel, as cells refuse radioactive chemicals; a sign says why.";
            case MEKANISM_ORE -> "Needs Mekanism. Ore processing run by ports: raw iron and oxygen into a"
                    + " purification chamber, its clumps into a crusher, the dirty dust into an enrichment chamber, the"
                    + " iron dust back into the network.";
            case MEKANISM_FUEL -> "Needs Mekanism. An isotopic centrifuge turns uranium hexafluoride from the"
                    + " network into fissile fuel, and an export port keeps a tank standing in for a fission reactor at"
                    + " 4,000 mB (the reactor is in Mekanism Generators, not in the dev runs).";
            case MEKANISM_UNIVERSAL -> "Needs Mekanism. One universal cell in a drive holding items, fluids and"
                    + " chemicals at once, with a terminal and a chest of a bucket and a full oxygen tank.";
        };
    }

    private String key(String path) {
        return "showcase." + MaxtechStorage.MOD_ID + "." + id() + "." + path;
    }
}

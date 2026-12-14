package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.neoforge.material.MaterialIngredient;
import dev.silencebound.maxtech.farms.rack.PlotLamp;
import dev.silencebound.maxtech.farms.rack.RackBoxes;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.specimen.Animals;
import dev.silencebound.maxtech.farms.stall.StallBlock;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.stall.StallLook;
import dev.silencebound.maxtech.farms.stall.StallSize;
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlock;
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallRowMenu;
import dev.silencebound.maxtech.farms.stall.StallStatus;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.core.Direction;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.data.tags.IntrinsicHolderTagsProvider.IntrinsicTagAppender;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.client.model.generators.BlockModelBuilder;
import net.neoforged.neoforge.client.model.generators.BlockStateProvider;
import net.neoforged.neoforge.client.model.generators.ConfiguredModel;
import net.neoforged.neoforge.client.model.generators.ModelBuilder;
import net.neoforged.neoforge.client.model.generators.MultiPartBlockStateBuilder;
import net.neoforged.neoforge.common.Tags;

/**
 * The stall row's data (FM6 item 3a): models (item 3b), names and status lines, tags (the containers the row fills, the
 * animals' medium tiers) and placeholder recipes.
 */
public final class StallData {
    private StallData() {
    }

    static void translations(BiConsumer<String, String> add) {
        add.accept("block.maxtech_farms.stall", "Stall");
        add.accept("block.maxtech_farms.big_stall", "Big Stall");
        add.accept(StallBlock.NEEDS_BIG_KEY, "This animal needs a big stall");
        add.accept(StallBlock.TOO_BIG_KEY, "This animal is too big for any stall");
        add.accept("block.maxtech_farms.stall_row_controller", "Stall Row Controller");
        add.accept(StallBlock.REFUSED_KEY, "The stall takes animal specimens only");
        add.accept(StallRowControllerBlockEntity.ZONE_NAME_KEY, "Zone");
        for (StallStatus status : StallStatus.values()) {
            add.accept(status.translationKey(), switch (status) {
                case EMPTY -> "No animal";
                case NO_ROW -> "Not part of a formed stall row";
                case UNKNOWN_ANIMAL -> "This animal is not in the game";
                case NEEDS_BIG_STALL -> "This animal needs a big stall";
                case TOO_BIG -> "This animal is too big for any stall";
                case NO_LAB -> "Not connected to a lab hub";
                case LAB_FULL -> "Lab full: over the server's stall limit";
                case NEEDS_RESEARCH -> "Needs research for this animal's medium";
                case NO_MEDIUM -> "No medium in the hub";
                case RUNNING_DRY -> "Running dry (Hardy)";
                case NEEDS_ENRICHED -> "Needs enriched medium or better";
                case NEEDS_ADVANCED -> "Needs advanced medium";
                case TANK_FULL -> "Paused: the row's tanks are full";
                case BREEDING -> "Paused: a Gene Bridge breeds from it";
                case PAUSED -> "Paused: hub output full";
                case RUNNING -> "Running";
            });
        }
        for (RackScan.Result result : RackScan.Result.values()) {
            add.accept("gui.maxtech_farms.stall_row.status." + result.name().toLowerCase(Locale.ROOT), switch (result) {
                case FORMED -> "Stall row: %s stalls on %s layers";
                case NOT_LOADED -> "Part of the row is not loaded";
                case TWO_CONTROLLERS -> "More than one controller in this row";
                case TOO_MANY_PLOTS -> "Too many stalls for one row";
                case NO_TRAYS -> "No stall joined to this controller";
                case MISALIGNED -> "Stall layers must be two blocks apart";
                case TOO_MANY_LAYERS -> "Too many stall layers for one row";
            });
        }
        add.accept(StallRowMenu.TITLE_KEY, "Stall Row");
        add.accept(StallRowMenu.SCREEN_KEY + "tab.overview", "Overview");
        add.accept(StallRowMenu.SCREEN_KEY + "tab.zones", "Zones");
        add.accept(StallRowMenu.SCREEN_KEY + "tab.plot", "Stall");
        add.accept(StallRowMenu.SCREEN_KEY + "tab.row", "Row");
        add.accept(StallRowMenu.SCREEN_KEY + "tab.machine", "Stall row");
        add.accept(StallRowMenu.SCREEN_KEY + "machine.header", "Row");
        add.accept(StallRowMenu.SCREEN_KEY + "machine.rate", "Rate");
        add.accept(StallRowMenu.SCREEN_KEY + "machine.rate.hint",
                "The rate of stalls in no zone and with no rate of their own.");
        add.accept(StallRowMenu.SCREEN_KEY + "rate_locked", "This pack fixes the rate at %s.");
        add.accept(StallRowMenu.SCREEN_KEY + "overview.plots", "Stalls: %s");
        add.accept(StallRowMenu.SCREEN_KEY + "overview.layers", "Layers");
        add.accept(StallRowMenu.SCREEN_KEY + "overview.problems", "Needs a look: %s");
        add.accept(StallRowMenu.SCREEN_KEY + "overview.fine", "Every animal is running.");
        add.accept(StallRowMenu.SCREEN_KEY + "go", "Go");
        add.accept(StallRowMenu.SCREEN_KEY + "layer", "Layer %s of %s");
        add.accept(StallRowMenu.SCREEN_KEY + "layer.short", "L%s");
        add.accept(StallRowMenu.SCREEN_KEY + "zone.header", "Zones %s/%s");
        add.accept(StallRowMenu.SCREEN_KEY + "zone.none", "No zone");
        add.accept(StallRowMenu.SCREEN_KEY + "zone.new", "New");
        add.accept(StallRowMenu.SCREEN_KEY + "zone.new.hint", "Makes a zone and puts the selected stalls in it.");
        add.accept(StallRowMenu.SCREEN_KEY + "zone.delete", "Delete");
        add.accept(StallRowMenu.SCREEN_KEY + "zone.name", "Zone name");
        add.accept(StallRowMenu.SCREEN_KEY + "zone.name.hint", "Zone name");
        add.accept(StallRowMenu.SCREEN_KEY + "zone.rate", "Rate: %s");
        add.accept(StallRowMenu.SCREEN_KEY + "zone.specimen.hint",
                "Click with an animal specimen to set what this zone keeps; click empty-handed to take it out.");
        add.accept(StallRowMenu.SCREEN_KEY + "mode.paint", "Paint");
        add.accept(StallRowMenu.SCREEN_KEY + "mode.paint.hint",
                "Drag over stalls to put them in the chosen zone; right-drag takes them out of any.");
        add.accept(StallRowMenu.SCREEN_KEY + "mode.select", "Select");
        add.accept(StallRowMenu.SCREEN_KEY + "mode.select.hint",
                "Drag a box over stalls to select them; hold Shift to add.");
        add.accept(StallRowMenu.SCREEN_KEY + "select.layer", "Layer");
        add.accept(StallRowMenu.SCREEN_KEY + "select.layer.hint", "Selects every stall of this layer.");
        add.accept(StallRowMenu.SCREEN_KEY + "bulk.selected", "%s selected");
        add.accept(StallRowMenu.SCREEN_KEY + "bulk.zone", "To zone");
        add.accept(StallRowMenu.SCREEN_KEY + "bulk.zone.hint",
                "Puts the selected stalls in the chosen zone, or in none.");
        add.accept(StallRowMenu.SCREEN_KEY + "bulk.rate.hint",
                "The rate Set gives the selected stalls; click to change, right-click to go back.");
        add.accept(StallRowMenu.SCREEN_KEY + "bulk.set", "Set");
        add.accept(StallRowMenu.SCREEN_KEY + "bulk.set.hint",
                "Gives the selected stalls this rate of their own, an exception to their zone.");
        add.accept(StallRowMenu.SCREEN_KEY + "bulk.clear", "Clear");
        add.accept(StallRowMenu.SCREEN_KEY + "bulk.clear.hint",
                "Takes back the selected stalls' own rates and specimens.");
        add.accept(StallRowMenu.SCREEN_KEY + "bulk.deselect", "Deselect all");
        add.accept(StallRowMenu.SCREEN_KEY + "plot.where", "L%s x%s z%s");
        add.accept(StallRowMenu.SCREEN_KEY + "plot.none", "Pick a stall on the map or in the overview.");
        add.accept(StallRowMenu.SCREEN_KEY + "plot.no_plant", "No animal");
        add.accept(StallRowMenu.SCREEN_KEY + "plot.zone", "Zone: %s");
        add.accept(StallRowMenu.SCREEN_KEY + "plot.exception", "Has its own specimen or rate");
        add.accept(StallRowMenu.SCREEN_KEY + "plot.own_specimen", "Own specimen");
        add.accept(StallRowMenu.SCREEN_KEY + "plot.exception.hint", "Click with a specimen: it wins over the zone's.");
        add.accept(StallRowMenu.SCREEN_KEY + "plot.specimen.hint",
                "Click with an animal specimen to give this stall its own; click empty-handed to take it out.");
        add.accept(StallRowMenu.SCREEN_KEY + "plot.rate", "Own rate: %s");
        add.accept(StallRowMenu.SCREEN_KEY + "plot.rate.off", "Zone's");
        add.accept(StallRowMenu.SCREEN_KEY + "plot.rate.hint",
                "A rate for this stall alone, an exception to its zone.");
        add.accept(StallRowMenu.SCREEN_KEY + "plot.clear", "Clear exceptions");
        add.accept(StallRowMenu.SCREEN_KEY + "plot.clear.hint", "Takes back this stall's own rate and specimen.");
        add.accept(StallRowMenu.SCREEN_KEY + "plot.map", "Show on map");
        add.accept(StallRowMenu.SCREEN_KEY + "row.cards", "Tool cards");
        add.accept(StallRowMenu.SCREEN_KEY + "row.cards.hint", "One of each kind; they never wear out.");
        add.accept(StallRowMenu.SCREEN_KEY + "row.empties", "Empty containers");
        add.accept(StallRowMenu.SCREEN_KEY + "row.empties.hint", "Buckets, bottles and bowls the row fills.");
        add.accept(StallRowMenu.SCREEN_KEY + "row.tanks", "Tanks");
        add.accept(StallRowMenu.SCREEN_KEY + "row.overflow", "%s mB waiting for room");
        add.accept(StallRowMenu.SCREEN_KEY + "row.card.locked", "Not researched yet: this card makes nothing.");
        add.accept("message.maxtech_farms.sampler.no_husbandry_upgrade",
                "Animals need the husbandry upgrade: they go in stalls");
    }

    /**
     * The stall row's look (mockup E5, FM6 item 3b), in the mineral vat's casing with mint accents. A stall is one
     * block wide, two long and two tall (FM6 item 3e, slim): the lower half a thin hay floor, a half wall on three
     * sides, a feed trough at the back, four 1 pixel posts and a half gate towards its facing, the aisle, with a lamp
     * strip on the gate's rail in the stall's state (emissive: mint running, grey idle, amber full); a hay bedding
     * under the animal's feet; the roof half a casing panel over the posts with a frame rim on the aisle side and a
     * mint light under it. Neighbouring stalls' walls and panels meet at the block's edge, so a row reads as one
     * stable. The controller is a casing block with a hay feed band and a lamp strip on each side. All casing is in the
     * solid layer.
     */
    static void blockModels(BlockStateProvider states) {
        Map<String, BlockModelBuilder> cells = new HashMap<>();
        for (StallSize size : StallSize.values()) {
            StallBlock block = size == StallSize.BIG ? StallContent.BIG_STALL.get() : StallContent.STALL.get();
            states.getVariantBuilder(block).forAllStates(state -> {
                Direction facing = state.getValue(StallBlock.FACING);
                int depth = StallBlock.depth(state);
                int level = StallBlock.level(state);
                Along along = Along.of(depth, size.length());
                Up up = Up.of(level, size.height());
                Lat lat = Lat.of(StallBlock.side(state), size.width());
                PlotLamp lamp = depth == 0 && level == 0 && lat != Lat.SIDE1
                        ? state.getValue(StallBlock.LAMP)
                        : PlotLamp.OFF;
                BlockModelBuilder model = cells.computeIfAbsent(cellName(along, up, lat, lamp), name -> {
                    BlockModelBuilder built = part(states, name);
                    cell(built, along, up, lat, 0, 0, 0);
                    if (lamp != PlotLamp.OFF) {
                        floorLamp(built, lamp, 0, 0);
                    }
                    return built;
                });
                return ConfiguredModel.builder().modelFile(model).rotationY(((int) facing.toYRot() + 180) % 360)
                        .build();
            });
            // The item: a lone stall as placed, its middle at the model's middle (the display transforms turn about
            // it); the elements stay inside the -16 to 32 pixels a model may use.
            BlockModelBuilder item = part(states, size == StallSize.BIG ? "big_stall" : "stall");
            float shiftZ = size.length() * 8F - 8F;
            float shiftY = size.height() == 3 ? 16F : 0F;
            for (int side = 0; side < size.width(); side++) {
                // The second column is at -x of the unturned stall: the model is shifted by half the stall's width.
                float dx = 8F * size.width() - 8F - 16F * side;
                for (int depth = 0; depth < size.length(); depth++) {
                    for (int level = 0; level < size.height(); level++) {
                        cell(item, Along.of(depth, size.length()), Up.of(level, size.height()),
                                Lat.of(side, size.width()), dx, level * 16F - shiftY, depth * 16F - shiftZ);
                    }
                }
            }
            if (size == StallSize.NORMAL) {
                // The big item fills the model range to the pixel; its lamp strip would leave it.
                floorLamp(item, PlotLamp.IDLE, -shiftY, -shiftZ);
            }
            itemDisplay(item, size == StallSize.BIG);
            states.simpleBlockItem(size == StallSize.BIG ? StallContent.BIG_STALL.get() : StallContent.STALL.get(),
                    item);
        }

        BlockModelBuilder controller = part(states, "stall_row_controller");
        controller.texture("top", states.modLoc("block/mineral_vat_top"));
        controller.element().from(0, 0, 0).to(16, 16, 16)
                .allFaces((face, builder) -> builder.texture(face == Direction.UP ? "#top" : "#casing")).end();
        // The feed band stands out a quarter pixel, as the lamps do.
        float relief = (float) RackBoxes.LAMP_RELIEF;
        ModelBuilder<BlockModelBuilder>.ElementBuilder band = controller.element().from(-relief, 9, -relief)
                .to(16 + relief, 12, 16 + relief);
        for (Direction side : SIDES) {
            band.face(side).texture("#hay").end();
        }
        band.end();
        MultiPartBlockStateBuilder controllerStates = states.getMultipartBuilder(StallContent.CONTROLLER.get());
        controllerStates.part().modelFile(controller).addModel().end();
        for (PlotLamp lamp : PlotLamp.values()) {
            if (lamp != PlotLamp.OFF) {
                BlockModelBuilder strips = part(states, "stall_row_controller_lamp_" + lamp.getSerializedName());
                for (Direction side : SIDES) {
                    lampStrip(strips, side, 4, 3, 5, lamp, 0);
                }
                controllerStates.part().modelFile(strips).addModel().condition(StallRowControllerBlock.LAMP, lamp)
                        .end();
            }
        }
        states.simpleBlockItem(StallContent.CONTROLLER.get(), controller);
    }

    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final float POST = StallLook.WALL;

    /** A block's place along the stall: the front with the gate, the back with the back wall, the blocks between. */
    private enum Along {
        FRONT, MID, BACK;

        static Along of(int depth, int length) {
            return depth == 0 ? FRONT : depth == length - 1 ? BACK : MID;
        }
    }

    /** A block's height in the stall: the floor, the air between, the roof. */
    private enum Up {
        LOWER, MID, ROOF;

        static Up of(int level, int height) {
            return level == 0 ? LOWER : level == height - 1 ? ROOF : MID;
        }
    }

    /** A block's place across the stall: alone, or one of the two columns of a wide stall. */
    private enum Lat {
        SINGLE, SIDE0, SIDE1;

        static Lat of(int side, int width) {
            return width == 1 ? SINGLE : side == 0 ? SIDE0 : SIDE1;
        }
    }

    /**
     * The model of a block: the names of the first stall's are kept; a lamp shows only on the stall's own block. The
     * open block between the floor and the roof has no part and no column.
     */
    private static String cellName(Along along, Up up, Lat lat, PlotLamp lamp) {
        String column = lat == Lat.SINGLE || (along == Along.MID && up == Up.MID)
                ? ""
                : "_" + lat.name().toLowerCase(Locale.ROOT);
        String lit = lamp == PlotLamp.OFF ? "" : "_" + lamp.getSerializedName();
        if (along == Along.FRONT && up != Up.MID) {
            return (up == Up.LOWER ? "stall_lower" : "stall_roof") + lit + column;
        }
        if (along == Along.BACK && up != Up.MID) {
            return (up == Up.LOWER ? "stall_back_lower" : "stall_back_roof") + column;
        }
        return "stall_" + along.name().toLowerCase(Locale.ROOT) + "_" + up.name().toLowerCase(Locale.ROOT) + column;
    }

    /**
     * One block of a stall, open to the north (mockups S2, S3 and R3), {@code dy} higher and {@code dz} further along.
     * At the floor: a thin hay floor and bedding, two half walls, the half gate with its rail at the front, the back
     * wall and a trough at the back. Above it: slim posts at the front and the back. At the top the posts end under a
     * casing panel with a mint light under it, a frame rim on the open side at the front.
     */
    private static void cell(BlockModelBuilder model, Along along, Up up, Lat lat, float dx, float dy, float dz) {
        float f = StallLook.FLOOR;
        float wall = StallLook.WALL;
        float postTop = up == Up.ROOF ? StallLook.ROOF_BOTTOM : 16;
        // A wide stall has walls and posts on its outer edges only: its columns' inner edges are open to each other.
        boolean outerLow = lat != Lat.SIDE0;
        boolean outerHigh = lat != Lat.SIDE1;
        float inLow = outerLow ? wall : 0;
        float inHigh = outerHigh ? 16 - wall : 16;
        if (up == Up.LOWER) {
            float wallFrom = along == Along.FRONT ? wall : 0;
            float wallTo = along == Along.BACK ? 16 - wall : 16;
            box(model, dx, dy, dz, 0, 0, 0, 16, f, 16, "#casing", "#hay");
            if (along == Along.BACK) {
                box(model, dx, dy, dz, inLow, f, 16 - wall, inHigh, StallLook.WALL_TOP, 16, "#casing", "#casing");
            }
            if (outerLow) {
                box(model, dx, dy, dz, 0, f, wallFrom, wall, StallLook.WALL_TOP, wallTo, "#casing", "#casing");
            }
            if (outerHigh) {
                box(model, dx, dy, dz, 16 - wall, f, wallFrom, 16, StallLook.WALL_TOP, wallTo, "#casing", "#casing");
            }
        }
        if (up != Up.LOWER || along != Along.MID) {
            posts(model, dx, dy, dz, along, outerLow, outerHigh, up == Up.LOWER ? f : 0, postTop);
        }
        switch (up) {
            case LOWER -> {
                box(model, dx, dy, dz, inLow, f, along == Along.FRONT ? 2 : 0, inHigh, f + StallLook.BEDDING,
                        along == Along.BACK ? 15 : 16, "#hay", "#hay");
                if (along == Along.FRONT) {
                    box(model, dx, dy, dz, inLow, f + 1, 0, inHigh, StallLook.GATE_PANEL_TOP, StallLook.GATE_DEPTH,
                            "#casing", "#casing");
                    box(model, dx, dy, dz, inLow, StallLook.GATE_PANEL_TOP, 0, inHigh, StallLook.GATE_TOP,
                            StallLook.GATE_RAIL_DEPTH, "#frame", "#frame");
                } else if (along == Along.BACK) {
                    // The trough starts on the bedding, not inside it: its bottom and back would lie on the bedding's.
                    box(model, dx, dy, dz, 3, StallLook.FEET, 11, 13, f + 4, 15, "#casing", "#casing");
                    box(model, dx, dy, dz, 4, f + 3, 12, 12, f + 4.2F, 14, "#hay", "#hay");
                }
            }
            case ROOF -> {
                box(model, dx, dy, dz, 0, StallLook.ROOF_BOTTOM, 0, 16, 16, 16, "#casing", "#casing");
                if (along == Along.FRONT) {
                    box(model, dx, dy, dz, 0, StallLook.ROOF_BOTTOM - StallLook.RIM_DROP, 0, 16, StallLook.ROOF_BOTTOM,
                            StallLook.RIM_DEPTH, "#frame", "#frame");
                }
                light(model, dx, dy, dz);
            }
            default -> {
            }
        }
    }

    /** The posts at the front or the back end of a block's outer edges, none in the blocks between. */
    private static void posts(BlockModelBuilder model, float dx, float dy, float dz, Along along, boolean low,
            boolean high, float from, float to) {
        if (along == Along.MID) {
            return;
        }
        float z = along == Along.FRONT ? 0 : 16 - POST;
        if (low) {
            box(model, dx, dy, dz, 0, from, z, POST, to, z + POST, "#frame", "#frame");
        }
        if (high) {
            box(model, dx, dy, dz, 16 - POST, from, z, 16, to, z + POST, "#frame", "#frame");
        }
    }

    private static void light(BlockModelBuilder model, float dx, float dy, float dz) {
        float bottom = StallLook.ROOF_BOTTOM;
        model.element().from(3 + dx, dy + bottom - 0.5F, dz + 4).to(13 + dx, dy + bottom, dz + 12).shade(false)
                .emissivity(12, 12).face(Direction.DOWN).texture("#light").uvs(3, 4, 13, 12).end().end();
    }

    /** The lamp strip on the gate rail's front (the open side, north). */
    private static void floorLamp(BlockModelBuilder model, PlotLamp lamp, float dy, float dz) {
        lampStrip(model, Direction.NORTH, 3, dy + StallLook.GATE_PANEL_TOP + 0.25F, dy + StallLook.GATE_TOP - 0.25F,
                lamp, dz);
    }

    /** A lamp strip on {@code side}, {@code inset} pixels from its edges, between {@code y0} and {@code y1}. */
    private static void lampStrip(BlockModelBuilder model, Direction side, float inset, float y0, float y1,
            PlotLamp lamp, float dz) {
        float relief = (float) RackBoxes.LAMP_RELIEF;
        float a = inset;
        float b = 16 - inset;
        int glow = lamp == PlotLamp.IDLE ? 6 : 15;
        ModelBuilder<BlockModelBuilder>.ElementBuilder element = switch (side) {
            case NORTH -> model.element().from(a, y0, dz - relief).to(b, y1, dz);
            case SOUTH -> model.element().from(a, y0, dz + 16).to(b, y1, dz + 16 + relief);
            case EAST -> model.element().from(16, y0, dz + a).to(16 + relief, y1, dz + b);
            default -> model.element().from(-relief, y0, dz + a).to(0, y1, dz + b);
        };
        element.shade(false).emissivity(glow, glow);
        for (Direction face : Direction.values()) {
            if (face != side.getOpposite()) {
                var lampFace = element.face(face).texture("#lamp_" + lamp.getSerializedName());
                if (dz != 0) {
                    // A strip moved along the stall would take UVs outside the texture from its position.
                    lampFace.uvs(0, 0, 16, 16);
                }
                lampFace.end();
            }
        }
        element.end();
    }

    /**
     * The stall in the slot, as the soil tray's item shows its two blocks. The big stall is a third as large again each
     * way and its model's middle is the pivot, so it is drawn two thirds as large and not lifted.
     */
    private static void itemDisplay(BlockModelBuilder model, boolean big) {
        float k = big ? 2F / 3F : 1F;
        float lift = big ? 0F : 1F;
        model.transforms().transform(ItemDisplayContext.GUI).rotation(30, 225, 0).translation(0, -3.2F * lift, 0)
                .scale(0.3F * k).end();
        model.transforms().transform(ItemDisplayContext.GROUND).translation(0, 1.6F * lift, 0).scale(0.14F * k).end();
        model.transforms().transform(ItemDisplayContext.FIXED).translation(0, -2.4F * lift, 0).scale(0.22F * k).end();
        model.transforms().transform(ItemDisplayContext.THIRD_PERSON_RIGHT_HAND).rotation(75, 45, 0)
                .translation(0, 1.5F * lift, 0).scale(0.2F * k).end();
        model.transforms().transform(ItemDisplayContext.THIRD_PERSON_LEFT_HAND).rotation(75, 45, 0)
                .translation(0, 1.5F * lift, 0).scale(0.2F * k).end();
        model.transforms().transform(ItemDisplayContext.FIRST_PERSON_RIGHT_HAND).rotation(0, 45, 0)
                .translation(0, -0.5F * lift, 0).scale(0.15F * k).end();
        model.transforms().transform(ItemDisplayContext.FIRST_PERSON_LEFT_HAND).rotation(0, 225, 0)
                .translation(0, -0.5F * lift, 0).scale(0.15F * k).end();
    }

    private static BlockModelBuilder part(BlockStateProvider states, String name) {
        return states.models().getBuilder(name).parent(states.models().getExistingFile(states.mcLoc("block/block")))
                .texture("particle", states.modLoc("block/mineral_vat_casing"))
                .texture("casing", states.modLoc("block/mineral_vat_casing"))
                .texture("frame", states.modLoc("block/rack_frame")).texture("hay", states.modLoc("block/stall_hay"))
                .texture("light", states.modLoc("block/rack_light"))
                .texture("lamp_run", states.modLoc("block/rack_lamp_run"))
                .texture("lamp_idle", states.modLoc("block/rack_lamp_idle"))
                .texture("lamp_full", states.modLoc("block/rack_lamp_full"));
    }

    /**
     * A box with {@code side} textures and {@code up} on its top, {@code dy} pixels higher and {@code dz} further along
     * z, with the UVs it would have in the first block: a box in another block would get UVs outside the texture from
     * its position.
     */
    private static void box(BlockModelBuilder model, float dx, float dy, float dz, float x0, float y0, float z0,
            float x1, float y1, float z1, String side, String up) {
        ModelBuilder<BlockModelBuilder>.ElementBuilder element = model.element().from(x0 + dx, y0 + dy, z0 + dz)
                .to(x1 + dx, y1 + dy, z1 + dz);
        for (Direction face : Direction.values()) {
            float[] uv = switch (face) {
                case NORTH -> new float[]{16 - x1, 16 - y1, 16 - x0, 16 - y0};
                case SOUTH -> new float[]{x0, 16 - y1, x1, 16 - y0};
                case EAST -> new float[]{16 - z1, 16 - y1, 16 - z0, 16 - y0};
                case WEST -> new float[]{z0, 16 - y1, z1, 16 - y0};
                case UP -> new float[]{x0, z0, x1, z1};
                default -> new float[]{x0, 16 - z1, x1, 16 - z0};
            };
            element.face(face).texture(face == Direction.UP ? up : side).uvs(uv[0], uv[1], uv[2], uv[3]).end();
        }
        element.end();
    }

    static void blockTags(Function<TagKey<Block>, IntrinsicTagAppender<Block>> tag) {
        tag.apply(BlockTags.MINEABLE_WITH_PICKAXE).add(StallContent.STALL.get(), StallContent.BIG_STALL.get(),
                StallContent.CONTROLLER.get());
    }

    /** The empties a stall row fills: buckets, glass bottles and bowls; packs add their own containers. */
    static void itemTags(Function<TagKey<Item>, IntrinsicTagAppender<Item>> tag) {
        tag.apply(StallContent.CONTAINERS).add(Items.BUCKET, Items.GLASS_BOTTLE, Items.BOWL);
    }

    /**
     * The vanilla animals whose model does not fit the normal stall (the horse family, the camel, the llamas, the polar
     * bear and the panda): they need the big stall. {@code StallModelFitTest} measures the models and keeps these lists
     * true.
     */
    public static final List<EntityType<?>> BIG_ANIMALS = List.of(EntityType.HORSE, EntityType.DONKEY, EntityType.MULE,
            EntityType.SKELETON_HORSE, EntityType.ZOMBIE_HORSE, EntityType.CAMEL, EntityType.LLAMA,
            EntityType.TRADER_LLAMA, EntityType.POLAR_BEAR, EntityType.PANDA);
    /** The vanilla animals too big even for the big stall: the sniffer (3.75 long) and the turtle (2.25 wide). */
    public static final List<EntityType<?>> NO_STALL_ANIMALS = List.of(EntityType.SNIFFER, EntityType.TURTLE);

    /** The strider is the vanilla Nether animal; the End has none, so its tag is left to packs. */
    static void entityTags(Function<TagKey<EntityType<?>>, IntrinsicTagAppender<EntityType<?>>> tag) {
        tag.apply(Animals.NETHER_ANIMALS).add(EntityType.STRIDER);
        for (EntityType<?> type : BIG_ANIMALS) {
            tag.apply(StallContent.BIG_ANIMALS).add(type);
        }
        for (EntityType<?> type : NO_STALL_ANIMALS) {
            tag.apply(StallContent.NO_STALL_ANIMALS).add(type);
        }
    }

    /**
     * Placeholder recipes until the balance pass: two stalls of bio-bronze around a hay bale, a controller of
     * bio-bronze around lab glass and a stall. Bio-bronze is a material ingredient, so the vanilla mode takes copper.
     */
    static void recipes(RecipeOutput output) {
        TagKey<Item> bronze = BioForgeContent.ingotTag(BioForgeContent.BIO_BRONZE_INGOT);
        Criterion<InventoryChangeTrigger.TriggerInstance> glass = InventoryChangeTrigger.TriggerInstance
                .hasItems(ItemPredicate.Builder.item().of(BioForgeContent.LAB_GLASS_ITEM.get()));
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, StallContent.STALL_ITEM.get(), 2).pattern("B B").pattern("BHB")
                .define('H', Tags.Items.STORAGE_BLOCKS_WHEAT).define('B', MaterialIngredient.of(bronze))
                .unlockedBy("has_lab_glass", glass).save(output, MaxtechFarms.id("stall"));
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, StallContent.BIG_STALL_ITEM.get()).pattern("BHB").pattern("HSH")
                .pattern("BHB").define('H', Tags.Items.STORAGE_BLOCKS_WHEAT).define('B', MaterialIngredient.of(bronze))
                .define('S', StallContent.STALL_ITEM.get()).unlockedBy("has_lab_glass", glass)
                .save(output, MaxtechFarms.id("big_stall"));
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, StallContent.CONTROLLER_ITEM.get()).pattern("BGB")
                .pattern("GSG").pattern("BRB").define('B', MaterialIngredient.of(bronze))
                .define('G', BioForgeContent.LAB_GLASS_ITEM.get()).define('S', StallContent.STALL_ITEM.get())
                .define('R', Tags.Items.DUSTS_REDSTONE).unlockedBy("has_lab_glass", glass)
                .save(output, MaxtechFarms.id("stall_row_controller"));
    }
}

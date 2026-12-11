package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.neoforge.material.MaterialIngredient;
import dev.silencebound.maxtech.farms.rack.PlotLamp;
import dev.silencebound.maxtech.farms.rack.PlotStatus;
import dev.silencebound.maxtech.farms.rack.RackPanelLines;
import dev.silencebound.maxtech.farms.rack.RackBoxes;
import dev.silencebound.maxtech.farms.rack.RackCatwalkBlock;
import dev.silencebound.maxtech.farms.rack.SoilRackControllerBlock;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilRackControllerBlockEntity;
import dev.silencebound.maxtech.farms.rack.SoilRackMenu;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlock;
import dev.silencebound.maxtech.farms.rack.TraySide;
import dev.silencebound.maxtech.farms.rack.ZoneToolItem;
import dev.silencebound.maxtech.farms.specimen.Plants;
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
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.neoforged.neoforge.client.model.generators.BlockModelBuilder;
import net.neoforged.neoforge.client.model.generators.BlockStateProvider;
import net.neoforged.neoforge.client.model.generators.ModelBuilder;
import net.neoforged.neoforge.client.model.generators.MultiPartBlockStateBuilder;
import net.neoforged.neoforge.common.Tags;

/**
 * The soil rack's data (FM5 items 3a and 3b): the rack's models in the mineral vat's casing, the catwalk and ladder,
 * names and status lines, tags (the plants' medium tiers) and placeholder recipes.
 */
final class SoilRackData {
    private SoilRackData() {
    }

    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final Direction[] ALL = Direction.values();
    /** The frame's corners: north-west, north-east, south-east, south-west. */
    private static final String[] CORNERS = {"north_west", "north_east", "south_east", "south_west"};
    /** The two sides that meet at each corner of {@link #CORNERS}. */
    private static final Direction[][] CORNER_SIDES = {{Direction.NORTH, Direction.WEST},
            {Direction.NORTH, Direction.EAST}, {Direction.SOUTH, Direction.EAST}, {Direction.SOUTH, Direction.WEST}};
    private static final int[] CORNER_X = {0, 14, 14, 0};
    private static final int[] CORNER_Z = {0, 0, 14, 14};

    /**
     * The rack's look (mockup Z1, FM5 item 3b), all in the mineral vat's casing with mint accents. A soil tray is a
     * shelf unit two blocks tall (owner 2026-12-09). Its lower half is a casing base with soil and a two pixel rim on
     * every side that joins no rack part (so a bed of units reads as one bed), a lamp strip on each side in the plot's
     * state (emissive: mint running, grey idle, amber full) and the feet of the frame's legs. Its upper half is the
     * frame: the legs up to the top shelf, at the corners with a rim, the shelf, a grow light under it, and beams over
     * an aisle beside it at the shelf's height, reaching into the aisle cell (model coordinates beyond the block), so
     * no block entity renderer draws the frame. The controller is a casing block with a lamp strip on each side and the
     * vat controller's top. The catwalk is a grating plate with a railing on its open sides, the ladder two rails and
     * rungs on one edge. All casing is in the solid layer, as on the mineral vat.
     */
    static void blockModels(BlockStateProvider states) {
        // The tray's item: a lone unit as placed, the lower half and the upper half 16 pixels higher
        BlockModelBuilder tray = part(states, "soil_tray");
        trayBase(tray);
        for (Direction side : SIDES) {
            wall(tray, side);
        }
        for (int c = 0; c < 4; c++) {
            leg(tray, c, (float) RackBoxes.TRAY.y1(), 16);
            leg(tray, c, (float) RackBoxes.LEG.y0() + 16, (float) RackBoxes.LEG.y1() + 16);
        }
        shelf(tray, 16);
        growLight(tray, 16);
        lamps(tray, 0.75F, 2.25F, 5, PlotLamp.IDLE);
        trayDisplay(tray);
        BlockModelBuilder trayBase = part(states, "soil_tray_base");
        trayBase(trayBase);
        MultiPartBlockStateBuilder trayStates = states.getMultipartBuilder(SoilRackContent.SOIL_TRAY.get());
        trayStates.part().modelFile(trayBase).addModel().condition(SoilTrayBlock.HALF, DoubleBlockHalf.LOWER).end();
        for (Direction side : SIDES) {
            BlockModelBuilder wall = part(states, "soil_tray_wall_" + side.getName());
            wall(wall, side);
            trayStates.part().modelFile(wall).addModel().condition(SoilTrayBlock.HALF, DoubleBlockHalf.LOWER)
                    .condition(traySide(side), TraySide.OPEN, TraySide.BEAM).end();
            BlockModelBuilder open = part(states, "soil_tray_open_" + side.getName());
            open.element().from(0, 3, 0).to(16, 5, 16).face(side).texture("#dirt").end().end();
            trayStates.part().modelFile(open).addModel().condition(SoilTrayBlock.HALF, DoubleBlockHalf.LOWER)
                    .condition(traySide(side), TraySide.JOINED).end();
            BlockModelBuilder beam = part(states, "soil_tray_beam_" + side.getName());
            beams(beam, side);
            trayStates.part().modelFile(beam).addModel().condition(SoilTrayBlock.HALF, DoubleBlockHalf.UPPER)
                    .condition(traySide(side), TraySide.BEAM).end();
        }
        for (int c = 0; c < 4; c++) {
            BlockModelBuilder foot = part(states, "soil_tray_foot_" + CORNERS[c]);
            leg(foot, c, (float) RackBoxes.TRAY.y1(), 16);
            legPart(trayStates, foot, DoubleBlockHalf.LOWER, c);
            BlockModelBuilder leg = part(states, "soil_tray_leg_" + CORNERS[c]);
            leg(leg, c, (float) RackBoxes.LEG.y0(), (float) RackBoxes.LEG.y1());
            legPart(trayStates, leg, DoubleBlockHalf.UPPER, c);
        }
        BlockModelBuilder shelf = part(states, "soil_tray_shelf");
        shelf(shelf, 0);
        trayStates.part().modelFile(shelf).addModel().condition(SoilTrayBlock.HALF, DoubleBlockHalf.UPPER).end();
        BlockModelBuilder light = part(states, "soil_tray_light");
        growLight(light, 0);
        trayStates.part().modelFile(light).addModel().condition(SoilTrayBlock.HALF, DoubleBlockHalf.UPPER).end();
        for (PlotLamp lamp : PlotLamp.values()) {
            if (lamp != PlotLamp.OFF) {
                BlockModelBuilder strips = part(states, "soil_tray_lamp_" + lamp.getSerializedName());
                lamps(strips, 0.75F, 2.25F, 5, lamp);
                trayStates.part().modelFile(strips).addModel().condition(SoilTrayBlock.HALF, DoubleBlockHalf.LOWER)
                        .condition(SoilTrayBlock.LAMP, lamp).end();
            }
        }
        states.simpleBlockItem(SoilRackContent.SOIL_TRAY.get(), tray);

        // The controller
        BlockModelBuilder controller = part(states, "soil_rack_controller");
        controller.texture("top", states.modLoc("block/mineral_vat_top"));
        box(controller, 0, 0, 0, 16, 16, 16, "#casing", Direction.DOWN, Direction.NORTH, Direction.EAST,
                Direction.SOUTH, Direction.WEST);
        controller.element().from(0, 0, 0).to(16, 16, 16).face(Direction.UP).texture("#top").end().end();
        MultiPartBlockStateBuilder controllerStates = states.getMultipartBuilder(SoilRackContent.CONTROLLER.get());
        controllerStates.part().modelFile(controller).addModel().end();
        for (PlotLamp lamp : PlotLamp.values()) {
            if (lamp != PlotLamp.OFF) {
                BlockModelBuilder strips = part(states, "soil_rack_controller_lamp_" + lamp.getSerializedName());
                lamps(strips, 6, 8, 4, lamp);
                controllerStates.part().modelFile(strips).addModel().condition(SoilRackControllerBlock.LAMP, lamp)
                        .end();
            }
        }
        states.simpleBlockItem(SoilRackContent.CONTROLLER.get(), controller);

        catwalk(states);
        ladder(states);
    }

    /** A model with the rack's textures; the casing parts are solid, nothing here is translucent. */
    private static BlockModelBuilder part(BlockStateProvider states, String name) {
        return states.models().getBuilder(name).parent(states.models().getExistingFile(states.mcLoc("block/block")))
                .texture("particle", states.modLoc("block/mineral_vat_casing"))
                .texture("casing", states.modLoc("block/mineral_vat_casing"))
                .texture("frame", states.modLoc("block/rack_frame"))
                .texture("soil", states.mcLoc("block/farmland_moist")).texture("dirt", states.mcLoc("block/dirt"))
                .texture("light", states.modLoc("block/rack_light"))
                .texture("grate", states.modLoc("block/rack_catwalk"))
                .texture("lamp_run", states.modLoc("block/rack_lamp_run"))
                .texture("lamp_idle", states.modLoc("block/rack_lamp_idle"))
                .texture("lamp_full", states.modLoc("block/rack_lamp_full"));
    }

    private static EnumProperty<TraySide> traySide(Direction side) {
        return switch (side) {
            case NORTH -> SoilTrayBlock.NORTH;
            case EAST -> SoilTrayBlock.EAST;
            case SOUTH -> SoilTrayBlock.SOUTH;
            default -> SoilTrayBlock.WEST;
        };
    }

    /** The tray's casing base and the soil's top, a plane at the rim's foot. */
    private static void trayBase(BlockModelBuilder model) {
        box(model, 0, 0, 0, 16, 3, 16, "#casing", ALL);
        model.element().from(0, 5, 0).to(16, 5, 16).face(Direction.UP).texture("#soil").end().end();
    }

    /** The rim on {@code side}: two pixels thick, from the base to the top of the tray. */
    private static void wall(BlockModelBuilder model, Direction side) {
        switch (side) {
            case NORTH -> box(model, 0, 3, 0, 16, 6, 2, "#casing", ALL);
            case SOUTH -> box(model, 0, 3, 14, 16, 6, 16, "#casing", ALL);
            case EAST -> box(model, 14, 3, 2, 16, 6, 14, "#casing", ALL);
            default -> box(model, 0, 3, 2, 2, 6, 14, "#casing", ALL);
        }
    }

    /** The corner leg {@code corner} (an index of {@link #CORNERS}), 2x2 pixels, from {@code y0} to {@code y1}. */
    private static void leg(BlockModelBuilder model, int corner, float y0, float y1) {
        int x = CORNER_X[corner];
        int z = CORNER_Z[corner];
        // The rim stands under it and the shelf or the frame's half of the leg over it.
        frame(model, x, y0, z, x + 2, y1, z + 2, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    }

    /** {@code model} on {@code half} at a corner with a rim on either of its two sides ({@link SoilTrayBlock#leg}). */
    private static void legPart(MultiPartBlockStateBuilder states, BlockModelBuilder model, DoubleBlockHalf half,
            int corner) {
        states.part().modelFile(model).addModel().nestedGroup().condition(SoilTrayBlock.HALF, half).end().nestedGroup()
                .useOr().nestedGroup().condition(traySide(CORNER_SIDES[corner][0]), TraySide.OPEN, TraySide.BEAM)
                .endNestedGroup().nestedGroup()
                .condition(traySide(CORNER_SIDES[corner][1]), TraySide.OPEN, TraySide.BEAM).endNestedGroup().end()
                .end();
    }

    /**
     * The frame's two beams over the aisle cell on {@code side}, along the cell's edges at the shelf's height
     * ({@link RackBoxes#BEAM_EAST}, turned to {@code side}), reaching into the cell beside the frame.
     */
    private static void beams(BlockModelBuilder model, Direction side) {
        RackBoxes.Box b = RackBoxes.BEAM_EAST;
        float y0 = (float) b.y0();
        float y1 = (float) b.y1();
        switch (side) {
            case EAST -> {
                frame(model, 16, y0, 0, 32, y1, 2, ALL);
                frame(model, 16, y0, 14, 32, y1, 16, ALL);
            }
            case WEST -> {
                frame(model, -16, y0, 0, 0, y1, 2, ALL);
                frame(model, -16, y0, 14, 0, y1, 16, ALL);
            }
            case SOUTH -> {
                frame(model, 0, y0, 16, 2, y1, 32, ALL);
                frame(model, 14, y0, 16, 16, y1, 32, ALL);
            }
            default -> {
                frame(model, 0, y0, -16, 2, y1, 0, ALL);
                frame(model, 14, y0, -16, 16, y1, 0, ALL);
            }
        }
    }

    /** The top shelf ({@link RackBoxes#SHELF}), {@code dy} pixels higher. */
    private static void shelf(BlockModelBuilder model, float dy) {
        RackBoxes.Box s = RackBoxes.SHELF;
        // Fixed UVs: moved up a block for the item, the sides' automatic UVs would leave the casing sprite.
        ModelBuilder<BlockModelBuilder>.ElementBuilder element = model.element()
                .from((float) s.x0(), (float) s.y0() + dy, (float) s.z0())
                .to((float) s.x1(), (float) s.y1() + dy, (float) s.z1());
        float height = (float) (s.y1() - s.y0());
        for (Direction face : ALL) {
            element.face(face).texture("#casing").uvs(0, 0, 16, face.getAxis().isVertical() ? 16 : height).end();
        }
        element.end();
    }

    /**
     * The item shows the 32 pixel unit: scaled down to fit the slot, hand and ground, and lowered to centre it (the
     * models turn about the middle of the first block).
     */
    private static void trayDisplay(BlockModelBuilder model) {
        model.transforms().transform(ItemDisplayContext.GUI).rotation(30, 225, 0).translation(0, -3.2F, 0).scale(0.4F)
                .end();
        model.transforms().transform(ItemDisplayContext.GROUND).translation(0, 1.6F, 0).scale(0.18F).end();
        model.transforms().transform(ItemDisplayContext.FIXED).translation(0, -2.4F, 0).scale(0.3F).end();
        model.transforms().transform(ItemDisplayContext.THIRD_PERSON_RIGHT_HAND).rotation(75, 45, 0)
                .translation(0, 1.5F, 0).scale(0.25F).end();
        model.transforms().transform(ItemDisplayContext.THIRD_PERSON_LEFT_HAND).rotation(75, 45, 0)
                .translation(0, 1.5F, 0).scale(0.25F).end();
        model.transforms().transform(ItemDisplayContext.FIRST_PERSON_RIGHT_HAND).rotation(0, 45, 0)
                .translation(0, -0.5F, 0).scale(0.2F).end();
        model.transforms().transform(ItemDisplayContext.FIRST_PERSON_LEFT_HAND).rotation(0, 225, 0)
                .translation(0, -0.5F, 0).scale(0.2F).end();
    }

    /** The grow light under the shelf ({@link RackBoxes#LIGHT}), lit from below, {@code dy} pixels higher. */
    private static void growLight(BlockModelBuilder model, float dy) {
        RackBoxes.Box b = RackBoxes.LIGHT;
        ModelBuilder<BlockModelBuilder>.ElementBuilder light = model.element()
                .from((float) b.x0(), (float) b.y0() + dy, (float) b.z0())
                .to((float) b.x1(), (float) b.y1() + dy, (float) b.z1()).shade(false).emissivity(12, 12);
        for (Direction face : ALL) {
            if (face != Direction.UP) {
                light.face(face).texture("#light").uvs(0, 0, 12, face.getAxis().isVertical() ? 12 : 1).end();
            }
        }
        light.end();
    }

    /**
     * A frame box with its own UVs: a box that reaches out of its block would get UVs outside the texture from its
     * position, so each face takes the texture from its corner, at most a full texture.
     */
    private static void frame(BlockModelBuilder model, float x0, float y0, float z0, float x1, float y1, float z1,
            Direction... faces) {
        ModelBuilder<BlockModelBuilder>.ElementBuilder element = model.element().from(x0, y0, z0).to(x1, y1, z1);
        float dx = Math.min(16, x1 - x0);
        float dy = Math.min(16, y1 - y0);
        float dz = Math.min(16, z1 - z0);
        for (Direction face : faces) {
            float u = switch (face.getAxis()) {
                case X -> dz;
                default -> dx;
            };
            float v = face.getAxis() == Direction.Axis.Y ? dz : dy;
            element.face(face).texture("#frame").uvs(0, 0, u, v).end();
        }
        element.end();
    }

    /** Four lamp strips on the sides between {@code y0} and {@code y1} pixels, {@code inset} from each edge. */
    private static void lamps(BlockModelBuilder model, float y0, float y1, float inset, PlotLamp lamp) {
        float relief = (float) RackBoxes.LAMP_RELIEF;
        float a = inset;
        float b = 16 - inset;
        int glow = lamp == PlotLamp.IDLE ? 6 : 15;
        for (Direction side : SIDES) {
            ModelBuilder<BlockModelBuilder>.ElementBuilder element = switch (side) {
                case NORTH -> model.element().from(a, y0, -relief).to(b, y1, 0);
                case SOUTH -> model.element().from(a, y0, 16).to(b, y1, 16 + relief);
                case EAST -> model.element().from(16, y0, a).to(16 + relief, y1, b);
                default -> model.element().from(-relief, y0, a).to(0, y1, b);
            };
            element.shade(false).emissivity(glow, glow);
            for (Direction face : ALL) {
                if (face != side.getOpposite()) {
                    element.face(face).texture("#lamp_" + lamp.getSerializedName()).end();
                }
            }
            element.end();
        }
    }

    private static void catwalk(BlockStateProvider states) {
        BlockModelBuilder plate = part(states, "rack_catwalk_plate");
        plate(plate);
        MultiPartBlockStateBuilder catwalk = states.getMultipartBuilder(SoilRackContent.RACK_CATWALK.get());
        catwalk.part().modelFile(plate).addModel().end();
        BlockModelBuilder item = part(states, "rack_catwalk");
        plate(item);
        for (Direction side : SIDES) {
            BlockModelBuilder rail = part(states, "rack_catwalk_rail_" + side.getName());
            rail(rail, side);
            catwalk.part().modelFile(rail).addModel().condition(catwalkJoin(side), false).end();
            rail(item, side);
        }
        states.simpleBlockItem(SoilRackContent.RACK_CATWALK.get(), item);
    }

    private static void plate(BlockModelBuilder model) {
        box(model, 0, 0, 0, 16, 3, 16, "#frame", Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST,
                Direction.DOWN);
        box(model, 0, 3, 0, 16, 3, 16, "#grate", Direction.UP);
    }

    private static BooleanProperty catwalkJoin(Direction side) {
        return switch (side) {
            case NORTH -> RackCatwalkBlock.NORTH;
            case EAST -> RackCatwalkBlock.EAST;
            case SOUTH -> RackCatwalkBlock.SOUTH;
            default -> RackCatwalkBlock.WEST;
        };
    }

    /** A railing on {@code side}: a post at each end, a bar at the top and one halfway. */
    private static void rail(BlockModelBuilder model, Direction side) {
        float[][] boxes = switch (side) {
            case NORTH -> new float[][]{{0, 3, 0, 2, 14, 2}, {14, 3, 0, 16, 14, 2}, {2, 12, 0, 14, 14, 2},
                    {2, 7, 0, 14, 8.5F, 2}};
            case SOUTH -> new float[][]{{0, 3, 14, 2, 14, 16}, {14, 3, 14, 16, 14, 16}, {2, 12, 14, 14, 14, 16},
                    {2, 7, 14, 14, 8.5F, 16}};
            case EAST -> new float[][]{{14, 3, 0, 16, 14, 2}, {14, 3, 14, 16, 14, 16}, {14, 12, 2, 16, 14, 14},
                    {14, 7, 2, 16, 8.5F, 14}};
            default -> new float[][]{{0, 3, 0, 2, 14, 2}, {0, 3, 14, 2, 14, 16}, {0, 12, 2, 2, 14, 14},
                    {0, 7, 2, 2, 8.5F, 14}};
        };
        for (float[] b : boxes) {
            box(model, b[0], b[1], b[2], b[3], b[4], b[5], "#frame", ALL);
        }
    }

    /** Facing north: climbed from the north side, two rails and four rungs on the south edge. */
    private static void ladder(BlockStateProvider states) {
        BlockModelBuilder model = part(states, "rack_ladder");
        box(model, 1, 0, 13, 3, 16, 16, "#frame", ALL);
        box(model, 13, 0, 13, 15, 16, 16, "#frame", ALL);
        for (int y : new int[]{2, 6, 10, 14}) {
            box(model, 3, y, 14, 13, y + 2, 15, "#casing", ALL);
        }
        states.horizontalBlock(SoilRackContent.RACK_LADDER.get(), model, 180);
        states.simpleBlockItem(SoilRackContent.RACK_LADDER.get(), model);
    }

    private static void box(BlockModelBuilder model, float x0, float y0, float z0, float x1, float y1, float z1,
            String texture, Direction... faces) {
        ModelBuilder<BlockModelBuilder>.ElementBuilder element = model.element().from(x0, y0, z0).to(x1, y1, z1);
        for (Direction face : faces) {
            element.face(face).texture(texture).end();
        }
        element.end();
    }

    static void translations(BiConsumer<String, String> add) {
        add.accept("block.maxtech_farms.soil_tray", "Soil Tray");
        add.accept("block.maxtech_farms.soil_rack_controller", "Soil Rack Controller");
        add.accept("block.maxtech_farms.rack_catwalk", "Rack Catwalk");
        add.accept("block.maxtech_farms.rack_ladder", "Rack Ladder");
        add.accept("item.maxtech_farms.zone_tool", "Zone Tool");
        add.accept(ZoneToolItem.BOUND_KEY, "Bound to the rack or row at %s, %s, %s.");
        add.accept(ZoneToolItem.ZONE_KEY, "Zone: %s");
        add.accept(ZoneToolItem.ERASER_KEY, "Eraser: takes plots out of their zone");
        add.accept(ZoneToolItem.UNBOUND_KEY, "Sneak-use on a rack or stall row controller to bind the zone tool");
        add.accept(ZoneToolItem.NO_ZONES_KEY, "It has no zones yet; make one on the controller's screen");
        add.accept(ZoneToolItem.GONE_KEY, "That zone is gone; sneak-use to choose another");
        add.accept(ZoneToolItem.FAR_KEY, "Out of reach");
        add.accept(ZoneToolItem.OTHER_RACK_KEY, "That plot is not in the bound rack or row");
        add.accept(ZoneToolItem.LOST_KEY, "The bound rack or row is gone, unloaded or in another dimension");
        add.accept("tooltip.maxtech_farms.zone_tool.unbound", "Not bound to a rack or row.");
        add.accept("tooltip.maxtech_farms.zone_tool.bound", "Bound to the rack or row at %s, %s, %s.");
        add.accept("tooltip.maxtech_farms.zone_tool.paint",
                "Use on a tray or stall to put it in the zone, or out of it; hold and sweep across more.");
        add.accept("tooltip.maxtech_farms.zone_tool.cycle",
                "Sneak-use on a rack or row controller to bind; sneak-use elsewhere to change zone.");
        add.accept(SoilTrayBlock.REFUSED_KEY, "The soil tray takes crop and sapling specimens only");
        add.accept(SoilRackMenu.TITLE_KEY, "Soil Rack");
        add.accept(SoilRackControllerBlockEntity.ZONE_NAME_KEY, "Zone");
        add.accept(SoilRackMenu.SCREEN_KEY + "tab.overview", "Overview");
        add.accept(SoilRackMenu.SCREEN_KEY + "tab.zones", "Zones");
        add.accept(SoilRackMenu.SCREEN_KEY + "tab.plot", "Plot");
        add.accept(SoilRackMenu.SCREEN_KEY + "tab.machine", "Soil rack");
        add.accept(SoilRackMenu.SCREEN_KEY + "machine.header", "Rack");
        add.accept(SoilRackMenu.SCREEN_KEY + "machine.rate", "Rate");
        add.accept(SoilRackMenu.SCREEN_KEY + "machine.rate.hint",
                "The rate of plots in no zone and with no rate of their own.");
        add.accept(SoilRackMenu.SCREEN_KEY + "rate_locked", "This pack fixes the rate at %s.");
        add.accept(SoilRackMenu.SCREEN_KEY + "overview.plots", "Plots: %s");
        add.accept(SoilRackMenu.SCREEN_KEY + "overview.layers", "Layers");
        add.accept(SoilRackMenu.SCREEN_KEY + "overview.problems", "Needs a look: %s");
        add.accept(SoilRackMenu.SCREEN_KEY + "overview.fine", "Every plant is growing.");
        add.accept(SoilRackMenu.SCREEN_KEY + "go", "Go");
        add.accept(SoilRackMenu.SCREEN_KEY + "layer", "Layer %s of %s");
        add.accept(SoilRackMenu.SCREEN_KEY + "layer.short", "L%s");
        add.accept(SoilRackMenu.SCREEN_KEY + "zone.header", "Zones %s/%s");
        add.accept(SoilRackMenu.SCREEN_KEY + "zone.none", "No zone");
        add.accept(SoilRackMenu.SCREEN_KEY + "zone.new", "New");
        add.accept(SoilRackMenu.SCREEN_KEY + "zone.new.hint", "Makes a zone and puts the selected plots in it.");
        add.accept(SoilRackMenu.SCREEN_KEY + "zone.delete", "Delete");
        add.accept(SoilRackMenu.SCREEN_KEY + "zone.name", "Zone name");
        add.accept(SoilRackMenu.SCREEN_KEY + "zone.name.hint", "Zone name");
        add.accept(SoilRackMenu.SCREEN_KEY + "zone.rate", "Rate: %s");
        add.accept(SoilRackMenu.SCREEN_KEY + "zone.specimen.hint",
                "Click with a crop or sapling specimen to set what this zone grows; click empty-handed to take it out.");
        add.accept(SoilRackMenu.SCREEN_KEY + "mode.paint", "Paint");
        add.accept(SoilRackMenu.SCREEN_KEY + "mode.paint.hint",
                "Drag over plots to put them in the chosen zone; right-drag takes them out of any.");
        add.accept(SoilRackMenu.SCREEN_KEY + "mode.select", "Select");
        add.accept(SoilRackMenu.SCREEN_KEY + "mode.select.hint",
                "Drag a box over plots to select them; hold Shift to add.");
        add.accept(SoilRackMenu.SCREEN_KEY + "select.layer", "Layer");
        add.accept(SoilRackMenu.SCREEN_KEY + "select.layer.hint", "Selects every plot of this layer.");
        add.accept(SoilRackMenu.SCREEN_KEY + "bulk.selected", "%s selected");
        add.accept(SoilRackMenu.SCREEN_KEY + "bulk.zone", "To zone");
        add.accept(SoilRackMenu.SCREEN_KEY + "bulk.zone.hint",
                "Puts the selected plots in the chosen zone, or in none.");
        add.accept(SoilRackMenu.SCREEN_KEY + "bulk.rate.hint",
                "The rate Set gives the selected plots; click to change, right-click to go back.");
        add.accept(SoilRackMenu.SCREEN_KEY + "bulk.set", "Set");
        add.accept(SoilRackMenu.SCREEN_KEY + "bulk.set.hint",
                "Gives the selected plots this rate of their own, an exception to their zone.");
        add.accept(SoilRackMenu.SCREEN_KEY + "bulk.clear", "Clear");
        add.accept(SoilRackMenu.SCREEN_KEY + "bulk.clear.hint",
                "Takes back the selected plots' own rates and specimens.");
        add.accept(SoilRackMenu.SCREEN_KEY + "bulk.deselect", "Deselect all");
        add.accept(SoilRackMenu.SCREEN_KEY + "plot.where", "L%s x%s z%s");
        add.accept(SoilRackMenu.SCREEN_KEY + "plot.none", "Pick a plot on the map or in the overview.");
        add.accept(SoilRackMenu.SCREEN_KEY + "plot.no_plant", "Nothing growing");
        add.accept(SoilRackMenu.SCREEN_KEY + "plot.zone", "Zone: %s");
        add.accept(SoilRackMenu.SCREEN_KEY + "plot.exception", "Has its own specimen or rate");
        add.accept(SoilRackMenu.SCREEN_KEY + "plot.own_specimen", "Own specimen");
        add.accept(SoilRackMenu.SCREEN_KEY + "plot.exception.hint", "Click with a specimen: it wins over the zone's.");
        add.accept(SoilRackMenu.SCREEN_KEY + "plot.specimen.hint",
                "Click with a crop or sapling specimen to give this plot its own; click empty-handed to take it out.");
        add.accept(SoilRackMenu.SCREEN_KEY + "plot.rate", "Own rate: %s");
        add.accept(SoilRackMenu.SCREEN_KEY + "plot.rate.off", "Zone's");
        add.accept(SoilRackMenu.SCREEN_KEY + "plot.rate.hint", "A rate for this plot alone, an exception to its zone.");
        add.accept(SoilRackMenu.SCREEN_KEY + "plot.clear", "Clear exceptions");
        add.accept(SoilRackMenu.SCREEN_KEY + "plot.clear.hint", "Takes back this plot's own rate and specimen.");
        add.accept(SoilRackMenu.SCREEN_KEY + "plot.map", "Show on map");
        for (PlotStatus status : PlotStatus.values()) {
            add.accept(status.translationKey(), switch (status) {
                case EMPTY -> "No crop or sapling";
                case NO_RACK -> "Not part of a formed soil rack";
                case UNSUPPORTED -> "Nothing known to harvest from this plant";
                case NO_LAB -> "Not connected to a lab hub";
                case LAB_FULL -> "Lab full: over the server's plot limit";
                case NEEDS_RESEARCH -> "Needs research for this plant's medium";
                case NO_MEDIUM -> "No medium in the hub";
                case RUNNING_DRY -> "Running dry (Hardy)";
                case NEEDS_ENRICHED -> "Needs enriched medium or better";
                case NEEDS_ADVANCED -> "Needs advanced medium";
                case BREEDING -> "Paused: a Gene Bridge breeds from it";
                case PAUSED -> "Paused: hub output full";
                case RUNNING -> "Growing";
            });
        }
        add.accept(RackPanelLines.TITLE_KEY, "Soil rack");
        add.accept(RackPanelLines.PLOTS_KEY, "%s plots, %s layers");
        add.accept(RackPanelLines.COUNTS_KEY, "%s run, %s idle, %s full");
        add.accept(RackPanelLines.NEXT_KEY, "Next harvest %ss");
        add.accept(RackPanelLines.EMPTY_PLOT_KEY, "Soil tray");
        add.accept(RackPanelLines.FULL_KEY, "Full");
        add.accept(RackPanelLines.IDLE_KEY, "Idle");
        for (RackScan.Result result : RackScan.Result.values()) {
            add.accept(result.translationKey(), switch (result) {
                case FORMED -> "Soil rack: %s plots on %s layers";
                case NOT_LOADED -> "Part of the rack is not loaded";
                case TWO_CONTROLLERS -> "More than one controller in this rack";
                case TOO_MANY_PLOTS -> "Too many soil trays for one rack";
                case NO_TRAYS -> "No soil tray joined to this controller";
                case MISALIGNED -> "Tray layers must be two blocks apart";
                case TOO_MANY_LAYERS -> "Too many tray layers for one rack";
            });
        }
    }

    static void blockTags(Function<TagKey<Block>, IntrinsicTagAppender<Block>> tag) {
        tag.apply(BlockTags.MINEABLE_WITH_PICKAXE).add(SoilRackContent.SOIL_TRAY.get(),
                SoilRackContent.CONTROLLER.get(), SoilRackContent.RACK_CATWALK.get(),
                SoilRackContent.RACK_LADDER.get());
        tag.apply(BlockTags.CLIMBABLE).add(SoilRackContent.RACK_LADDER.get());
        // Nether wart is the one vanilla Nether crop the botany upgrade samples; chorus is not a crop unless a pack
        // adds
        // it to maxtech_farms:crops, and then it needs advanced medium.
        tag.apply(Plants.NETHER_PLANTS).add(Blocks.NETHER_WART);
        tag.apply(Plants.END_PLANTS).add(Blocks.CHORUS_FLOWER);
    }

    /**
     * Placeholder recipes until the balance pass: a tray of bio-bronze with dirt and a controller of bio-bronze around
     * lab glass and a tray. Bio-bronze is a material ingredient, so the vanilla mode takes copper.
     */
    static void recipes(RecipeOutput output) {
        TagKey<Item> bronze = BioForgeContent.ingotTag(BioForgeContent.BIO_BRONZE_INGOT);
        Criterion<InventoryChangeTrigger.TriggerInstance> glass = InventoryChangeTrigger.TriggerInstance
                .hasItems(ItemPredicate.Builder.item().of(BioForgeContent.LAB_GLASS_ITEM.get()));
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, SoilRackContent.SOIL_TRAY_ITEM.get(), 2).pattern("DDD")
                .pattern("BBB").define('D', ItemTags.DIRT).define('B', MaterialIngredient.of(bronze))
                .unlockedBy("has_lab_glass", glass).save(output, MaxtechFarms.id("soil_tray"));
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, SoilRackContent.RACK_CATWALK_ITEM.get(), 6).pattern("BBB")
                .pattern("N N").define('B', MaterialIngredient.of(bronze)).define('N', Tags.Items.NUGGETS_IRON)
                .unlockedBy("has_lab_glass", glass).save(output, MaxtechFarms.id("rack_catwalk"));
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, SoilRackContent.RACK_LADDER_ITEM.get(), 3).pattern("B B")
                .pattern("BBB").pattern("B B").define('B', MaterialIngredient.of(bronze))
                .unlockedBy("has_lab_glass", glass).save(output, MaxtechFarms.id("rack_ladder"));
        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, SoilRackContent.ZONE_TOOL.get()).pattern("  R").pattern(" B ")
                .pattern("B  ").define('B', MaterialIngredient.of(bronze)).define('R', Tags.Items.DUSTS_REDSTONE)
                .unlockedBy("has_lab_glass", glass).save(output, MaxtechFarms.id("zone_tool"));
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, SoilRackContent.CONTROLLER_ITEM.get()).pattern("BGB")
                .pattern("GTG").pattern("BRB").define('B', MaterialIngredient.of(bronze))
                .define('G', BioForgeContent.LAB_GLASS_ITEM.get()).define('T', SoilRackContent.SOIL_TRAY_ITEM.get())
                .define('R', Tags.Items.DUSTS_REDSTONE).unlockedBy("has_lab_glass", glass)
                .save(output, MaxtechFarms.id("soil_rack_controller"));
    }
}

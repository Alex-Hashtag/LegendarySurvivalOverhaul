package sfiomn.legendarysurvivaloverhaul.common.temperature;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.ships.ShipPose;
import sfiomn.legendarysurvivaloverhaul.common.ships.Ships;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureIndexManager;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureTestUtil;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.util.AttachmentUtil;
import sfiomn.legendarysurvivaloverhaul.util.WorldUtil;
import sfiomn.legendarysurvivaloverhaul.util.internal.TemperatureUtilInternal;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static sfiomn.legendarysurvivaloverhaul.common.temperature.TemperatureGameTests.check;
import static sfiomn.legendarysurvivaloverhaul.common.temperature.TemperatureGameTests.fill;
import static sfiomn.legendarysurvivaloverhaul.common.temperature.TemperatureGameTests.near;
import static sfiomn.legendarysurvivaloverhaul.common.temperature.TemperatureGameTests.player;
import static sfiomn.legendarysurvivaloverhaul.common.temperature.TemperatureGameTests.workspace;

/**
 * Temperature in and around the moving structures of Sable and Create Aeronautics, with these mods loaded. Run them with
 * {@code gradlew runGameTestServer -Pships}.
 */
@GameTestHolder(LegendarySurvivalOverhaul.MOD_ID)
@PrefixGameTestTemplate(false)
public class ShipGameTests
{
    private static final String EMPTY = "empty";
    private static final int ANGLES = 60;

    /** A stone box of 5 x 5 x 5 blocks with a closed cabin of 3 x 3 x 3, turned into a ship. */
    public static final class TestShip implements AutoCloseable
    {
        final ServerLevel level;
        final BlockPos center;
        final ServerSubLevel subLevel;

        /** @param inCabin block at the edge of the cabin's floor, 1 block west of its center */
        public TestShip(ServerLevel level, BlockPos center, BlockState inCabin)
        {
            this.level = level;
            this.center = center;
            BlockPos min = center.offset(-2, -2, -2), max = center.offset(2, 2, 2);
            fill(level, min, max, Blocks.STONE.defaultBlockState());
            fill(level, center.offset(-1, -1, -1), center.offset(1, 1, 1), Blocks.AIR.defaultBlockState());
            level.setBlock(center.offset(-1, -1, 0), inCabin, Block.UPDATE_ALL);

            List<BlockPos> blocks = new ArrayList<>();
            BlockPos.betweenClosed(min, max).forEach(pos -> {
                if (!level.getBlockState(pos).isAir())
                    blocks.add(pos.immutable());
            });
            subLevel = SubLevelAssemblyHelper.assembleBlocks(level, center.offset(-2, -2, -2), blocks,
                    new BoundingBox3i(min.getX(), min.getY(), min.getZ(), max.getX(), max.getY(), max.getZ()));
            turn(new Quaterniond());
        }

        void turn(Quaterniond orientation)
        {
            moveTo(Vec3.atCenterOf(center), orientation);
        }

        /** Move the middle of the cabin to a position. */
        public void moveTo(Vec3 position, Quaterniond orientation)
        {
            var bounds = subLevel.getPlot().getBoundingBox();
            subLevel.logicalPose().rotationPoint().set(bounds.minX() + 2.5, bounds.minY() + 2.5, bounds.minZ() + 2.5);
            subLevel.logicalPose().position().set(position.x, position.y, position.z);
            subLevel.logicalPose().orientation().set(orientation);
            subLevel.updateLastPose();
            subLevel.updateBoundingBox();
        }

        /** @return the position in the world of a point relative to the middle of the cabin */
        public Vec3 point(double x, double y, double z)
        {
            var bounds = subLevel.getPlot().getBoundingBox();
            return subLevel.logicalPose().transformPosition(new Vec3(bounds.minX() + 2.5 + x, bounds.minY() + 2.5 + y, bounds.minZ() + 2.5 + z));
        }

        public BlockPos block(int x, int y, int z)
        {
            var bounds = subLevel.getPlot().getBoundingBox();
            return new BlockPos(bounds.minX() + 2 + x, bounds.minY() + 2 + y, bounds.minZ() + 2 + z);
        }

        @Override
        public void close()
        {
            SubLevelContainer.getContainer(level).removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
        }
    }

    private static float heat(ServerLevel level, Vec3 feet)
    {
        return BlockModifier.get().calculate(level, BlockPos.containing(feet), feet);
    }

    private static Quaterniond randomTurn(Random random, double maxTilt)
    {
        return new Quaterniond().rotateYXZ(random.nextDouble() * Math.PI * 2, (random.nextDouble() * 2 - 1) * maxTilt, (random.nextDouble() * 2 - 1) * maxTilt);
    }

    @GameTest(template = EMPTY, batch = "ships1")
    public static void cabinHeaterWarmsPlayerAboard(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        BlockPos center = workspace(helper, 220);
        TemperatureTestUtil.buildIndex(level);
        Random random = new Random(1);
        // The same cabin in the world, to compare
        BlockPos house = center.offset(0, -60, 0);
        fill(level, house.offset(-2, -2, -2), house.offset(2, 2, 2), Blocks.STONE.defaultBlockState());
        fill(level, house.offset(-1, -1, -1), house.offset(1, 1, 1), Blocks.AIR.defaultBlockState());
        level.setBlock(house.offset(-1, -1, 0), Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);
        float expected = heat(level, Vec3.atBottomCenterOf(house.below()).add(0.3, 0, 0.3));
        check(helper, expected > 5.0f, "House: %.2f", expected);

        try (TestShip ship = new TestShip(level, center, Blocks.CAMPFIRE.defaultBlockState()))
        {
            for (int i = 0; i < ANGLES; i++)
            {
                ship.moveTo(Vec3.atCenterOf(center).add(random.nextDouble(), random.nextDouble(), random.nextDouble()), i == 0 ? new Quaterniond() : randomTurn(random, 0.6));
                near(helper, "Cabin, angle " + i, expected, heat(level, ship.point(0.3, -1.5, 0.3)), 1.0e-4);
            }
        } finally
        {
            fill(level, house.offset(-2, -2, -2), house.offset(2, 2, 2), Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY, batch = "ships2")
    public static void hullBlocksHeat(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        BlockPos center = workspace(helper, 220);
        BlockPos min = center.offset(-9, -6, -9), max = center.offset(9, -6, 9);
        Random random = new Random(2);
        try (TestShip ship = new TestShip(level, center, Blocks.AIR.defaultBlockState()))
        {
            // Above a lake of lava
            fill(level, min, max, Blocks.LAVA.defaultBlockState());
            TemperatureTestUtil.buildIndex(level);
            for (int i = 0; i < ANGLES; i++)
            {
                ship.turn(randomTurn(random, 0.6));
                near(helper, "Closed cabin above lava, angle " + i, 0.0, heat(level, ship.point(0.2, -1.5, 0.1)), 1.0e-6);
                float onDeck = heat(level, ship.point(0.0, 2.5, 0.0));
                float without = TemperatureIndexManager.query(level, BlockPos.containing(ship.point(3.5, -2.0, 0.0)));
                check(helper, without > 0.5f, "Next to the hull above lava: %.2f, on the deck %.2f", without, onDeck);
            }
            // Through a hole in the floor
            ship.turn(new Quaterniond());
            level.setBlock(ship.block(0, -2, 0), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            check(helper, heat(level, ship.point(0.6, -1.5, 0.0)) > 0.5f, "No heat through the hole");
        } finally
        {
            fill(level, min, max, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY, batch = "ships3")
    public static void shipHeatsPlayerOutside(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        BlockPos center = workspace(helper, 220);
        BlockPos floor = center.offset(6, -3, 0);
        Random random = new Random(3);
        TemperatureTestUtil.buildIndex(level);
        try (TestShip ship = new TestShip(level, center, Blocks.CAMPFIRE.defaultBlockState()))
        {
            fill(level, floor.offset(-2, 0, -2), floor.offset(2, 0, 2), Blocks.STONE.defaultBlockState());
            Vec3 feet = Vec3.atBottomCenterOf(floor.above());
            for (int i = 0; i < ANGLES; i++)
            {
                ship.turn(randomTurn(random, 0.6));
                near(helper, "Heat kept in the cabin, angle " + i, 0.0, heat(level, feet), 1.0e-6);
            }

            // A campfire on the side of the hull
            ship.turn(new Quaterniond());
            level.setBlock(ship.block(3, -2, 0), Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);
            float open = heat(level, feet);
            check(helper, open > 5.0f, "Campfire on the hull: %.2f", open);

            // Behind a wall of the world
            fill(level, floor.offset(-1, 1, -8), floor.offset(-1, 10, 8), Blocks.STONE.defaultBlockState());
            fill(level, floor.offset(-1, -8, -8), floor.offset(-1, 0, 8), Blocks.STONE.defaultBlockState());
            float behindWall = heat(level, feet);
            check(helper, behindWall < 0.5f * open, "Behind a wall: %.2f, without: %.2f", behindWall, open);
        } finally
        {
            fill(level, floor.offset(-2, -9, -9), floor.offset(2, 10, 9), Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY, batch = "ships4")
    public static void shipCoversFromRain(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        BlockPos center = workspace(helper, 220);
        Random random = new Random(4);
        try (TestShip ship = new TestShip(level, center, Blocks.AIR.defaultBlockState()))
        {
            level.setRainLevel(1.0f);
            level.getLevelData().setRaining(true);
            ServerPlayer inTheOpen = player(level);
            inTheOpen.setPos(Vec3.atCenterOf(center.offset(20, 0, 0)));
            check(helper, wetnessAfter(inTheOpen, level) > 0, "It doesn't rain: the rest of this test wouldn't prove anything");
            for (int i = 0; i < ANGLES; i++)
            {
                ship.moveTo(Vec3.atCenterOf(center).add(random.nextDouble(), random.nextDouble(), random.nextDouble()), randomTurn(random, 0.5));
                ServerPlayer player = player(level);
                player.setPos(ship.point(0.0, -1.5, 0.0));
                check(helper, WorldUtil.isPlayerOrPosUndercover(level, player, player.blockPosition()), "Rain in the cabin, angle %d", i);
                check(helper, wetnessAfter(player, level) == 0, "Wet in the cabin, angle %d", i);

                player.setPos(ship.point(0.0, 2.5, 0.0));
                check(helper, !WorldUtil.isPlayerOrPosUndercover(level, player, player.blockPosition()), "No rain on the deck, angle %d", i);

                player.setPos(Vec3.atCenterOf(center).add(0.0, -20.0, 0.0));
                check(helper, WorldUtil.isPlayerOrPosUndercover(level, player, player.blockPosition()), "Rain under the ship, angle %d", i);
            }
            ServerPlayer player = player(level);
            player.setPos(ship.point(0.0, 2.5, 0.0));
            check(helper, wetnessAfter(player, level) > 0, "Dry on the deck in the rain");
        } finally
        {
            level.setRainLevel(0.0f);
            level.getLevelData().setRaining(false);
        }
        helper.succeed();
    }

    private static int wetnessAfter(ServerPlayer player, ServerLevel level)
    {
        var wetness = AttachmentUtil.getWetnessAttachment(player);
        for (int i = 0; i < 5; i++)
        {
            wetness.setWetnessTickTimer(Config.Baked.wetnessTickTimer);
            wetness.tickUpdate(player, level, false);
        }
        return wetness.getWetness();
    }

    @GameTest(template = EMPTY, batch = "ships5")
    public static void waterAboardAndAround(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        BlockPos center = workspace(helper, 220);
        BlockPos min = center.offset(-4, -4, -4), max = center.offset(4, 1, 4);
        Quaterniond turn = new Quaterniond().rotateY(0.5);
        try (TestShip ship = new TestShip(level, center, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3)))
        {
            ship.turn(turn);
            ServerPlayer player = player(level);
            player.setPos(ship.point(-1.0, -1.2, 0.0));
            check(helper, wetnessAfter(player, level) > 0, "Dry in a cauldron aboard");

            // The ship floats: there's water of the world where the cabin is
            fill(level, min, max, Blocks.WATER.defaultBlockState());
            player = player(level);
            player.setPos(ship.point(0.5, -1.5, 0.0));
            check(helper, level.getFluidState(player.blockPosition()).is(net.minecraft.tags.FluidTags.WATER), "No water around the ship");
            check(helper, wetnessAfter(player, level) == 0, "Wet in a closed cabin under the water line");
        } finally
        {
            fill(level, min, max, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY, batch = "ships6")
    public static void blocksAndRoomsOfShips(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        BlockPos center = workspace(helper, 220);
        TemperatureTestUtil.buildIndex(level);
        BlockPos campfire;
        try (TestShip ship = new TestShip(level, center, Blocks.CAMPFIRE.defaultBlockState()))
        {
            ship.turn(new Quaterniond().rotateYXZ(0.7, 0.3, 0.2));
            campfire = ship.block(-1, -1, 0);
            check(helper, level.getBlockState(campfire).is(Blocks.CAMPFIRE), "Campfire not found aboard");

            ServerPlayer player = player(level);
            player.setPos(ship.point(0.5, -1.5, 0.0));
            check(helper, BodyHeatModifier.measureSpace(player, 100) == 27, "Cabin of %d blocks", BodyHeatModifier.measureSpace(player, 100));

            // A thermometer in a frame aboard: same as a player at the same place, from the block in the ship's grid
            ShipPose pose = Ships.ownerOf(level, campfire);
            check(helper, pose != null && Ships.ownerOf(level, center) == null, "Wrong owner of the blocks");
            BlockPos frame = ship.block(1, 0, 0);
            Vec3 inWorld = ship.point(1.0, -0.4, 0.0);
            near(helper, "thermometer", TemperatureUtilInternal.calculateWorldTemperature(level, BlockPos.containing(inWorld), inWorld),
                    TemperatureUtilInternal.calculateWorldTemperature(level, frame, null), 0.11);
            check(helper, TemperatureIndexManager.getIndex(level) != null, "No index");
            // Never indexed, as nothing tells when the ship goes away
            TemperatureTestUtil.buildIndex(level);
            level.setBlock(ship.block(0, -1, 0), Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);
            long[] indexed = new long[1];
            TemperatureIndexManager.getIndex(level).forEachSource(campfire.getX(), campfire.getY(), campfire.getZ(), 20, (x, y, z, profile) -> indexed[0]++);
            check(helper, indexed[0] == 0, "%d sources of the ship in the index", indexed[0]);
        }
        near(helper, "After the ship is gone", 0.0, heat(level, Vec3.atBottomCenterOf(center)), 1.0e-6);
        helper.succeed();
    }

    @GameTest(template = EMPTY, batch = "ships9")
    public static void shipTurnsBackIntoBlocks(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        BlockPos center = workspace(helper, 220);
        BlockPos campfire = center.offset(-1, -1, 0);
        Vec3 feet = Vec3.atBottomCenterOf(center.below()).add(0.3, 0.0, 0.3);
        // Indexed while it's still a part of the world
        level.setBlock(campfire, Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);
        TemperatureTestUtil.buildIndex(level);
        float before = heat(level, feet);
        TestShip ship = new TestShip(level, center, Blocks.CAMPFIRE.defaultBlockState());
        try
        {
            // Not counted twice: aboard, and where it was in the world
            near(helper, "As a ship", before, heat(level, feet), 1.0e-4);
            ship.moveTo(Vec3.atCenterOf(center).add(0.0, 30.0, 0.0), new Quaterniond());
            near(helper, "Where the ship was", 0.0, heat(level, feet), 1.0e-6);

            List<BlockPos> blocks = new ArrayList<>();
            BlockPos.betweenClosed(ship.block(-2, -2, -2), ship.block(2, 2, 2)).forEach(pos -> {
                if (!level.getBlockState(pos).isAir())
                    blocks.add(pos.immutable());
            });
            SubLevelAssemblyHelper.moveBlocks(level, new SubLevelAssemblyHelper.AssemblyTransform(ship.block(0, 0, 0), center, 0, Rotation.NONE, level), blocks);
            check(helper, level.getBlockState(campfire).is(Blocks.CAMPFIRE), "Campfire not put back");
            near(helper, "Back in the world", before, heat(level, feet), 1.0e-4);
        } finally
        {
            // Sable can already have removed the empty ship
            if (!ship.subLevel.isRemoved())
                ship.close();
            fill(level, center.offset(-2, -2, -2), center.offset(2, 2, 2), Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY, batch = "ships7")
    public static void aeronauticsBlocksGiveHeat(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        BlockPos center = workspace(helper, 220);
        TemperatureTestUtil.buildIndex(level);
        Block burner = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("aeronautics:adjustable_burner"));
        Block engine = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("simulated:red_portable_engine"));
        check(helper, burner != Blocks.AIR && engine != Blocks.AIR, "Blocks not found");
        for (BlockState state : List.of(burner.defaultBlockState().setValue(BlockStateProperties.POWERED, true), engine.defaultBlockState().setValue(BlockStateProperties.LIT, true)))
        {
            level.setBlock(center, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            TemperatureTestUtil.buildIndex(level);
            float heat = heat(level, Vec3.atBottomCenterOf(center.east(2)));
            level.setBlock(center, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            check(helper, heat > 2.0f, "%s gives %.2f", state, heat);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY, batch = "ships8")
    public static void searchTime(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        BlockPos center = workspace(helper, 220);
        TemperatureTestUtil.buildIndex(level);
        Random random = new Random(5);
        try (TestShip ship = new TestShip(level, center, Blocks.CAMPFIRE.defaultBlockState()))
        {
            ship.turn(randomTurn(random, 0.4));
            for (String place : List.of("aboard", "outside", "far away"))
            {
                Vec3 feet = place.equals("aboard") ? ship.point(0.3, -1.5, 0.3) : Vec3.atBottomCenterOf(center.offset(place.equals("outside") ? 6 : 200, 0, 0));
                double best = Double.MAX_VALUE;
                for (int round = 0; round < 40; round++)
                {
                    long start = System.nanoTime();
                    for (int i = 0; i < 100; i++)
                        heat(level, feet);
                    best = Math.min(best, (System.nanoTime() - start) / 1.0e6);
                }
                LegendarySurvivalOverhaul.LOGGER.info("SHIP 100 searches {}: {} ms", place, best);
                check(helper, best < 200.0, "Too slow %s: %.1f ms", place, best);
            }
        }
        helper.succeed();
    }
}

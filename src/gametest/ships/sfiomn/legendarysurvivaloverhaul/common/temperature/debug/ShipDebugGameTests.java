package sfiomn.legendarysurvivaloverhaul.common.temperature.debug;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Vector3f;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.ships.ShipPose;
import sfiomn.legendarysurvivaloverhaul.common.ships.Ships;
import sfiomn.legendarysurvivaloverhaul.common.temperature.ShipGameTests.TestShip;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureTestUtil;
import sfiomn.legendarysurvivaloverhaul.network.payloads.TemperatureDebugViewPayload;

/**
 * What the "/temperature debug" views send about ships.
 */
@GameTestHolder(LegendarySurvivalOverhaul.MOD_ID)
@PrefixGameTestTemplate(false)
public class ShipDebugGameTests
{
    private static DebugMarker find(TemperatureDebugViewPayload view, BlockPos pos)
    {
        return view.markers().stream().filter(marker -> marker.pos() == pos.asLong()).findFirst().orElse(null);
    }

    private static TemperatureDebugViewPayload heatmap(ServerLevel level, Vec3 feet)
    {
        HeatmapScan scan = new HeatmapScan();
        BlockPos pos = BlockPos.containing(feet);
        for (int i = 0; i < 400; i++)
            scan.tick(level, pos, feet);
        return scan.payload(level, pos, feet);
    }

    @GameTest(template = "empty", batch = "shipsDebug")
    public static void viewsShowShips(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        BlockPos center = helper.absolutePos(BlockPos.ZERO).atY(220);
        TemperatureTestUtil.buildIndex(level);
        try (TestShip ship = new TestShip(level, center, Blocks.CAMPFIRE.defaultBlockState()))
        {
            ship.moveTo(Vec3.atCenterOf(center), new Quaterniond().rotateYXZ(0.7, 0.2, 0.1));
            BlockPos campfire = ship.block(-1, -1, 0);
            Vec3 aboard = ship.point(0.3, -1.5, 0.3);
            Vec3 outside = Vec3.atCenterOf(center.offset(6, -2, 0));

            DebugMarker source = find(TemperatureDebugViews.sources(level, BlockPos.containing(aboard), aboard), campfire);
            helper.assertTrue(source != null && source.active(), "Campfire next to the player aboard: " + source);
            source = find(TemperatureDebugViews.sources(level, BlockPos.containing(outside), outside), campfire);
            helper.assertTrue(source != null && !source.active(), "Campfire behind the hull: " + source);

            DebugMarker section = find(TemperatureDebugViews.system(level, center), new BlockPos(campfire.getX() & ~15, campfire.getY() & ~15, campfire.getZ() & ~15));
            helper.assertTrue(section != null && section.detail() == 1, "Section of the campfire: " + section);

            // The floor of the cabin for a player in it, the deck for a player outside
            DebugMarker floor = find(heatmap(level, aboard), ship.block(1, -1, 1));
            helper.assertTrue(floor != null && floor.value() > 5.0f, "Floor of the cabin: " + floor);
            DebugMarker deck = find(heatmap(level, outside), ship.block(0, 3, 0));
            helper.assertTrue(deck != null && deck.value() == 0.0f, "Deck from outside: " + deck);

            // Drawn the same way as the ship's blocks are placed
            ShipPose pose = Ships.ownerOf(level, campfire);
            Vec3 corner = Vec3.atLowerCornerOf(campfire);
            Vector3f drawn = new Matrix4f(pose.rotation()).transformPosition(new Vector3f(1.0f, 2.0f, 3.0f));
            Vec3 expected = pose.toWorld(corner.add(1.0, 2.0, 3.0)).subtract(pose.toWorld(corner));
            helper.assertTrue(expected.distanceTo(new Vec3(drawn)) < 1.0e-3, "Rotation " + drawn + ", expected " + expected);
        }
        helper.succeed();
    }
}

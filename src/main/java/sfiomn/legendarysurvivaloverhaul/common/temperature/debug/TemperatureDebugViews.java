package sfiomn.legendarysurvivaloverhaul.common.temperature.debug;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import sfiomn.legendarysurvivaloverhaul.common.hotspring.HotSpring;
import sfiomn.legendarysurvivaloverhaul.common.hotspring.HotSpringManager;
import sfiomn.legendarysurvivaloverhaul.common.hotspring.WaterRegion;
import sfiomn.legendarysurvivaloverhaul.common.ships.ShipPose;
import sfiomn.legendarysurvivaloverhaul.common.ships.Ships;
import sfiomn.legendarysurvivaloverhaul.common.temperature.LegacyBlockInfluenceCalculator;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.SourceFalloff;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureIndexManager;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureProfile;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureProfileRegistry;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureSourceIndex;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.WorldSourceScan;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.network.payloads.TemperatureDebugViewPayload;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Collects the markers of the source and system debug views around a position.
 */
final class TemperatureDebugViews
{
    private static final int SOURCE_RADIUS = 24;
    private static final int SECTION_RADIUS = 64;
    private static final int SPRING_RADIUS = 32;
    private static final int MAX_MARKERS = 2000;
    private static final LegacyBlockInfluenceCalculator LEGACY_CALCULATOR = new LegacyBlockInfluenceCalculator();

    private TemperatureDebugViews()
    {
    }

    private static int distance(BlockPos center, int x, int y, int z)
    {
        return Math.max(Math.abs(x - center.getX()), Math.max(Math.abs(y - center.getY()), Math.abs(z - center.getZ())));
    }

    static TemperatureDebugViewPayload sources(ServerLevel level, BlockPos center, Vec3 exact)
    {
        List<DebugMarker> markers = new ArrayList<>();
        LongSet counted = new LongOpenHashSet();
        TemperatureSourceIndex index = TemperatureIndexManager.getIndex(level);
        SourceFalloff falloff = TemperatureIndexManager.openFalloffAt(level, center);
        boolean walls = Config.Baked.indexedWallsBlockHeat;

        // Near ships the legacy engine isn't used
        if (index != null || TemperatureIndexManager.isNearShip(level, center))
        {
            TemperatureIndexManager.querySources(level, center, exact, (x, y, z, profile, weight) -> counted.add(BlockPos.asLong(x, y, z)));
        } else
        {
            LEGACY_CALCULATOR.visitSpread(level, center, (spreadPoint, temperature) -> {
                if (temperature != 0.0f)
                    counted.add(spreadPoint.position().asLong());
            });
        }

        if (index != null)
        {
            // What the index holds rather than what's in the world, so a source it missed can be noticed
            index.forEachSource(center.getX(), center.getY(), center.getZ(), SOURCE_RADIUS, (x, y, z, profile) ->
                    markers.add(source(center, x, y, z, profile, falloff, walls, counted)));
        } else
        {
            scanWorldSources(level, center, counted, markers);
        }

        // The sources of the ships aren't in the index
        for (ShipPose ship : Ships.intersecting(level, new AABB(exact, exact).inflate(SOURCE_RADIUS)))
        {
            BlockPos shipCenter = ship.blockAt(exact);
            WorldSourceScan.forEachSource(level, shipCenter, SOURCE_RADIUS, (x, y, z, profile) -> {
                if (distance(shipCenter, x, y, z) <= SOURCE_RADIUS)
                    markers.add(source(shipCenter, x, y, z, profile, falloff, walls, counted));
            });
        }
        return payload(level, TemperatureDebugMode.SOURCES, index != null, center, markers);
    }

    private static DebugMarker source(BlockPos center, int x, int y, int z, TemperatureProfile profile, SourceFalloff falloff, boolean walls, LongSet counted)
    {
        long pos = BlockPos.asLong(x, y, z);
        boolean counts = walls ? counted.contains(pos) : falloff.weight(x - center.getX(), y - center.getY(), z - center.getZ(), profile.radius()) > 0.0f;
        return new DebugMarker(pos, profile.strength(), falloff.reach(profile.radius()), counts);
    }

    /**
     * The legacy engine keeps no source: look for them in the loaded chunks.
     */
    private static void scanWorldSources(ServerLevel level, BlockPos center, LongSet counted, List<DebugMarker> markers)
    {
        SectionPos min = SectionPos.of(center.offset(-SOURCE_RADIUS, -SOURCE_RADIUS, -SOURCE_RADIUS));
        SectionPos max = SectionPos.of(center.offset(SOURCE_RADIUS, SOURCE_RADIUS, SOURCE_RADIUS));
        int minSectionY = Math.max(min.y(), level.getMinSection());
        int maxSectionY = Math.min(max.y(), level.getMaxSection() - 1);

        for (int sectionX = min.x(); sectionX <= max.x(); sectionX++)
        {
            for (int sectionZ = min.z(); sectionZ <= max.z(); sectionZ++)
            {
                LevelChunk chunk = level.getChunkSource().getChunkNow(sectionX, sectionZ);
                if (chunk == null)
                    continue;
                for (int sectionY = minSectionY; sectionY <= maxSectionY; sectionY++)
                {
                    LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(sectionY));
                    if (section.hasOnlyAir() || !section.maybeHas(state -> TemperatureProfileRegistry.profileOf(state) >= 0))
                        continue;
                    for (int i = 0; i < 4096; i++)
                    {
                        int profileId = TemperatureProfileRegistry.profileOf(section.getBlockState(i & 15, i >> 8, (i >> 4) & 15));
                        if (profileId < 0)
                            continue;
                        int x = (sectionX << 4) + (i & 15);
                        int y = (sectionY << 4) + (i >> 8);
                        int z = (sectionZ << 4) + ((i >> 4) & 15);
                        if (distance(center, x, y, z) > SOURCE_RADIUS)
                            continue;
                        TemperatureProfile profile = TemperatureProfileRegistry.get(profileId);
                        long pos = BlockPos.asLong(x, y, z);
                        markers.add(new DebugMarker(pos, profile.strength(), 0, counted.contains(pos)));
                    }
                }
            }
        }
    }

    static TemperatureDebugViewPayload system(ServerLevel level, BlockPos center)
    {
        List<DebugMarker> markers = new ArrayList<>();
        TemperatureSourceIndex index = TemperatureIndexManager.getIndex(level);
        if (index != null)
        {
            index.forEachSection(center.getX(), center.getY(), center.getZ(), SECTION_RADIUS, (sectionX, sectionY, sectionZ, sourceCount, dense) ->
                    markers.add(new DebugMarker(BlockPos.asLong(sectionX << 4, sectionY << 4, sectionZ << 4), 0.0f, sourceCount, dense)));

            // Not indexed but scanned at each search
            Vec3 point = Vec3.atCenterOf(center);
            for (ShipPose ship : Ships.intersecting(level, new AABB(point, point).inflate(SECTION_RADIUS)))
            {
                Long2IntOpenHashMap counts = new Long2IntOpenHashMap();
                WorldSourceScan.forEachSource(level, ship.blockAt(point), SECTION_RADIUS, (x, y, z, profile) -> counts.addTo(BlockPos.asLong(x & ~15, y & ~15, z & ~15), 1));
                counts.forEach((pos, count) -> markers.add(new DebugMarker(pos, 0.0f, count, false)));
            }
        } else
        {
            float maxCapacity = Math.max(1, LegacyBlockInfluenceCalculator.tempInfluenceMaximumDist());
            LEGACY_CALCULATOR.visitSpread(level, center, (spreadPoint, temperature) ->
                    markers.add(new DebugMarker(spreadPoint.position().asLong(), Math.max(0.0f, (float) spreadPoint.spreadCapacity() / maxCapacity), 0, false)));
        }
        return payload(level, TemperatureDebugMode.SYSTEM, index != null, center, markers);
    }

    /**
     * The hot stones and the top of the water of the springs around. The top rather than the surface the steam uses, which a spring
     * under a roof doesn't have.
     */
    static TemperatureDebugViewPayload springs(ServerLevel level, BlockPos center)
    {
        List<DebugMarker> markers = new ArrayList<>();
        float steamTemperature = (float) Config.Baked.hotSpringSteamTemperature;
        for (HotSpring spring : HotSpringManager.getSprings(level))
        {
            if (!spring.isNear(center.getX(), center.getY(), center.getZ(), SPRING_RADIUS))
                continue;

            for (LongIterator stones = spring.stones().iterator(); stones.hasNext(); )
                markers.add(new DebugMarker(stones.nextLong(), spring.heat(), spring.waterBlocks(), true));

            WaterRegion water = spring.water();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            water.forEach((x, y, z) -> {
                if (water.contains(x, y + 1, z) || distance(center, x, y, z) > SPRING_RADIUS)
                    return;
                // Springs sharing water add up
                float temperature = HotSpringManager.temperatureAt(level, pos.set(x, y, z));
                markers.add(new DebugMarker(pos.asLong(), temperature, temperature >= steamTemperature ? 1 : 0, false));
            });
        }
        HotSpringManager.forEachPendingStone(level, stone -> markers.add(new DebugMarker(stone, 0.0f, -1, true)));
        return payload(level, TemperatureDebugMode.SPRINGS, TemperatureIndexManager.getIndex(level) != null, center, markers);
    }

    private static TemperatureDebugViewPayload payload(ServerLevel level, TemperatureDebugMode mode, boolean indexed, BlockPos center, List<DebugMarker> markers)
    {
        int total = markers.size();
        if (total > MAX_MARKERS)
        {
            // Keep the nearest ones
            markers.sort(Comparator.comparingDouble(marker -> center.distSqr(Ships.toWorld(level, BlockPos.of(marker.pos())))));
            markers = new ArrayList<>(markers.subList(0, MAX_MARKERS));
        }
        return new TemperatureDebugViewPayload(mode, true, indexed, total, markers);
    }
}

package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

import org.junit.jupiter.api.Test;
import sfiomn.legendarysurvivaloverhaul.common.temperature.BlockInfluenceShaping;
import sfiomn.legendarysurvivaloverhaul.util.EnumUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TemperatureSourceIndexTest
{
    private record Source(int x, int y, int z)
    {
    }

    /**
     * Naive reference: every source of every profile, checked one by one.
     */
    private static final class Oracle
    {
        final Map<Source, Integer> sources = new HashMap<>();

        void set(int x, int y, int z, int profileId)
        {
            if (profileId < 0)
                sources.remove(new Source(x, y, z));
            else
                sources.put(new Source(x, y, z), profileId);
        }

        Map<Integer, Long> query(int x, int y, int z, TemperatureSourceIndex index)
        {
            Map<Integer, Long> counts = new HashMap<>();
            sources.forEach((source, profileId) -> {
                int radius = index.getProfile(profileId).radius();
                if (Math.abs(source.x - x) <= radius && Math.abs(source.y - y) <= radius && Math.abs(source.z - z) <= radius)
                    counts.merge(profileId, 1L, Long::sum);
            });
            return counts;
        }
    }

    private static Map<Integer, Long> toMap(TemperatureQuery query)
    {
        Map<Integer, Long> counts = new HashMap<>();
        for (int i = 0; i < query.profileCount(); i++)
            counts.put(query.profileId(i), query.count(query.profileId(i)));
        return counts;
    }

    private static TemperatureSourceIndex newIndex()
    {
        TemperatureSourceIndex index = new TemperatureSourceIndex();
        index.registerProfile(new TemperatureProfile(0, 12.5f, 3));
        index.registerProfile(new TemperatureProfile(1, 10f, 19));
        index.registerProfile(new TemperatureProfile(2, -4f, 7));
        index.registerProfile(new TemperatureProfile(3, 2f, 0));
        return index;
    }

    @Test
    void matchesNaiveReferenceOnRandomSources()
    {
        Random random = new Random(1234);
        TemperatureSourceIndex index = newIndex();
        Oracle oracle = new Oracle();
        TemperatureQuery query = new TemperatureQuery();

        // Around the origin, so negative coordinates and section borders are crossed
        for (int i = 0; i < 10_000; i++)
        {
            int x = random.nextInt(97) - 48, y = random.nextInt(97) - 48, z = random.nextInt(97) - 48;
            int profileId = random.nextInt(5) - 1;
            index.setPosition(x, y, z, profileId);
            oracle.set(x, y, z, profileId);
        }

        for (int i = 0; i < 2_000; i++)
        {
            int x = random.nextInt(129) - 64, y = random.nextInt(129) - 64, z = random.nextInt(129) - 64;
            index.query(x, y, z, query);
            assertEquals(oracle.query(x, y, z, index), toMap(query), "query at " + x + " " + y + " " + z);
        }
    }

    @Test
    void denseSectionsMatchNaiveReference()
    {
        Random random = new Random(42);
        TemperatureSourceIndex index = newIndex();
        Oracle oracle = new Oracle();
        TemperatureQuery query = new TemperatureQuery();

        // Fill 2 sections almost completely, to use dense buckets, then empty them again to go back to sparse
        for (int pass = 0; pass < 2; pass++)
        {
            for (int x = -16; x < 16; x++)
            {
                for (int y = 0; y < 16; y++)
                {
                    for (int z = 0; z < 16; z++)
                    {
                        int profileId = pass == 0 ? (random.nextInt(10) == 0 ? 1 : 0) : (random.nextInt(50) == 0 ? 2 : -1);
                        index.setPosition(x, y, z, profileId);
                        oracle.set(x, y, z, profileId);
                    }
                }
            }

            for (int i = 0; i < 1_000; i++)
            {
                int x = random.nextInt(65) - 32, y = random.nextInt(49) - 16, z = random.nextInt(49) - 16;
                index.query(x, y, z, query);
                assertEquals(oracle.query(x, y, z, index), toMap(query), "pass " + pass + " query at " + x + " " + y + " " + z);
            }
        }
    }

    @Test
    void bucketsSwitchBetweenSparseAndDense()
    {
        EmitterSection section = new EmitterSection();
        for (int i = 0; i <= EmitterSection.PROMOTE_COUNT; i++)
            section.set(i, 0, true);
        assertInstanceOf(DenseEmitterBucket.class, section.buckets[0]);

        // Between the thresholds it stays dense
        for (int i = EmitterSection.PROMOTE_COUNT; i >= EmitterSection.DEMOTE_COUNT; i--)
            section.set(i, 0, false);
        assertInstanceOf(DenseEmitterBucket.class, section.buckets[0]);

        section.set(EmitterSection.DEMOTE_COUNT - 1, 0, false);
        assertInstanceOf(SparseEmitterBucket.class, section.buckets[0]);
        assertEquals(EmitterSection.DEMOTE_COUNT - 1, section.buckets[0].count());

        for (int i = 0; i < EmitterSection.DEMOTE_COUNT - 1; i++)
            section.set(i, 0, false);
        assertTrue(section.isEmpty());
    }

    @Test
    void denseBucketCountsEveryPosition()
    {
        DenseEmitterBucket dense = new DenseEmitterBucket();
        SparseEmitterBucket sparse = new SparseEmitterBucket();
        for (int index = 0; index < EmitterBucket.SECTION_SIZE; index++)
        {
            assertTrue(dense.set(index, true));
            assertFalse(dense.set(index, true), "setting twice changes nothing");
            sparse.set(index, true);
        }
        assertEquals(4096, dense.count());
        assertEquals(4096, dense.countInBox(0, 15, 0, 15, 0, 15));
        assertEquals(1, dense.countInBox(15, 15, 15, 15, 15, 15));
        assertEquals(16 * 3 * 2, dense.countInBox(0, 15, 4, 6, 9, 10));
        assertEquals(sparse.countInBox(3, 12, 0, 15, 7, 7), dense.countInBox(3, 12, 0, 15, 7, 7));
        assertThrows(IndexOutOfBoundsException.class, () -> dense.set(4096, true));
    }

    @Test
    void positionHoldsOneProfile()
    {
        TemperatureSourceIndex index = newIndex();
        index.setPosition(-1, -1, -1, 0);
        index.setPosition(-1, -1, -1, 2);
        assertEquals(2, index.getProfileAt(-1, -1, -1));

        TemperatureQuery query = new TemperatureQuery();
        index.query(0, 0, 0, query);
        assertEquals(Map.of(2, 1L), toMap(query));

        index.setPosition(-1, -1, -1, -1);
        assertEquals(-1, index.getProfileAt(-1, -1, -1));
        assertEquals(0, index.sectionCount(), "empty sections are removed");
    }

    @Test
    void unloadedChunksAreForgotten()
    {
        TemperatureSourceIndex index = newIndex();
        index.setSource(5, -40, 5, 1, true);
        index.setSource(5, 100, 5, 1, true);
        index.setSource(-5, 0, 5, 1, true);
        assertEquals(3, index.sectionCount());

        index.removeChunk(0, 0, -4, 19);
        assertEquals(1, index.sectionCount());
        assertEquals(1, index.getProfileAt(-5, 0, 5));
    }

    @Test
    void sectionKeysMatchMinecraftPacking()
    {
        // SectionPos.asLong(1, -2, -3), computed by hand from its bit layout
        long expected = (1L << 42) | (-2L & 0xFFFFFL) | ((-3L & 0x3FFFFFL) << 20);
        assertEquals(expected, TemperatureSourceIndex.sectionKey(1, -2, -3));
    }

    @Test
    void aggregationModes()
    {
        TemperatureSourceIndex index = newIndex();
        List<int[]> sources = new ArrayList<>();
        // 3 lava like sources (12.5), 1 campfire like source (10), 2 cold sources (-4), all close to the origin
        sources.add(new int[]{1, 0, 0, 0});
        sources.add(new int[]{2, 0, 0, 0});
        sources.add(new int[]{0, 1, 0, 0});
        sources.add(new int[]{0, 0, 5, 1});
        sources.add(new int[]{0, 3, 0, 2});
        sources.add(new int[]{0, -3, 0, 2});
        for (int[] source : sources)
            index.setSource(source[0], source[1], source[2], source[3], true);

        TemperatureQuery query = new TemperatureQuery();
        index.query(0, 0, 0, query);

        float hotTotal = 3 * 12.5f + 10f;
        float coldTotal = 2 * -4f;
        assertEquals(hotTotal + coldTotal, SourceAggregator.aggregate(query, index::getProfile, EnumUtil.SourceAggregation.RAW_SUM, 0), 1e-4);
        assertEquals(20f, SourceAggregator.aggregate(query, index::getProfile, EnumUtil.SourceAggregation.SATURATING, 20f), 1e-4);
        assertEquals(BlockInfluenceShaping.shape(12.5f, hotTotal, -4f, coldTotal),
                SourceAggregator.aggregate(query, index::getProfile, EnumUtil.SourceAggregation.LEGACY_SHAPED, 0), 1e-4);
    }

    @Test
    void traversalVisitsTheSourcesInTheCube()
    {
        TemperatureSourceIndex index = newIndex();
        Map<Source, Integer> expected = new HashMap<>();
        Map<Source, Integer> sectionCounts = new HashMap<>();
        Random random = new Random(7);
        for (int i = 0; i < 3000; i++)
        {
            Source source = new Source(random.nextInt(80) - 40, random.nextInt(80) - 40, random.nextInt(80) - 40);
            int profileId = random.nextInt(2);
            if (index.getProfileAt(source.x, source.y, source.z) >= 0)
                continue;
            index.setPosition(source.x, source.y, source.z, profileId);
            sectionCounts.merge(new Source(source.x >> 4, source.y >> 4, source.z >> 4), 1, Integer::sum);
            if (Math.abs(source.x + 5) <= 20 && Math.abs(source.y - 3) <= 20 && Math.abs(source.z) <= 20)
                expected.put(source, profileId);
        }

        Map<Source, Integer> visited = new HashMap<>();
        index.forEachSource(-5, 3, 0, 20, (x, y, z, profile) -> assertNull(visited.put(new Source(x, y, z), profile.id())));
        assertEquals(expected, visited);

        Map<Source, Integer> visitedSections = new HashMap<>();
        index.forEachSection(0, 0, 0, 48, (x, y, z, count, dense) -> {
            visitedSections.put(new Source(x, y, z), count);
            assertFalse(dense);
        });
        assertEquals(sectionCounts, visitedSections);

        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                index.setPosition(x + 160, 0, z, 0);
        boolean[] dense = new boolean[1];
        index.forEachSection(165, 5, 5, 1, (x, y, z, count, isDense) -> dense[0] = isDense && count == 256);
        assertTrue(dense[0]);
    }

    @Test
    void sourcesFadeWithDistance()
    {
        SourceFalloff legacy = new SourceFalloff(EnumUtil.DistanceFalloff.LEGACY_CURVE, 1.0, 1.0);
        SourceFalloff linear = new SourceFalloff(EnumUtil.DistanceFalloff.LINEAR, 1.0, 1.0);
        for (SourceFalloff falloff : List.of(legacy, linear))
        {
            assertEquals(1.0f, falloff.weight(0, 0, 0, 0), "radius 0 only counts at its position");
            assertEquals(1.0f, falloff.weight(1, 0, 0, 19));
            assertEquals(1.0f, falloff.weight(0, 2, 0, 19), "touching the head");
            assertEquals(0.0f, falloff.weight(20, 0, 0, 19));
            assertEquals(0.0f, falloff.weight(15, 15, 0, 19), "a sphere, not a cube");
            for (int distance = 2; distance <= 19; distance++)
            {
                float weight = falloff.weight(distance, 0, 0, 19);
                assertTrue(weight > 0.0f && weight < falloff.weight(distance - 1, 0, 0, 19), "distance " + distance);
            }
        }
        assertEquals(Math.sqrt(10.0 / 19.0), legacy.weight(0, 0, 10, 19), 1e-6);
        assertEquals(10.0 / 19.0, linear.weight(0, -10, 0, 19), 1e-6);

        SourceFalloff outside = new SourceFalloff(EnumUtil.DistanceFalloff.LEGACY_CURVE, 2.0, 1.0 / 0.75);
        assertEquals(9, outside.reach(19));
        assertTrue(outside.weight(9, 0, 0, 19) > 0.0f);
        assertEquals(0.0f, outside.weight(10, 0, 0, 19));
        assertTrue(outside.weight(0, 7, 0, 19) < outside.weight(0, -6, 0, 19), "sources above reach less");
    }

    @Test
    void fadingMatchesNaiveReferenceAtAnyHeight()
    {
        // Lowest and highest blocks a custom dimension can have, and the usual range
        for (int centerY : new int[]{-2032, -64, 64, 319, 2031})
        {
            Random random = new Random(centerY);
            TemperatureSourceIndex index = newIndex();
            Map<Source, Integer> sources = new HashMap<>();
            for (int i = 0; i < 4000; i++)
            {
                Source source = new Source(random.nextInt(61) - 30, centerY + random.nextInt(61) - 30, random.nextInt(61) - 30);
                int profileId = random.nextInt(4);
                index.setPosition(source.x, source.y, source.z, profileId);
                sources.put(source, profileId);
            }

            TemperatureQuery query = new TemperatureQuery();
            for (SourceFalloff falloff : List.of(SourceFalloff.NONE, new SourceFalloff(EnumUtil.DistanceFalloff.LINEAR, 1.0, 1.0),
                    new SourceFalloff(EnumUtil.DistanceFalloff.LEGACY_CURVE, 2.0, 1.0 / 0.75)))
            {
                for (int i = 0; i < 50; i++)
                {
                    int x = random.nextInt(41) - 20, y = centerY + random.nextInt(41) - 20, z = random.nextInt(41) - 20;
                    double[] weights = new double[4];
                    float[] maxWeights = new float[4];
                    sources.forEach((source, profileId) -> {
                        float weight = falloff.weight(source.x - x, source.y - y, source.z - z, index.getProfile(profileId).radius());
                        weights[profileId] += weight;
                        maxWeights[profileId] = Math.max(maxWeights[profileId], weight);
                    });
                    index.query(x, y, z, falloff, query);
                    for (int profileId = 0; profileId < 4; profileId++)
                    {
                        assertEquals(weights[profileId], query.weight(profileId), 1e-2);
                        assertEquals(maxWeights[profileId], query.maxWeight(profileId));
                    }
                }
            }
        }
    }

    @Test
    void invalidProfilesAreRejected()
    {
        assertThrows(IllegalArgumentException.class, () -> new TemperatureProfile(0, Float.NaN, 3));
        assertThrows(IllegalArgumentException.class, () -> new TemperatureProfile(0, 1f, TemperatureProfile.MAX_RADIUS + 1));
        TemperatureSourceIndex index = newIndex();
        assertThrows(IllegalArgumentException.class, () -> index.setSource(0, 0, 0, 9, true));
        assertThrows(IllegalArgumentException.class, () -> index.registerProfile(new TemperatureProfile(0, 1f, 1)));
    }
}

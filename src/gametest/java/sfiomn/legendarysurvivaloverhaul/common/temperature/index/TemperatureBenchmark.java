package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.server.ServerStartedEvent;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.temperature.LegacyBlockInfluenceCalculator;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.util.EnumUtil;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.ToDoubleFunction;

/**
 * Compares the legacy and indexed engines in larger and larger worlds. Run it with {@code gradlew runGameTestServer -Pbenchmark},
 * the results are in the log and in {@code runs/gameTestServer/benchmarks}.
 * <p>
 * The engines take turns at each round and get the same warm up, at the same positions. Only the search of the source blocks is
 * measured, for positions where players could be, not the whole temperature nor real players.
 */
@Mod.EventBusSubscriber(modid = LegendarySurvivalOverhaul.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TemperatureBenchmark
{
    private static final int PLAYERS = 100;
    private static final int WARM_UP_ROUNDS = 60;
    private static final int ROUNDS = 41;
    private static final int COMPARED_POSITIONS = 4000;
    // Away from the spawn and the other tests
    private static final int OVERWORLD_CENTER = 2000;

    // Keeps the JIT from removing the searches
    private static double sink;

    private final List<String> csv = new ArrayList<>();

    private record Times(double median, double worst)
    {
        static Times of(double[] times)
        {
            Arrays.sort(times);
            return new Times(times[times.length / 2], times[times.length - 1]);
        }
    }

    private TemperatureBenchmark()
    {
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event)
    {
        if (!Boolean.getBoolean("lso.benchmark"))
            return;

        EnumUtil.BlockTemperatureEngine engine = Config.Baked.blockTemperatureEngine;
        boolean walls = Config.Baked.indexedWallsBlockHeat;
        try
        {
            Config.Baked.blockTemperatureEngine = EnumUtil.BlockTemperatureEngine.INDEXED;
            new TemperatureBenchmark().run(event.getServer().overworld(), event.getServer().getLevel(Level.NETHER));
        } catch (Exception e)
        {
            LegendarySurvivalOverhaul.LOGGER.error("Temperature benchmark failed", e);
        } finally
        {
            Config.Baked.blockTemperatureEngine = engine;
            Config.Baked.indexedWallsBlockHeat = walls;
            TemperatureProfileRegistry.invalidate();
        }
    }

    private void run(ServerLevel overworld, ServerLevel nether) throws Exception
    {
        csv.add("world,chunks,sources,legacy_ms,legacy_worst_ms,indexed_ms,indexed_worst_ms,no_walls_ms,no_walls_worst_ms,legacy_heat,indexed_heat,"
                + "index_ticks,index_total_ms,index_worst_tick_ms,upkeep_ms_per_tick,legacy_ms_per_tick,indexed_ms_per_tick,reduction");
        // Not kept: the first world always pays for the JIT
        measure("warm up", overworld, OVERWORLD_CENTER, new int[]{4}, true);
        csv.remove(csv.size() - 1);

        measure("overworld", overworld, OVERWORLD_CENTER, new int[]{6, 12, 24}, true);
        if (nether != null)
        {
            measure("nether", nether, 0, new int[]{6, 12, 20}, false);
            Random random = new Random(99);
            List<BlockPos> positions = new ArrayList<>();
            for (int i = 0; i < COMPARED_POSITIONS; i++)
                positions.add(randomPlayer(nether, random, 0, 20));
            LegendarySurvivalOverhaul.LOGGER.info("BENCHMARK nether accuracy: {}", TemperatureTestUtil.compare(nether, positions));
        }
        write();
    }

    private void measure(String name, ServerLevel level, int centerChunk, int[] radii, boolean campfires) throws Exception
    {
        LegacyBlockInfluenceCalculator legacy = new LegacyBlockInfluenceCalculator();
        Random random = new Random(42);
        List<BlockPos> placed = new ArrayList<>();
        int loaded = -1;
        for (int radius : radii)
        {
            for (int x = -radius; x <= radius; x++)
            {
                for (int z = -radius; z <= radius; z++)
                {
                    if (Math.max(Math.abs(x), Math.abs(z)) <= loaded)
                        continue;
                    level.getChunk(centerChunk + x, centerChunk + z);
                    if (campfires && random.nextInt(3) == 0)
                        placed.add(placeCampfire(level, ((centerChunk + x) << 4) + random.nextInt(16), ((centerChunk + z) << 4) + random.nextInt(16)));
                }
            }
            loaded = radius;

            TemperatureTestUtil.IndexBuild build = TemperatureTestUtil.buildIndex(level);
            long[] sources = new long[1];
            int center = (centerChunk << 4) + 8;
            TemperatureIndexManager.getIndex(level).forEachSection(center, 64, center, (radius + 1) * 16 + level.getHeight(), (x, y, z, count, dense) -> sources[0] += count);

            List<BlockPos> players = new ArrayList<>();
            for (int i = 0; i < PLAYERS; i++)
                players.add(randomPlayer(level, random, centerChunk, radius));

            Times[] times = time(players, List.of(
                    pos -> legacy.calculate(level, pos),
                    pos -> query(level, pos, true),
                    pos -> query(level, pos, false)));
            Config.Baked.indexedWallsBlockHeat = true;
            TemperatureTestUtil.Comparison heat = TemperatureTestUtil.compare(level, players);
            double upkeep = upkeep(level, centerChunk);

            double legacyPerTick = times[0].median / Config.Baked.tempTickTime;
            int interval = Config.Baked.blockTemperatureRefreshInterval > 0 ? Config.Baked.blockTemperatureRefreshInterval : Config.Baked.tempTickTime;
            double indexedPerTick = times[1].median / interval + upkeep;
            int chunks = (2 * radius + 1) * (2 * radius + 1);

            csv.add(String.format(Locale.ROOT, "%s,%d,%d,%.3f,%.3f,%.3f,%.3f,%.4f,%.4f,%.3f,%.3f,%d,%.1f,%.2f,%.4f,%.4f,%.4f,%.4f",
                    name, chunks, sources[0], times[0].median, times[0].worst, times[1].median, times[1].worst, times[2].median, times[2].worst,
                    heat.legacyAverage(), heat.indexedAverage(), build.ticks(), build.total(), build.worstTick(), upkeep,
                    legacyPerTick, indexedPerTick, 1 - indexedPerTick / legacyPerTick));
            LegendarySurvivalOverhaul.LOGGER.info(String.format(Locale.ROOT,
                    "BENCHMARK %s, %d chunks, %d sources, %d players: legacy %.2f ms (worst %.2f), indexed %.2f ms (worst %.2f), without walls %.3f ms"
                            + " | per tick: %.3f -> %.3f ms (-%.1f%%) | heat %.2f -> %.2f | index: %d ticks, %.1f ms, worst tick %.2f ms, upkeep %.4f ms per tick",
                    name, chunks, sources[0], PLAYERS, times[0].median, times[0].worst, times[1].median, times[1].worst, times[2].median,
                    legacyPerTick, indexedPerTick, (1 - indexedPerTick / legacyPerTick) * 100, heat.legacyAverage(), heat.indexedAverage(),
                    build.ticks(), build.total(), build.worstTick(), upkeep));
        }
        // The same world at the next run
        for (BlockPos pos : placed)
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static float query(ServerLevel level, BlockPos pos, boolean walls)
    {
        Config.Baked.indexedWallsBlockHeat = walls;
        return TemperatureIndexManager.query(level, pos);
    }

    /** @return for each search, the time in ms of a round of every player */
    private static Times[] time(List<BlockPos> players, List<ToDoubleFunction<BlockPos>> searches)
    {
        double[][] times = new double[searches.size()][ROUNDS];
        for (int round = -WARM_UP_ROUNDS; round < ROUNDS; round++)
        {
            for (int search = 0; search < searches.size(); search++)
            {
                ToDoubleFunction<BlockPos> function = searches.get(search);
                long start = System.nanoTime();
                for (BlockPos player : players)
                    sink += function.applyAsDouble(player);
                if (round >= 0)
                    times[search][round] = (System.nanoTime() - start) / 1.0e6;
            }
        }
        return Arrays.stream(times).map(Times::of).toArray(Times[]::new);
    }

    /** @return the time in ms per tick to scan again the sections around players, done all the time by the index */
    private static double upkeep(ServerLevel level, int centerChunk) throws ReflectiveOperationException
    {
        var levels = TemperatureIndexManager.class.getDeclaredField("LEVELS");
        levels.setAccessible(true);
        Object levelIndex = ((Map<?, ?>) levels.get(null)).get(level);
        Method scan = TemperatureIndexManager.class.getDeclaredMethod("scanSection", levelIndex.getClass(), long.class);
        scan.setAccessible(true);

        Random random = new Random(1);
        int ticks = 3000;
        long start = 0;
        for (int tick = -ticks; tick < ticks; tick++)
        {
            if (tick == 0)
                start = System.nanoTime();
            for (int i = 0; i < Config.Baked.indexReconcileSectionsPerTick; i++)
                scan.invoke(null, levelIndex, SectionPos.asLong(centerChunk + random.nextInt(9) - 4, 1 + random.nextInt(5), centerChunk + random.nextInt(9) - 4));
        }
        return (System.nanoTime() - start) / 1.0e6 / ticks;
    }

    private static BlockPos placeCampfire(ServerLevel level, int x, int z)
    {
        BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
        level.setBlock(pos, Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_CLIENTS);
        return pos;
    }

    /** @return a position with room for a player standing on a full block */
    private static BlockPos randomPlayer(ServerLevel level, Random random, int centerChunk, int radius)
    {
        int size = (2 * radius + 1) * 16;
        int min = (centerChunk - radius) << 4;
        for (int tries = 0; tries < 10000; tries++)
        {
            int x = min + random.nextInt(size), z = min + random.nextInt(size);
            int y = level.dimensionType().hasCeiling() ? 32 + random.nextInt(80) : level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            BlockPos pos = new BlockPos(x, y, z);
            if (level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir() && level.getBlockState(pos.below()).isSolidRender(level, pos.below()))
                return pos;
        }
        throw new IllegalStateException("No room for a player");
    }

    private void write() throws IOException
    {
        Path file = Path.of("benchmarks", "temperature-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")) + ".csv");
        Files.createDirectories(file.getParent());
        Files.write(file, csv);
        LegendarySurvivalOverhaul.LOGGER.info("BENCHMARK results written to {} (checksum {})", file.toAbsolutePath(), sink);
    }
}

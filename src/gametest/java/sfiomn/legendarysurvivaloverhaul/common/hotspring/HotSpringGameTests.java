package sfiomn.legendarysurvivaloverhaul.common.hotspring;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.registry.BlockRegistry;
import sfiomn.legendarysurvivaloverhaul.registry.TemperatureModifierRegistry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The hot springs: what a hot stone heats, how it follows the blocks changing, its limit and what it costs.
 * They are built high above the test structures, in stone or glass so the water stays where it is.
 */
@GameTestHolder(LegendarySurvivalOverhaul.MOD_ID)
@PrefixGameTestTemplate(false)
public class HotSpringGameTests
{
    private static final String EMPTY = "empty";
    // Campfire and magma block in the temperature blocks of the mod
    private static final float CAMPFIRE = 10.0f, MAGMA = 12.0f;

    private static void check(GameTestHelper helper, boolean condition, String format, Object... args)
    {
        helper.assertTrue(condition, String.format(Locale.ROOT, format, args));
    }

    private static void fill(ServerLevel level, BlockPos from, BlockPos to, BlockState state)
    {
        for (BlockPos pos : BlockPos.betweenClosed(from, to))
            level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static void set(ServerLevel level, BlockPos pos, Block block)
    {
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** The springs heating one of these blocks of water. The tests all run in the same level, each with its own springs. */
    private static List<HotSpring> springsOf(ServerLevel level, BlockPos... water)
    {
        List<HotSpring> springs = new ArrayList<>();
        for (HotSpring spring : HotSpringManager.getSprings(level))
        {
            for (BlockPos pos : water)
            {
                if (spring.contains(pos))
                {
                    springs.add(spring);
                    break;
                }
            }
        }
        return springs;
    }

    private static float temperature(ServerLevel level, BlockPos pos)
    {
        return TemperatureModifierRegistry.HOT_SPRING.get().getWorldInfluence(null, level, pos);
    }

    private static void checkTemperature(GameTestHelper helper, ServerLevel level, String what, BlockPos pos, float expected)
    {
        float temperature = temperature(level, pos);
        check(helper, Math.abs(temperature - expected) < 0.001f, "%s: expected %.1f but got %.1f", what, expected, temperature);
    }

    /**
     * A channel of water in stone, a hot stone with a campfire at one end and one with a magma block at the other:
     * <pre>
     * C H w w w w w H M      (x from 0 to 8)
     * </pre>
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void stonesHeatTheirWaterAndFollowIt(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO).atY(120);
        BlockPos min = origin.offset(-1, -1, -1), max = origin.offset(9, 2, 1);
        Block hotStone = BlockRegistry.HOT_STONE.get();
        int wait = HotSpringManager.REBUILD_INTERVAL + 3;
        BlockPos[] channel = {origin.offset(2, 0, 0), origin.offset(3, 0, 0), origin.offset(5, 0, 0), origin.offset(6, 0, 0)};

        fill(level, min, max, Blocks.STONE.defaultBlockState());
        fill(level, origin.above(), origin.offset(8, 1, 0), Blocks.AIR.defaultBlockState());
        for (int x = 2; x <= 6; x++)
            set(level, origin.offset(x, 0, 0), Blocks.WATER);
        set(level, origin.offset(1, 0, 0), hotStone);
        set(level, origin.offset(7, 0, 0), hotStone);
        set(level, origin, Blocks.CAMPFIRE);
        set(level, origin.offset(8, 0, 0), Blocks.MAGMA_BLOCK);

        helper.startSequence()
                .thenIdle(3)
                .thenExecute(() ->
                {
                    List<HotSpring> springs = springsOf(level, channel);
                    check(helper, springs.size() == 1, "%d springs for one channel", springs.size());
                    check(helper, springs.get(0).stoneCount() == 2 && springs.get(0).waterBlocks() == 5, "The spring has %d stones and %d blocks of water",
                            springs.get(0).stoneCount(), springs.get(0).waterBlocks());
                    for (int x = 2; x <= 6; x++)
                        checkTemperature(helper, level, "Water " + x, origin.offset(x, 0, 0), CAMPFIRE + MAGMA);
                    checkTemperature(helper, level, "Over the water", origin.offset(4, 1, 0), 0.0f);
                    checkTemperature(helper, level, "The hot stone", origin.offset(1, 0, 0), 0.0f);

                    // A heat source going away only changes the heat
                    set(level, origin, Blocks.STONE);
                })
                .thenIdle(2)
                .thenExecute(() ->
                {
                    checkTemperature(helper, level, "Without the campfire", origin.offset(2, 0, 0), MAGMA);
                    // Cut in two: the half of the campfire stone has no heat left
                    set(level, origin.offset(4, 0, 0), Blocks.STONE);
                })
                .thenIdle(wait)
                .thenExecute(() ->
                {
                    check(helper, springsOf(level, channel).size() == 2, "%d springs for the two halves", springsOf(level, channel).size());
                    checkTemperature(helper, level, "Cold half", origin.offset(3, 0, 0), 0.0f);
                    checkTemperature(helper, level, "Hot half", origin.offset(5, 0, 0), MAGMA);
                    checkTemperature(helper, level, "The wall", origin.offset(4, 0, 0), 0.0f);
                    // Joined again, and the campfire is back
                    set(level, origin.offset(4, 0, 0), Blocks.WATER);
                    set(level, origin, Blocks.CAMPFIRE);
                })
                .thenIdle(wait)
                .thenExecute(() ->
                {
                    check(helper, springsOf(level, channel).size() == 1, "%d springs once joined", springsOf(level, channel).size());
                    checkTemperature(helper, level, "Joined", origin.offset(3, 0, 0), CAMPFIRE + MAGMA);
                    // Without its stone a spring is just water
                    set(level, origin.offset(7, 0, 0), Blocks.STONE);
                    set(level, origin.offset(1, 0, 0), Blocks.STONE);
                })
                .thenIdle(wait)
                .thenExecute(() ->
                {
                    check(helper, springsOf(level, channel).isEmpty(), "%d springs without any stone", springsOf(level, channel).size());
                    checkTemperature(helper, level, "No stone", origin.offset(3, 0, 0), 0.0f);
                    fill(level, min, max, Blocks.AIR.defaultBlockState());
                })
                .thenSucceed();
    }

    /** In water larger than the limit, the water closest to the stone is heated. */
    // Changes the limit for every spring, so it runs apart from the other tests
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "hotSpringLimit")
    public static void springIsLimited(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO).atY(140);
        BlockPos min = origin.offset(-2, -1, -1), max = origin.offset(21, 1, 1);
        int limit = Config.Baked.hotSpringMaxBlocks;
        Config.Baked.hotSpringMaxBlocks = 8;

        fill(level, min, max, Blocks.GLASS.defaultBlockState());
        fill(level, origin, origin.offset(20, 0, 0), Blocks.WATER.defaultBlockState());
        set(level, origin.offset(-1, 0, 0), BlockRegistry.HOT_STONE.get());
        set(level, origin.offset(-2, 0, 0), Blocks.MAGMA_BLOCK);

        helper.startSequence()
                .thenIdle(3)
                .thenExecute(() ->
                {
                    Config.Baked.hotSpringMaxBlocks = limit;
                    List<HotSpring> springs = springsOf(level, origin);
                    check(helper, springs.size() == 1 && springs.get(0).waterBlocks() == 8, "%d springs, the first with %d blocks of water",
                            springs.size(), springs.isEmpty() ? 0 : springs.get(0).waterBlocks());
                    checkTemperature(helper, level, "Block 8", origin.offset(7, 0, 0), MAGMA);
                    checkTemperature(helper, level, "Block 9", origin.offset(8, 0, 0), 0.0f);
                    fill(level, min, max, Blocks.AIR.defaultBlockState());
                })
                .thenSucceed();
    }

    /**
     * What the hot springs cost, in the log: searching a full spring of 4096 blocks, asking the temperature, and a block
     * changing next to a spring, in it and far from any.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void springCost(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO).atY(170);
        BlockPos min = origin.offset(-2, -1, -1), max = origin.offset(16, 16, 16);

        fill(level, min, max, Blocks.GLASS.defaultBlockState());
        fill(level, origin, origin.offset(15, 15, 15), Blocks.WATER.defaultBlockState());
        BlockPos stone = origin.offset(-1, 0, 0);
        set(level, stone, BlockRegistry.HOT_STONE.get());
        set(level, origin.offset(-2, 0, 0), Blocks.MAGMA_BLOCK);

        helper.startSequence()
                .thenIdle(3)
                .thenExecute(() ->
                {
                    List<HotSpring> springs = springsOf(level, origin);
                    check(helper, springs.size() == 1 && springs.get(0).waterBlocks() == 4096, "%d springs, the first with %d blocks of water",
                            springs.size(), springs.isEmpty() ? 0 : springs.get(0).waterBlocks());
                    checkTemperature(helper, level, "Far corner", origin.offset(15, 15, 15), MAGMA);

                    double[] searches = new double[60];
                    for (int i = 0; i < searches.length; i++)
                    {
                        long start = System.nanoTime();
                        HotSpring spring = new HotSpringBuilder(level).build(stone, 4096, other -> true);
                        searches[i] = (System.nanoTime() - start) / 1_000_000.0;
                        check(helper, spring.waterBlocks() == 4096, "Searched %d blocks", spring.waterBlocks());
                    }
                    Arrays.sort(searches);

                    int calls = 2_000_000;
                    BlockPos inside = origin.offset(8, 8, 8), far = origin.offset(500, 0, 500);
                    BlockState water = Blocks.WATER.defaultBlockState(), stoneState = Blocks.STONE.defaultBlockState();
                    float sum = 0.0f;
                    for (int warmUp = 0; warmUp < 2; warmUp++)
                    {
                        for (int i = 0; i < calls; i++)
                            sum += HotSpringManager.temperatureAt(level, (i & 1) == 0 ? inside : far);
                    }
                    long start = System.nanoTime();
                    for (int i = 0; i < calls; i++)
                        sum += HotSpringManager.temperatureAt(level, (i & 1) == 0 ? inside : far);
                    double query = (System.nanoTime() - start) / (double) calls;

                    // Stone to stone: a change which leaves the spring as it is
                    start = System.nanoTime();
                    for (int i = 0; i < calls; i++)
                        HotSpringManager.onBlockChanged(level, far, stoneState, water);
                    double changeFar = (System.nanoTime() - start) / (double) calls;
                    BlockPos shell = origin.offset(8, -1, 8);
                    start = System.nanoTime();
                    for (int i = 0; i < calls; i++)
                        HotSpringManager.onBlockChanged(level, shell, stoneState, Blocks.GLASS.defaultBlockState());
                    double changeNear = (System.nanoTime() - start) / (double) calls;

                    LegendarySurvivalOverhaul.LOGGER.info(String.format(Locale.ROOT,
                            "Hot spring cost: search of 4096 blocks median %.3f ms, worst %.3f ms; temperature at a position %.1f ns; block change far from a spring %.1f ns, against a spring %.1f ns (%.0f)",
                            searches[searches.length / 2], searches[searches.length - 1], query, changeFar, changeNear, sum));
                    check(helper, searches[searches.length / 2] < 25.0, "Searching a full spring takes %.3f ms", searches[searches.length / 2]);
                    fill(level, min, max, Blocks.AIR.defaultBlockState());
                })
                .thenSucceed();
    }
}

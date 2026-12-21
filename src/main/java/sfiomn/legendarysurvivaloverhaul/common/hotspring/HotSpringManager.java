package sfiomn.legendarysurvivaloverhaul.common.hotspring;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.TickEvent;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureProfileRegistry;
import sfiomn.legendarysurvivaloverhaul.config.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongConsumer;

/**
 * The hot springs of a level: the water heated through hot stones.
 * <p>
 * Nothing here runs per block or per player each tick. The cost is spread like this:
 * <ul>
 * <li>The hot stones tell when they're loaded and unloaded, the world is never scanned for them.</li>
 * <li>The water of a spring is searched once, see {@link HotSpringBuilder}, then kept as a {@link WaterRegion}. Asking
 * the temperature of a position is a hash lookup per spring of its chunk, usually none.</li>
 * <li>A spring is only searched again when a block changes in or against it, at most every
 * {@link #REBUILD_INTERVAL} ticks, and at most {@link #BUILD_BUDGET} blocks are searched per tick in a level.
 * A heat source changing next to a stone only adds up the heat again, without a search.</li>
 * <li>Block changes elsewhere cost one comparison when there is no hot stone, one hash lookup otherwise.</li>
 * </ul>
 * Keeping the regions per level and telling the ones near a changed block follows the balloon map of Create Aeronautics
 * (BalloonMap and its LevelChunk mixin, by The Simulated Team / The Creators of Aeronautics, MIT license).
 * <p>
 * The server and the client each keep the springs of their own levels, from the blocks they have: the server for the
 * temperature of the players, the client for the steam and the thermometers. Nothing is saved or sent.
 */
@Mod.EventBusSubscriber(modid = LegendarySurvivalOverhaul.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HotSpringManager
{
    /** Ticks between two searches of the same spring, while its water keeps changing (flowing, waves of block updates). */
    public static final int REBUILD_INTERVAL = 10;
    /** Blocks of liquid searched per tick in a level, on top of the first spring of the tick. */
    public static final int BUILD_BUDGET = 8192;

    private static final Direction[] DIRECTIONS = Direction.values();

    // Each map is only used by its own thread
    private static final Map<Level, HotSpringManager> SERVER_LEVELS = new IdentityHashMap<>();
    private static final Map<Level, HotSpringManager> CLIENT_LEVELS = new IdentityHashMap<>();
    // Hot stones loaded on each side: with none, a block change costs a single comparison
    private static volatile int serverStones;
    private static volatile int clientStones;

    private final Level level;
    /** Every loaded hot stone, with its spring: null until it's searched. */
    private final Long2ObjectOpenHashMap<HotSpring> stones = new Long2ObjectOpenHashMap<>();
    /** The springs near each chunk: the ones whose bounds, grown by a block, touch it. */
    private final Long2ObjectOpenHashMap<List<HotSpring>> springsByChunk = new Long2ObjectOpenHashMap<>();
    private final List<HotSpring> springs = new ArrayList<>();
    /** Hot stones waiting for their spring to be searched. */
    private final LongArrayFIFOQueue pendingStones = new LongArrayFIFOQueue();
    private boolean anyChanged;
    private int buildPass;
    private int profileVersion = TemperatureProfileRegistry.version();

    private HotSpringManager(Level level)
    {
        this.level = level;
    }

    private static Map<Level, HotSpringManager> levels(Level level)
    {
        return level.isClientSide ? CLIENT_LEVELS : SERVER_LEVELS;
    }

    private static boolean isOwnThread(Level level)
    {
        return !(level instanceof ServerLevel serverLevel) || serverLevel.getServer().isSameThread();
    }

    @Nullable
    public static HotSpringManager get(Level level)
    {
        return levels(level).get(level);
    }

    /** @return the springs of the level, for the steam and the tests */
    public static List<HotSpring> getSprings(Level level)
    {
        HotSpringManager manager = get(level);
        return manager == null ? Collections.emptyList() : Collections.unmodifiableList(manager.springs);
    }

    /**
     * @return the temperature the hot springs give at a position: the heat of the springs whose water is there, 0 out of
     * the water
     */
    public static float temperatureAt(Level level, BlockPos pos)
    {
        if ((level.isClientSide ? clientStones : serverStones) == 0 || !isOwnThread(level))
            return 0.0f;
        HotSpringManager manager = get(level);
        if (manager == null)
            return 0.0f;

        List<HotSpring> near = manager.springsByChunk.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        if (near == null)
            return 0.0f;

        float temperature = 0.0f;
        for (int i = 0; i < near.size(); i++)
        {
            HotSpring spring = near.get(i);
            if (spring.heat != 0.0f && spring.water.contains(pos.getX(), pos.getY(), pos.getZ()))
                temperature += spring.heat;
        }
        return temperature;
    }

    /**
     * For the debug overlay.
     *
     * @param pendingStones hot stones whose spring isn't searched yet
     */
    public record Stats(int springs, int stones, int pendingStones, int waterBlocks)
    {
    }

    public static Stats getStats(Level level)
    {
        HotSpringManager manager = get(level);
        if (manager == null)
            return new Stats(0, 0, 0, 0);

        int pending = 0, water = 0;
        for (HotSpring spring : manager.stones.values())
        {
            if (spring == null)
                pending++;
        }
        for (HotSpring spring : manager.springs)
            water += spring.water.size();
        return new Stats(manager.springs.size(), manager.stones.size(), pending, water);
    }

    /** The hot stones whose spring isn't searched yet, for the debug view. */
    public static void forEachPendingStone(Level level, LongConsumer consumer)
    {
        HotSpringManager manager = get(level);
        if (manager == null)
            return;
        for (Long2ObjectMap.Entry<HotSpring> entry : manager.stones.long2ObjectEntrySet())
        {
            if (entry.getValue() == null)
                consumer.accept(entry.getLongKey());
        }
    }

    // Hot stones

    public static void addStone(Level level, BlockPos pos)
    {
        if (!isOwnThread(level))
            return;
        HotSpringManager manager = levels(level).computeIfAbsent(level, HotSpringManager::new);
        long packed = pos.asLong();
        if (manager.stones.containsKey(packed))
            return;

        manager.stones.put(packed, null);
        manager.pendingStones.enqueue(packed);
        count(level, 1);
    }

    public static void removeStone(Level level, BlockPos pos)
    {
        if (!isOwnThread(level))
            return;
        HotSpringManager manager = get(level);
        long packed = pos.asLong();
        if (manager == null || !manager.stones.containsKey(packed))
            return;

        HotSpring spring = manager.stones.remove(packed);
        count(level, -1);
        // The other stones of the spring search it again, without this one
        if (spring != null)
            manager.dissolve(spring);
    }

    private static void count(Level level, int change)
    {
        if (level.isClientSide)
            clientStones += change;
        else
            serverStones += change;
    }

    // Block changes

    /**
     * A block changed, anywhere in the level. Called from the chunk itself, so it has to return at once nearly every time.
     */
    public static void onBlockChanged(Level level, BlockPos pos, BlockState oldState, BlockState newState)
    {
        if ((level.isClientSide ? clientStones : serverStones) == 0)
            return;
        if (!isOwnThread(level))
            return;
        HotSpringManager manager = get(level);
        if (manager == null)
            return;
        List<HotSpring> near = manager.springsByChunk.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        if (near == null)
            return;

        // Liquid or hot stone appearing or going away changes the water of a spring, anything else only its heat
        boolean shape = HotSpringBuilder.isSpringFluid(oldState.getFluidState()) != HotSpringBuilder.isSpringFluid(newState.getFluidState())
                || HotSpringBuilder.isHotStone(oldState) != HotSpringBuilder.isHotStone(newState);
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        for (int i = 0; i < near.size(); i++)
        {
            HotSpring spring = near.get(i);
            // Already due for a new search, which also adds up the heat
            if (spring.shapeChanged || !spring.water.isNear(x, y, z, 1))
                continue;

            boolean touchesStone = false;
            boolean touchesWater = spring.water.contains(x, y, z);
            for (Direction direction : DIRECTIONS)
            {
                int neighborX = x + direction.getStepX(), neighborY = y + direction.getStepY(), neighborZ = z + direction.getStepZ();
                touchesStone |= spring.stones.contains(BlockPos.asLong(neighborX, neighborY, neighborZ));
                touchesWater |= shape && spring.water.contains(neighborX, neighborY, neighborZ);
            }

            if (shape && (touchesWater || touchesStone))
            {
                spring.shapeChanged = true;
                manager.anyChanged = true;
            } else if (touchesStone)
            {
                spring.heatChanged = true;
                manager.anyChanged = true;
            }
        }
    }

    // Springs

    private void forEachChunk(HotSpring spring, boolean add)
    {
        WaterRegion water = spring.water;
        for (int chunkX = (water.minX() - 1) >> 4; chunkX <= (water.maxX() + 1) >> 4; chunkX++)
        {
            for (int chunkZ = (water.minZ() - 1) >> 4; chunkZ <= (water.maxZ() + 1) >> 4; chunkZ++)
            {
                long chunk = ChunkPos.asLong(chunkX, chunkZ);
                if (add)
                {
                    springsByChunk.computeIfAbsent(chunk, key -> new ArrayList<>(1)).add(spring);
                } else
                {
                    List<HotSpring> near = springsByChunk.get(chunk);
                    if (near != null && near.remove(spring) && near.isEmpty())
                        springsByChunk.remove(chunk);
                }
            }
        }
    }

    /** Forgets a spring: its stones wait for a new search. */
    private void dissolve(HotSpring spring)
    {
        if (!springs.remove(spring))
            return;
        forEachChunk(spring, false);
        for (LongIterator iterator = spring.stones.iterator(); iterator.hasNext(); )
        {
            long stone = iterator.nextLong();
            if (stones.containsKey(stone))
            {
                stones.put(stone, null);
                pendingStones.enqueue(stone);
            }
        }
    }

    /**
     * A search met a hot stone: it joins the spring being searched, taken from its own spring if it had one, which is then
     * forgotten so that connected springs end up as one. The springs searched in this tick keep their stones, or two
     * springs too large to become one would take each other's stones forever.
     */
    private boolean claim(long stone)
    {
        if (!stones.containsKey(stone))
            return false;
        HotSpring owner = stones.get(stone);
        if (owner == null)
            return true;
        if (owner.buildPass == buildPass)
            return false;

        dissolve(owner);
        return true;
    }

    private void tick()
    {
        // New temperature blocks or config: every heat is out of date
        int version = TemperatureProfileRegistry.version();
        if (version != profileVersion)
        {
            profileVersion = version;
            for (HotSpring spring : springs)
                spring.heatChanged = true;
            anyChanged = true;
        }

        if (anyChanged)
        {
            anyChanged = false;
            long time = level.getGameTime();
            HotSpringBuilder builder = null;
            for (int i = springs.size() - 1; i >= 0; i--)
            {
                HotSpring spring = springs.get(i);
                if (spring.shapeChanged)
                {
                    // Every spring due is forgotten before any is searched again, so the ones now connected become one
                    if (time - spring.builtAt >= REBUILD_INTERVAL)
                        dissolve(spring);
                    else
                        anyChanged = true;
                } else if (spring.heatChanged)
                {
                    if (builder == null)
                        builder = new HotSpringBuilder(level);
                    spring.heat = builder.heat(spring);
                    spring.heatChanged = false;
                }
            }
        }

        if (pendingStones.isEmpty())
            return;

        buildPass++;
        int budget = BUILD_BUDGET;
        int maxBlocks = Math.max(1, Config.Baked.hotSpringMaxBlocks);
        HotSpringBuilder builder = new HotSpringBuilder(level);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        while (budget > 0 && !pendingStones.isEmpty())
        {
            long stone = pendingStones.dequeueLong();
            // Removed since, or already found from another stone
            if (!stones.containsKey(stone) || stones.get(stone) != null)
                continue;

            HotSpring spring = builder.build(pos.set(stone), maxBlocks, this::claim);
            spring.builtAt = level.getGameTime();
            spring.buildPass = buildPass;
            for (LongIterator iterator = spring.stones.iterator(); iterator.hasNext(); )
                stones.put(iterator.nextLong(), spring);
            springs.add(spring);
            forEachChunk(spring, true);
            budget -= spring.water.size() + 1;
        }
    }

    // Events

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END)
            return;
        HotSpringManager manager = get(event.level);
        if (manager != null)
            manager.tick();
    }

    /** A spring which stopped at the edge of the loaded chunks can go on once the next one is there. */
    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event)
    {
        if (!(event.getLevel() instanceof Level level) || (level.isClientSide ? clientStones : serverStones) == 0 || !isOwnThread(level))
            return;
        HotSpringManager manager = get(level);
        if (manager == null)
            return;
        List<HotSpring> near = manager.springsByChunk.get(event.getChunk().getPos().toLong());
        if (near == null)
            return;

        for (HotSpring spring : near)
        {
            if (spring.reachedUnloaded)
            {
                spring.shapeChanged = true;
                manager.anyChanged = true;
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event)
    {
        if (!(event.getLevel() instanceof Level level))
            return;
        HotSpringManager manager = levels(level).remove(level);
        if (manager != null)
            count(level, -manager.stones.size());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event)
    {
        SERVER_LEVELS.clear();
        serverStones = 0;
    }
}

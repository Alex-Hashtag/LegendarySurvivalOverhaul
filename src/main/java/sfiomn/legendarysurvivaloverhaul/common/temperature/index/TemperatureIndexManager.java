package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.TickEvent;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.util.EnumUtil;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Keeps one {@link TemperatureSourceIndex} per server level while the {@link EnumUtil.BlockTemperatureEngine#INDEXED indexed}
 * engine is selected, and keeps it in step with the world:
 * <ul>
 *     <li>chunk load: its sections are queued, then scanned a few per tick ("Index Scan Sections Per Tick"). Sections not scanned
 *     yet count as empty. A section without any source block in its palette is skipped without looking at its blocks.</li>
 *     <li>block change: block updates notifying their neighbors (placing, breaking, fluids, explosions, lit furnaces and campfires)
 *     update the position at once.</li>
 *     <li>reconciliation: the sections around the players are scanned again a few per tick ("Index Reconcile Sections Per Tick")
 *     to catch the changes made without notifying neighbors (pistons, some mods).</li>
 *     <li>chunk unload: its sources are forgotten. Unloaded chunks are never loaded for the temperature.</li>
 *     <li>data pack reload or config change: the index is rebuilt from the loaded chunks.</li>
 * </ul>
 * The index is never saved nor sent to clients, the chunks stay the source of truth. Server thread only.
 */
@Mod.EventBusSubscriber(modid = LegendarySurvivalOverhaul.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TemperatureIndexManager
{
    private static final Predicate<BlockState> IS_SOURCE = state -> TemperatureProfileRegistry.profileOf(state) >= 0;

    private static final Map<ServerLevel, LevelIndex> LEVELS = new IdentityHashMap<>();
    // The client and server threads both query in singleplayer
    private static final ThreadLocal<TemperatureQuery> QUERY = ThreadLocal.withInitial(TemperatureQuery::new);
    private static final ThreadLocal<WallAwareSearch> SEARCH = ThreadLocal.withInitial(WallAwareSearch::new);
    private static final double MIN_REACH = 1.0e-6;
    private static final int READ_SECTION_COST = 32;
    private static final int SKIPPED_SECTION_COST = 1;

    private static final class LevelIndex
    {
        final ServerLevel level;
        // Loaded chunks are always tracked, so the index can be built when the engine is switched on
        final LongOpenHashSet loadedChunks = new LongOpenHashSet();
        final LongArrayFIFOQueue pendingSections = new LongArrayFIFOQueue();
        final LongArrayFIFOQueue reconcileSections = new LongArrayFIFOQueue();
        final LongOpenHashSet reconcileScratch = new LongOpenHashSet();
        TemperatureSourceIndex index;
        int indexVersion;

        LevelIndex(ServerLevel level)
        {
            this.level = level;
        }

        boolean isReady()
        {
            return index != null && indexVersion == TemperatureProfileRegistry.version();
        }
    }

    private TemperatureIndexManager()
    {
    }

    public static boolean isEngineSelected()
    {
        return Config.Baked.blockTemperatureEngine == EnumUtil.BlockTemperatureEngine.INDEXED;
    }

    /**
     * @return the block temperature at a position with the indexed engine, from the index of the level, or from its loaded blocks
     * where there's no index (client, index not built yet). NaN on a thread which can't read the level
     */
    public static float query(Level level, BlockPos pos)
    {
        ServerLevel serverLevel = level instanceof ServerLevel server ? server : null;
        if (serverLevel != null && !serverLevel.getServer().isSameThread())
            return Float.NaN;

        TemperatureQuery query = QUERY.get();
        collect(level, pos, query, null);
        return SourceAggregator.aggregate(query, query::profile, Config.Baked.indexedSourceAggregation, (float) Config.Baked.indexedSaturationLimit);
    }

    /**
     * Find the sources counting at a position, for the debug views.
     *
     * @param visitor receives the sources whose heat gets around the walls, not called when the walls don't block it
     */
    public static TemperatureQuery querySources(ServerLevel level, BlockPos pos, @Nullable SourceVisitor visitor)
    {
        TemperatureQuery query = new TemperatureQuery();
        collect(level, pos, query, visitor == null ? null : visitor::visit);
        return query;
    }

    /** Receives the sources counting at a position. */
    @FunctionalInterface
    public interface SourceVisitor
    {
        void visit(int x, int y, int z, TemperatureProfile profile, float weight);
    }

    private static void collect(Level level, BlockPos pos, TemperatureQuery query, @Nullable WallAwareSearch.SourceVisitor visitor)
    {
        boolean walls = Config.Baked.indexedWallsBlockHeat;
        SourceFalloff falloff = walls ? openFalloffAt(level, pos) : falloffAt(level, pos);
        TemperatureSourceIndex index = level instanceof ServerLevel serverLevel ? getIndex(serverLevel) : null;

        int version;
        do
        {
            // Again if the profiles changed meanwhile, ids of different versions can't be mixed
            version = TemperatureProfileRegistry.version();
            if (index != null)
            {
                index.query(pos.getX(), pos.getY(), pos.getZ(), falloff, query);
                query.setProfiles(index::getProfile);
            } else
            {
                WorldSourceScan.query(level, pos, falloff, query);
                query.setProfiles(TemperatureProfileRegistry::get);
            }
            // Most positions have no source around: no need to look for the walls
            if (walls && query.profileCount() > 0)
                searchAroundWalls(level, pos, falloff, query, visitor);
        } while (version != TemperatureProfileRegistry.version());
    }

    private static void searchAroundWalls(Level level, BlockPos pos, SourceFalloff falloff, TemperatureQuery query, @Nullable WallAwareSearch.SourceVisitor visitor)
    {
        long sourceCount = 0;
        int radius = 0;
        for (int i = 0; i < query.profileCount(); i++)
        {
            sourceCount += query.count(query.profileId(i));
            radius = Math.max(radius, query.profile(query.profileId(i)).radius());
        }
        SEARCH.get().run(level, pos, radius, falloff, sourceCount, falloff.distanceScale(),
                1.0 / Math.max(Config.Baked.tempInfluenceInWaterDistMultiplier, MIN_REACH),
                1.0 / Math.max(Config.Baked.tempInfluenceUpDistMultiplier, MIN_REACH), query, visitor);
        query.setProfiles(TemperatureProfileRegistry::get);
    }

    /**
     * @return how much the sources around a position can count at best, whatever is between them and the position
     */
    public static SourceFalloff openFalloffAt(Level level, BlockPos pos)
    {
        // Same condition as the legacy engine: always outside in the dimensions without a ceiling
        boolean outside = !level.dimensionType().hasCeiling() || level.canSeeSky(pos);
        double reach = outside ? Config.Baked.tempInfluenceOutsideDistMultiplier : 1.0;
        return new SourceFalloff(Config.Baked.indexedDistanceFalloff, 1.0 / Math.max(reach, MIN_REACH), 1.0);
    }

    /**
     * @return how the sources fade at a position when the walls don't block them. Their reach is reduced the same way as with the
     * legacy engine: in water, outside and above the player
     */
    private static SourceFalloff falloffAt(Level level, BlockPos pos)
    {
        double upScale = 1.0 / Math.max(Config.Baked.tempInfluenceUpDistMultiplier, MIN_REACH);
        if (level.hasChunkAt(pos) && level.getBlockState(pos).is(Blocks.WATER))
            return new SourceFalloff(Config.Baked.indexedDistanceFalloff, 1.0 / Math.max(Config.Baked.tempInfluenceInWaterDistMultiplier, MIN_REACH), upScale);
        return new SourceFalloff(Config.Baked.indexedDistanceFalloff, openFalloffAt(level, pos).distanceScale(), upScale);
    }

    /**
     * State of the index of a level, for debugging.
     *
     * @param pendingSections   sections of loaded chunks still to scan
     * @param reconcileSections sections left in the current reconciliation pass
     */
    public record Stats(int loadedChunks, int sourceSections, int pendingSections, int reconcileSections, int maxRadius)
    {
    }

    /**
     * @return the index answering for a level, null when the legacy engine answers instead. Read only, server thread only
     */
    @Nullable
    public static TemperatureSourceIndex getIndex(ServerLevel level)
    {
        LevelIndex levelIndex = LEVELS.get(level);
        return isEngineSelected() && levelIndex != null && levelIndex.isReady() ? levelIndex.index : null;
    }

    /**
     * @return the state of the index of a level, null when {@link #getIndex} is
     */
    @Nullable
    public static Stats getStats(ServerLevel level)
    {
        TemperatureSourceIndex index = getIndex(level);
        if (index == null)
            return null;
        LevelIndex levelIndex = LEVELS.get(level);
        return new Stats(levelIndex.loadedChunks.size(), index.sectionCount(), levelIndex.pendingSections.size(),
                levelIndex.reconcileSections.size(), index.getMaxRadius());
    }

    private static LevelIndex getOrCreate(ServerLevel level)
    {
        return LEVELS.computeIfAbsent(level, LevelIndex::new);
    }

    private static int profileFor(LevelIndex levelIndex, BlockState state)
    {
        int profileId = TemperatureProfileRegistry.profileOf(state);
        // Data or config reloaded by another thread in the meantime: the id is from the new version, the index is about to be rebuilt
        if (TemperatureProfileRegistry.version() != levelIndex.indexVersion)
            return TemperatureProfileRegistry.NO_PROFILE;
        if (profileId >= 0 && !levelIndex.index.hasProfile(profileId))
            levelIndex.index.registerProfile(TemperatureProfileRegistry.get(profileId));
        return profileId;
    }

    private static void queueChunkSections(LevelIndex levelIndex, int chunkX, int chunkZ)
    {
        ServerLevel level = levelIndex.level;
        for (int sectionY = level.getMinSection(); sectionY < level.getMaxSection(); sectionY++)
            levelIndex.pendingSections.enqueue(SectionPos.asLong(chunkX, sectionY, chunkZ));
    }

    private static void rebuild(LevelIndex levelIndex)
    {
        levelIndex.index = new TemperatureSourceIndex();
        levelIndex.indexVersion = TemperatureProfileRegistry.version();
        levelIndex.pendingSections.clear();
        levelIndex.reconcileSections.clear();
        for (long chunk : levelIndex.loadedChunks)
            queueChunkSections(levelIndex, ChunkPos.getX(chunk), ChunkPos.getZ(chunk));
    }

    /**
     * Index the sources of a section again from its blocks.
     *
     * @return the cost of the scan: the sections without any source in their palette are skipped for almost nothing
     */
    private static int scanSection(LevelIndex levelIndex, long sectionKey)
    {
        int sectionX = SectionPos.x(sectionKey);
        int sectionY = SectionPos.y(sectionKey);
        int sectionZ = SectionPos.z(sectionKey);

        ServerLevel level = levelIndex.level;
        // Only already loaded chunks, never load one for the temperature
        LevelChunk chunk = level.getChunkSource().getChunkNow(sectionX, sectionZ);
        if (chunk == null)
            return SKIPPED_SECTION_COST;
        int sectionIndex = level.getSectionIndexFromSectionY(sectionY);
        if (sectionIndex < 0 || sectionIndex >= chunk.getSectionsCount())
            return SKIPPED_SECTION_COST;

        TemperatureSourceIndex index = levelIndex.index;
        index.clearSection(sectionX, sectionY, sectionZ);

        LevelChunkSection section = chunk.getSection(sectionIndex);
        // The palette tells cheaply when no block of the section can be a source
        if (section.hasOnlyAir() || !section.maybeHas(IS_SOURCE))
            return SKIPPED_SECTION_COST;

        int originX = SectionPos.sectionToBlockCoord(sectionX);
        int originY = SectionPos.sectionToBlockCoord(sectionY);
        int originZ = SectionPos.sectionToBlockCoord(sectionZ);
        for (int y = 0; y < 16; y++)
        {
            for (int z = 0; z < 16; z++)
            {
                for (int x = 0; x < 16; x++)
                {
                    int profileId = profileFor(levelIndex, section.getBlockState(x, y, z));
                    if (profileId >= 0)
                        index.setSource(originX + x, originY + y, originZ + z, profileId, true);
                }
            }
        }
        return READ_SECTION_COST;
    }

    /**
     * Queue the sections a player's temperature can depend on, for a new reconciliation pass.
     */
    private static void queueReconciliation(LevelIndex levelIndex)
    {
        ServerLevel level = levelIndex.level;
        int sectionRadius = (levelIndex.index.getMaxRadius() + 15) >> 4;
        LongOpenHashSet queued = levelIndex.reconcileScratch;
        queued.clear();

        for (ServerPlayer player : level.players())
        {
            int playerSectionX = SectionPos.blockToSectionCoord(player.getBlockX());
            int playerSectionY = SectionPos.blockToSectionCoord(player.getBlockY());
            int playerSectionZ = SectionPos.blockToSectionCoord(player.getBlockZ());
            int minSectionY = Math.max(level.getMinSection(), playerSectionY - sectionRadius);
            int maxSectionY = Math.min(level.getMaxSection() - 1, playerSectionY + sectionRadius);

            for (int sectionX = playerSectionX - sectionRadius; sectionX <= playerSectionX + sectionRadius; sectionX++)
            {
                for (int sectionZ = playerSectionZ - sectionRadius; sectionZ <= playerSectionZ + sectionRadius; sectionZ++)
                {
                    if (!levelIndex.loadedChunks.contains(ChunkPos.asLong(sectionX, sectionZ)))
                        continue;
                    for (int sectionY = minSectionY; sectionY <= maxSectionY; sectionY++)
                    {
                        long key = SectionPos.asLong(sectionX, sectionY, sectionZ);
                        if (queued.add(key))
                            levelIndex.reconcileSections.enqueue(key);
                    }
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level))
            return;
        LevelIndex levelIndex = LEVELS.get(level);
        if (levelIndex == null)
            return;

        if (!isEngineSelected() || !Config.Baked.temperatureEnabled)
        {
            // Free the index while it isn't used
            if (levelIndex.index != null)
            {
                levelIndex.index = null;
                levelIndex.pendingSections.clear();
                levelIndex.reconcileSections.clear();
            }
            return;
        }

        if (!levelIndex.isReady())
            rebuild(levelIndex);

        // Most sections of a tall world are empty, they must not delay the others
        int scanBudget = Config.Baked.indexScanSectionsPerTick * READ_SECTION_COST;
        while (scanBudget > 0 && !levelIndex.pendingSections.isEmpty())
        {
            long key = levelIndex.pendingSections.dequeueLong();
            boolean loaded = levelIndex.loadedChunks.contains(ChunkPos.asLong(SectionPos.x(key), SectionPos.z(key)));
            scanBudget -= loaded ? scanSection(levelIndex, key) : SKIPPED_SECTION_COST;
        }

        // Reconcile once the loaded chunks are indexed
        int reconcileBudget = Config.Baked.indexReconcileSectionsPerTick;
        if (reconcileBudget > 0 && levelIndex.pendingSections.isEmpty())
        {
            if (levelIndex.reconcileSections.isEmpty())
                queueReconciliation(levelIndex);
            for (int i = 0; i < reconcileBudget && !levelIndex.reconcileSections.isEmpty(); i++)
                scanSection(levelIndex, levelIndex.reconcileSections.dequeueLong());
        }
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event)
    {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk))
            return;

        ChunkPos chunkPos = chunk.getPos();
        LevelIndex levelIndex = getOrCreate(level);
        if (levelIndex.loadedChunks.add(chunkPos.toLong()) && levelIndex.index != null)
            queueChunkSections(levelIndex, chunkPos.x, chunkPos.z);
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event)
    {
        if (!(event.getLevel() instanceof ServerLevel level))
            return;

        LevelIndex levelIndex = LEVELS.get(level);
        if (levelIndex == null)
            return;

        ChunkPos chunkPos = event.getChunk().getPos();
        levelIndex.loadedChunks.remove(chunkPos.toLong());
        if (levelIndex.index != null)
            levelIndex.index.removeChunk(chunkPos.x, chunkPos.z, level.getMinSection(), level.getMaxSection() - 1);
    }

    /**
     * A block changed and notified its neighbors: index its new state, whatever source the position had.
     */
    @SubscribeEvent
    public static void onBlockChange(BlockEvent.NeighborNotifyEvent event)
    {
        if (!(event.getLevel() instanceof ServerLevel level))
            return;

        LevelIndex levelIndex = LEVELS.get(level);
        if (levelIndex == null || !levelIndex.isReady())
            return;

        BlockPos pos = event.getPos();
        int profileId = profileFor(levelIndex, event.getState());
        levelIndex.index.setPosition(pos.getX(), pos.getY(), pos.getZ(), profileId);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event)
    {
        if (event.getLevel() instanceof ServerLevel level)
            LEVELS.remove(level);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event)
    {
        LEVELS.clear();
    }
}

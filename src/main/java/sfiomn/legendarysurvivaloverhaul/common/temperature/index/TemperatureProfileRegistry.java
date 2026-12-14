package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import sfiomn.legendarysurvivaloverhaul.api.data.json.JsonTemperatureBlock;
import sfiomn.legendarysurvivaloverhaul.api.data.manager.TemperatureDataManager;
import sfiomn.legendarysurvivaloverhaul.common.listeners.TemperatureBlockListener;
import sfiomn.legendarysurvivaloverhaul.common.temperature.LegacyBlockInfluenceCalculator;
import sfiomn.legendarysurvivaloverhaul.config.Config;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Resolves block states to {@link TemperatureProfile temperature profiles} from the temperature blocks data, once per state.
 * Block states with the same temperature and radius share a profile.
 * <p>
 * A data pack reload or a config change {@link #invalidate() invalidates} the registry: its version changes, and the profiles
 * are resolved again from scratch. Profile ids of different versions must never be mixed, the indexes are rebuilt instead.
 * Profile ids are only valid on the thread which resolved them.
 */
public final class TemperatureProfileRegistry
{
    private static final int UNRESOLVED = -2;
    public static final int NO_PROFILE = -1;

    // Bumped from any thread, the caches are cleared lazily
    private static final AtomicInteger VERSION = new AtomicInteger();
    // Server and client threads both resolve profiles, each with its own ids
    private static final ThreadLocal<Cache> CACHE = ThreadLocal.withInitial(Cache::new);

    /** Profiles resolved by a thread. */
    static final class Cache
    {
        final Reference2IntOpenHashMap<BlockState> stateProfiles = new Reference2IntOpenHashMap<>();
        final Object2IntOpenHashMap<Key> profileIds = new Object2IntOpenHashMap<>();
        final List<TemperatureProfile> profiles = new ArrayList<>();
        int version = -1;
        int maxRadius = -1;

        Cache()
        {
            stateProfiles.defaultReturnValue(UNRESOLVED);
            profileIds.defaultReturnValue(NO_PROFILE);
        }
    }

    private record Key(float strength, int radius)
    {
    }

    private TemperatureProfileRegistry()
    {
    }

    /**
     * The temperature blocks or the config changed: every profile must be resolved again.
     */
    public static void invalidate()
    {
        VERSION.incrementAndGet();
    }

    public static int version()
    {
        return VERSION.get();
    }

    /**
     * @return the up to date profiles of this thread, to resolve many block states in a row
     */
    static Cache cache()
    {
        Cache cache = CACHE.get();
        int version = VERSION.get();
        if (cache.version != version)
        {
            cache.version = version;
            cache.maxRadius = -1;
            cache.stateProfiles.clear();
            cache.profileIds.clear();
            cache.profiles.clear();
        }
        return cache;
    }

    /**
     * @return a radius no source can exceed, whether its profile is already resolved or not
     */
    static int maxRadius()
    {
        Cache cache = cache();
        if (cache.maxRadius < 0)
        {
            int maxRadius = defaultRadius();
            for (List<JsonTemperatureBlock> temperatureBlocks : TemperatureBlockListener.getAll())
            {
                for (JsonTemperatureBlock temperatureBlock : temperatureBlocks)
                {
                    if (temperatureBlock != null)
                        maxRadius = Math.max(maxRadius, Math.min(temperatureBlock.radius, TemperatureProfile.MAX_RADIUS));
                }
            }
            cache.maxRadius = maxRadius;
        }
        return cache.maxRadius;
    }

    /**
     * @return the profile id of a block state, {@link #NO_PROFILE} if it isn't a temperature source
     */
    public static int profileOf(BlockState state)
    {
        return profileOf(cache(), state);
    }

    static int profileOf(Cache cache, BlockState state)
    {
        int profileId = cache.stateProfiles.getInt(state);
        if (profileId == UNRESOLVED)
        {
            profileId = resolve(cache, state);
            cache.stateProfiles.put(state, profileId);
        }
        return profileId;
    }

    /**
     * @return a profile this thread just resolved. Doesn't refresh the profiles, so the ids already read stay valid
     */
    public static TemperatureProfile get(int profileId)
    {
        return CACHE.get().profiles.get(profileId);
    }

    public static int defaultRadius()
    {
        int radius = Config.Baked.indexedDefaultSourceRadius;
        if (radius <= 0)
            radius = LegacyBlockInfluenceCalculator.tempInfluenceMaximumDist();
        return Math.max(0, Math.min(TemperatureProfile.MAX_RADIUS, radius));
    }

    private static int resolve(Cache cache, BlockState state)
    {
        if (state.isAir())
            return NO_PROFILE;

        ResourceLocation registryName = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        List<JsonTemperatureBlock> temperatureBlocks = TemperatureDataManager.getBlock(registryName);
        if (temperatureBlocks == null)
            return NO_PROFILE;

        // Same matching as the legacy engine: the first entry matching the state
        for (JsonTemperatureBlock temperatureBlock : temperatureBlocks)
        {
            if (temperatureBlock == null || !temperatureBlock.matchesState(state))
                continue;

            if (temperatureBlock.temperature == 0.0f || !Float.isFinite(temperatureBlock.temperature))
                return NO_PROFILE;
            int radius = temperatureBlock.radius >= 0 ? Math.min(temperatureBlock.radius, TemperatureProfile.MAX_RADIUS) : defaultRadius();
            return profileId(cache, temperatureBlock.temperature, radius);
        }
        return NO_PROFILE;
    }

    private static int profileId(Cache cache, float strength, int radius)
    {
        Key key = new Key(strength, radius);
        int profileId = cache.profileIds.getInt(key);
        if (profileId == NO_PROFILE)
        {
            profileId = cache.profiles.size();
            cache.profiles.add(new TemperatureProfile(profileId, strength, radius));
            cache.profileIds.put(key, profileId);
        }
        return profileId;
    }
}

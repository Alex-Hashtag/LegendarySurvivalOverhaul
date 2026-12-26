package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

import java.util.Arrays;
import java.util.function.IntFunction;

/**
 * Reusable result of an index query: for each profile, the number of sources counting at the queried position, and how much
 * they count with the distance. Reused between queries so a query allocates nothing once warm. One per thread.
 */
public final class TemperatureQuery
{
    private long[] counts = new long[16];
    private double[] weights = new double[16];
    private float[] maxWeights = new float[16];
    private int[] touched = new int[16];
    private int touchedCount;
    private IntFunction<TemperatureProfile> profiles;

    // Bucket being read: its origin relative to the queried position, its profile and the falloff to apply
    private int originX;
    private int originY;
    private int originZ;
    private int profileId;
    private int radius;
    private SourceFalloff falloff;
    private final EmitterBucket.IndexConsumer bucketReader = this::addFromBucket;

    void reset()
    {
        for (int i = 0; i < touchedCount; i++)
        {
            counts[touched[i]] = 0;
            weights[touched[i]] = 0.0;
            maxWeights[touched[i]] = 0.0f;
        }
        touchedCount = 0;
    }

    /**
     * Add sources of one profile, each counting for the same weight.
     */
    void add(int profileId, long count, float weight)
    {
        if (count == 0 || weight <= 0.0f)
            return;
        if (profileId >= counts.length)
        {
            int length = Math.max(profileId + 1, counts.length << 1);
            counts = Arrays.copyOf(counts, length);
            weights = Arrays.copyOf(weights, length);
            maxWeights = Arrays.copyOf(maxWeights, length);
        }
        if (counts[profileId] == 0)
        {
            if (touchedCount == touched.length)
                touched = Arrays.copyOf(touched, touched.length << 1);
            touched[touchedCount++] = profileId;
        }
        counts[profileId] += count;
        weights[profileId] += count * (double) weight;
        maxWeights[profileId] = Math.max(maxWeights[profileId], weight);
    }

    /**
     * Add the sources of a bucket one by one, depending on their distance.
     */
    void addBucket(EmitterBucket bucket, TemperatureProfile profile, int originX, int originY, int originZ, SourceFalloff falloff)
    {
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
        this.profileId = profile.id();
        this.radius = profile.radius();
        this.falloff = falloff;
        bucket.forEach(bucketReader);
    }

    private void addFromBucket(int index)
    {
        add(profileId, 1, falloff.weight(originX + EmitterBucket.x(index), originY + EmitterBucket.y(index), originZ + EmitterBucket.z(index), radius));
    }

    void setProfiles(IntFunction<TemperatureProfile> profiles)
    {
        this.profiles = profiles;
    }

    public TemperatureProfile profile(int profileId)
    {
        return profiles.apply(profileId);
    }

    /**
     * @return the number of profiles with at least one source counting
     */
    public int profileCount()
    {
        return touchedCount;
    }

    /**
     * @param i from 0 to {@link #profileCount()} - 1
     */
    public int profileId(int i)
    {
        return touched[i];
    }

    public long count(int profileId)
    {
        return profileId < counts.length ? counts[profileId] : 0;
    }

    /**
     * @return the sum of the weights of the sources, the same as their count without falloff
     */
    public float weight(int profileId)
    {
        return profileId < weights.length ? (float) weights[profileId] : 0.0f;
    }

    /**
     * @return the weight of the source counting the most
     */
    public float maxWeight(int profileId)
    {
        return profileId < maxWeights.length ? maxWeights[profileId] : 0.0f;
    }
}

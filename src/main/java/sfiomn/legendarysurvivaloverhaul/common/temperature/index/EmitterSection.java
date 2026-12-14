package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

import java.util.Arrays;

/**
 * Sources of one 16x16x16 section, one bucket per profile present. Few profiles share a section, so they're kept in small
 * parallel arrays searched linearly instead of a map.
 * <p>
 * A bucket switches from sparse to dense above {@link #PROMOTE_COUNT} sources, and back below {@link #DEMOTE_COUNT}.
 * The gap avoids switching back and forth when sources come and go around one threshold.
 */
final class EmitterSection
{
    static final int PROMOTE_COUNT = 96;
    static final int DEMOTE_COUNT = 48;

    int[] profileIds = new int[2];
    EmitterBucket[] buckets = new EmitterBucket[2];
    int size;

    private int find(int profileId)
    {
        for (int i = 0; i < size; i++)
        {
            if (profileIds[i] == profileId)
                return i;
        }
        return -1;
    }

    boolean isEmpty()
    {
        return size == 0;
    }

    /**
     * Set the source of one profile at a position, other profiles at this position are kept.
     */
    void set(int index, int profileId, boolean present)
    {
        int at = find(profileId);
        if (at < 0)
        {
            if (!present)
                return;
            at = addBucket(profileId);
        }
        if (buckets[at].set(index, present))
            afterChange(at);
    }

    /**
     * A position holds one block: give it the source of one profile (or none with -1), removing the sources of the other profiles.
     */
    void setExclusive(int index, int profileId)
    {
        for (int i = size - 1; i >= 0; i--)
        {
            if (profileIds[i] != profileId && buckets[i].set(index, false))
                afterChange(i);
        }
        if (profileId >= 0)
            set(index, profileId, true);
    }

    int profileAt(int index)
    {
        for (int i = 0; i < size; i++)
        {
            if (buckets[i].contains(index))
                return profileIds[i];
        }
        return -1;
    }

    private int addBucket(int profileId)
    {
        if (size == profileIds.length)
        {
            profileIds = Arrays.copyOf(profileIds, size << 1);
            buckets = Arrays.copyOf(buckets, size << 1);
        }
        profileIds[size] = profileId;
        buckets[size] = new SparseEmitterBucket();
        return size++;
    }

    private void afterChange(int at)
    {
        EmitterBucket bucket = buckets[at];
        int count = bucket.count();
        if (count == 0)
        {
            // Swap removal of the empty bucket
            size--;
            profileIds[at] = profileIds[size];
            buckets[at] = buckets[size];
            buckets[size] = null;
        } else if (bucket instanceof SparseEmitterBucket && count > PROMOTE_COUNT)
        {
            buckets[at] = convert(bucket, new DenseEmitterBucket());
        } else if (bucket instanceof DenseEmitterBucket && count < DEMOTE_COUNT)
        {
            buckets[at] = convert(bucket, new SparseEmitterBucket());
        }
    }

    private static EmitterBucket convert(EmitterBucket from, EmitterBucket to)
    {
        from.forEach(index -> to.set(index, true));
        return to;
    }
}

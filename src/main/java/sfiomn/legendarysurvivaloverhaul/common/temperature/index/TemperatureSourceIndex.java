package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import sfiomn.legendarysurvivaloverhaul.util.EnumUtil;

import java.util.Arrays;

/**
 * Index of the temperature source blocks of one level, independent of Minecraft so it can be tested alone.
 * <p>
 * Each source is stored once, in the 16x16x16 section owning it, in the bucket of its {@link TemperatureProfile}.
 * A query looks at the sections around the position up to the largest profile radius, and counts for each profile the
 * sources whose cube of radius contains the position. Updates cost the same whatever the radius.
 * <p>
 * Walls don't block the sources, which can fade with the distance ({@link SourceFalloff}). Single threaded: only use it on its
 * level's thread. The index is a cache rebuilt from the loaded chunks, it's never saved.
 * <p>
 * Section keys use the same packing as Minecraft's {@code SectionPos.asLong}, so coordinates must stay in the game's range.
 */
public final class TemperatureSourceIndex
{
    private final Long2ObjectOpenHashMap<EmitterSection> sections = new Long2ObjectOpenHashMap<>();
    private TemperatureProfile[] profiles = new TemperatureProfile[16];
    private int maxRadius;

    public static long sectionKey(int sectionX, int sectionY, int sectionZ)
    {
        long key = 0L;
        key |= ((long) sectionX & 0x3FFFFFL) << 42;
        key |= ((long) sectionY & 0xFFFFFL);
        key |= ((long) sectionZ & 0x3FFFFFL) << 20;
        return key;
    }

    private static int sectionIndex(int x, int y, int z)
    {
        return ((y & 15) << 8) | ((z & 15) << 4) | (x & 15);
    }

    /**
     * Register a profile before adding its sources. Registering the same profile again does nothing.
     */
    public void registerProfile(TemperatureProfile profile)
    {
        int id = profile.id();
        if (id >= profiles.length)
            profiles = Arrays.copyOf(profiles, Math.max(id + 1, profiles.length << 1));

        TemperatureProfile existing = profiles[id];
        if (existing != null)
        {
            if (!existing.equals(profile))
                throw new IllegalArgumentException("Profile id already registered with another profile: " + id);
            return;
        }
        profiles[id] = profile;
        maxRadius = Math.max(maxRadius, profile.radius());
    }

    public boolean hasProfile(int profileId)
    {
        return profileId >= 0 && profileId < profiles.length && profiles[profileId] != null;
    }

    public TemperatureProfile getProfile(int profileId)
    {
        return profiles[profileId];
    }

    private void checkProfile(int profileId)
    {
        if (!hasProfile(profileId))
            throw new IllegalArgumentException("Unknown profile " + profileId);
    }

    /**
     * Add or remove the source of one profile at a position. Other profiles at this position are kept.
     */
    public void setSource(int x, int y, int z, int profileId, boolean present)
    {
        checkProfile(profileId);
        long key = sectionKey(x >> 4, y >> 4, z >> 4);
        EmitterSection section = sections.get(key);
        if (section == null)
        {
            if (!present)
                return;
            section = new EmitterSection();
            sections.put(key, section);
        }
        section.set(sectionIndex(x, y, z), profileId, present);
        if (section.isEmpty())
            sections.remove(key);
    }

    /**
     * Give a position the source of one profile, or no source with -1, removing whatever source it had.
     * Used when a block changes and its previous state isn't known.
     */
    public void setPosition(int x, int y, int z, int profileId)
    {
        if (profileId >= 0)
            checkProfile(profileId);
        long key = sectionKey(x >> 4, y >> 4, z >> 4);
        EmitterSection section = sections.get(key);
        if (section == null)
        {
            if (profileId < 0)
                return;
            section = new EmitterSection();
            sections.put(key, section);
        }
        section.setExclusive(sectionIndex(x, y, z), profileId);
        if (section.isEmpty())
            sections.remove(key);
    }

    /**
     * @return the profile of the source at a position, -1 if none
     */
    public int getProfileAt(int x, int y, int z)
    {
        EmitterSection section = sections.get(sectionKey(x >> 4, y >> 4, z >> 4));
        return section == null ? -1 : section.profileAt(sectionIndex(x, y, z));
    }

    /**
     * Forget every source of a section, before scanning it again.
     */
    public void clearSection(int sectionX, int sectionY, int sectionZ)
    {
        sections.remove(sectionKey(sectionX, sectionY, sectionZ));
    }

    /**
     * Forget every source of a chunk column, when the chunk unloads.
     */
    public void removeChunk(int chunkX, int chunkZ, int minSectionY, int maxSectionY)
    {
        for (int sectionY = minSectionY; sectionY <= maxSectionY; sectionY++)
            sections.remove(sectionKey(chunkX, sectionY, chunkZ));
    }

    /**
     * Count, for each profile, the sources whose cube contains the position. Allocates nothing once the query is warm.
     */
    public void query(int x, int y, int z, TemperatureQuery out)
    {
        query(x, y, z, SourceFalloff.NONE, out);
    }

    /**
     * Same as {@link #query(int, int, int, TemperatureQuery)}, each source counting less with its distance.
     * Without falloff, the sources are counted without looking at each one.
     */
    public void query(int x, int y, int z, SourceFalloff falloff, TemperatureQuery out)
    {
        out.reset();
        if (sections.isEmpty())
            return;

        boolean counting = falloff.curve() == EnumUtil.DistanceFalloff.NONE;
        // One more block upward, as the distance to the sources above is taken from the head
        int r = falloff.reach(maxRadius) + (counting ? 0 : 1);
        int minSectionX = (x - r) >> 4, maxSectionX = (x + r) >> 4;
        int minSectionY = (y - r) >> 4, maxSectionY = (y + r) >> 4;
        int minSectionZ = (z - r) >> 4, maxSectionZ = (z + r) >> 4;

        for (int sectionY = minSectionY; sectionY <= maxSectionY; sectionY++)
        {
            for (int sectionZ = minSectionZ; sectionZ <= maxSectionZ; sectionZ++)
            {
                for (int sectionX = minSectionX; sectionX <= maxSectionX; sectionX++)
                {
                    EmitterSection section = sections.get(sectionKey(sectionX, sectionY, sectionZ));
                    if (section == null)
                        continue;

                    int originX = sectionX << 4, originY = sectionY << 4, originZ = sectionZ << 4;
                    for (int i = 0; i < section.size; i++)
                    {
                        int profileId = section.profileIds[i];
                        int radius = profiles[profileId].radius();
                        if (!counting)
                        {
                            out.addBucket(section.buckets[i], profiles[profileId], originX - x, originY - y, originZ - z, falloff);
                            continue;
                        }

                        // Sources counting are within the profile radius of the position: clip that box to the section
                        int minX = Math.max(0, x - radius - originX), maxX = Math.min(15, x + radius - originX);
                        int minY = Math.max(0, y - radius - originY), maxY = Math.min(15, y + radius - originY);
                        int minZ = Math.max(0, z - radius - originZ), maxZ = Math.min(15, z + radius - originZ);
                        if (minX > maxX || minY > maxY || minZ > maxZ)
                            continue;

                        out.add(profileId, section.buckets[i].countInBox(minX, maxX, minY, maxY, minZ, maxZ), 1.0f);
                    }
                }
            }
        }
    }

    /** Receives the sources of a traversal. */
    @FunctionalInterface
    public interface SourceVisitor
    {
        void visit(int x, int y, int z, TemperatureProfile profile);
    }

    /** Receives the sections of a traversal, only those holding at least one source. */
    @FunctionalInterface
    public interface SectionVisitor
    {
        /**
         * @param dense whether at least one profile of the section is stored in a dense bucket
         */
        void visit(int sectionX, int sectionY, int sectionZ, int sourceCount, boolean dense);
    }

    /**
     * Visit the sources in the cube of the given radius around a position, for debugging.
     */
    public void forEachSource(int x, int y, int z, int radius, SourceVisitor visitor)
    {
        forEachEmitterSection(x - radius, x + radius, y - radius, y + radius, z - radius, z + radius, (sectionX, sectionY, sectionZ, section) -> {
            for (int i = 0; i < section.size; i++)
            {
                TemperatureProfile profile = profiles[section.profileIds[i]];
                section.buckets[i].forEach(index -> {
                    int sourceX = (sectionX << 4) + EmitterBucket.x(index);
                    int sourceY = (sectionY << 4) + EmitterBucket.y(index);
                    int sourceZ = (sectionZ << 4) + EmitterBucket.z(index);
                    if (Math.abs(sourceX - x) <= radius && Math.abs(sourceY - y) <= radius && Math.abs(sourceZ - z) <= radius)
                        visitor.visit(sourceX, sourceY, sourceZ, profile);
                });
            }
        });
    }

    /**
     * Visit the sections touching the cube of the given radius (in blocks) around a position, for debugging.
     */
    public void forEachSection(int x, int y, int z, int radius, SectionVisitor visitor)
    {
        forEachEmitterSection(x - radius, x + radius, y - radius, y + radius, z - radius, z + radius, (sectionX, sectionY, sectionZ, section) -> {
            int sourceCount = 0;
            boolean dense = false;
            for (int i = 0; i < section.size; i++)
            {
                sourceCount += section.buckets[i].count();
                dense |= section.buckets[i] instanceof DenseEmitterBucket;
            }
            visitor.visit(sectionX, sectionY, sectionZ, sourceCount, dense);
        });
    }

    @FunctionalInterface
    private interface EmitterSectionVisitor
    {
        void visit(int sectionX, int sectionY, int sectionZ, EmitterSection section);
    }

    private void forEachEmitterSection(int minX, int maxX, int minY, int maxY, int minZ, int maxZ, EmitterSectionVisitor visitor)
    {
        for (int sectionY = minY >> 4; sectionY <= maxY >> 4; sectionY++)
        {
            for (int sectionZ = minZ >> 4; sectionZ <= maxZ >> 4; sectionZ++)
            {
                for (int sectionX = minX >> 4; sectionX <= maxX >> 4; sectionX++)
                {
                    EmitterSection section = sections.get(sectionKey(sectionX, sectionY, sectionZ));
                    if (section != null)
                        visitor.visit(sectionX, sectionY, sectionZ, section);
                }
            }
        }
    }

    /**
     * @return the number of sections holding at least one source
     */
    public int sectionCount()
    {
        return sections.size();
    }

    public int getMaxRadius()
    {
        return maxRadius;
    }
}

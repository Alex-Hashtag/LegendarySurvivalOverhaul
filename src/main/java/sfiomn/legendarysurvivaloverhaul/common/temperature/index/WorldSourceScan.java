package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Same result as the index, read from the loaded blocks at each query. Used where there's no index: on the client, for the
 * thermometers, on the server until its index is built, and for the ships, which aren't indexed. Only the sections holding a source in their palette are read.
 */
public final class WorldSourceScan
{
    private WorldSourceScan()
    {
    }

    /** Receives the sections holding sources, with the position of their first block. */
    @FunctionalInterface
    private interface SectionVisitor
    {
        void visit(LevelChunkSection section, int originX, int originY, int originZ);
    }

    /** Receives the sources. */
    @FunctionalInterface
    public interface SourceVisitor
    {
        void visit(int x, int y, int z, TemperatureProfile profile);
    }

    static void query(Level level, BlockPos pos, SourceFalloff falloff, TemperatureQuery out)
    {
        out.reset();
        forEachSource(level, pos, falloff.reach(TemperatureProfileRegistry.maxRadius()) + 1, (x, y, z, profile) ->
                out.add(profile.id(), 1, falloff.weight(x - pos.getX(), y - pos.getY(), z - pos.getZ(), profile.radius())));
    }

    /**
     * Visit the sources of the loaded sections touching the cube with this radius in blocks.
     */
    public static void forEachSource(Level level, BlockPos pos, int radius, SourceVisitor visitor)
    {
        forEachSection(level, pos, radius, (section, originX, originY, originZ) -> {
            for (int y = 0; y < 16; y++)
            {
                for (int z = 0; z < 16; z++)
                {
                    for (int x = 0; x < 16; x++)
                    {
                        int profileId = TemperatureProfileRegistry.profileOf(section.getBlockState(x, y, z));
                        if (profileId >= 0)
                            visitor.visit(originX + x, originY + y, originZ + z, TemperatureProfileRegistry.get(profileId));
                    }
                }
            }
        });
    }

    private static void forEachSection(Level level, BlockPos pos, int radius, SectionVisitor visitor)
    {
        int minSectionY = Math.max(level.getMinSection(), SectionPos.blockToSectionCoord(pos.getY() - radius));
        int maxSectionY = Math.min(level.getMaxSection() - 1, SectionPos.blockToSectionCoord(pos.getY() + radius));
        int maxSectionX = SectionPos.blockToSectionCoord(pos.getX() + radius);
        int maxSectionZ = SectionPos.blockToSectionCoord(pos.getZ() + radius);

        for (int sectionX = SectionPos.blockToSectionCoord(pos.getX() - radius); sectionX <= maxSectionX; sectionX++)
        {
            for (int sectionZ = SectionPos.blockToSectionCoord(pos.getZ() - radius); sectionZ <= maxSectionZ; sectionZ++)
            {
                // Never load a chunk
                ChunkAccess chunk = level.getChunk(sectionX, sectionZ, ChunkStatus.FULL, false);
                if (chunk == null)
                    continue;
                for (int sectionY = minSectionY; sectionY <= maxSectionY; sectionY++)
                {
                    LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(sectionY));
                    if (!section.hasOnlyAir() && section.maybeHas(state -> TemperatureProfileRegistry.profileOf(state) >= 0))
                        visitor.visit(section, sectionX << 4, sectionY << 4, sectionZ << 4);
                }
            }
        }
    }
}

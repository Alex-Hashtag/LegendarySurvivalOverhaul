package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

import java.util.Arrays;

/**
 * Few sources: the section offsets packed in a growable {@code short[]}, 2 bytes per source.
 * Changes and queries are linear in the number of sources, which stays small (see {@link EmitterSection#PROMOTE_COUNT}).
 */
final class SparseEmitterBucket implements EmitterBucket
{
    private short[] positions = new short[8];
    private int size;

    private int find(int index)
    {
        for (int i = 0; i < size; i++)
        {
            if (Short.toUnsignedInt(positions[i]) == index)
                return i;
        }
        return -1;
    }

    @Override
    public boolean set(int index, boolean present)
    {
        if (index < 0 || index >= SECTION_SIZE)
            throw new IndexOutOfBoundsException(index);

        int at = find(index);
        if ((at >= 0) == present)
            return false;

        if (present)
        {
            if (size == positions.length)
                positions = Arrays.copyOf(positions, positions.length << 1);
            positions[size++] = (short) index;
        } else
        {
            // Swap removal, the order doesn't matter
            positions[at] = positions[--size];
        }
        return true;
    }

    @Override
    public boolean contains(int index)
    {
        return find(index) >= 0;
    }

    @Override
    public int count()
    {
        return size;
    }

    @Override
    public int countInBox(int minX, int maxX, int minY, int maxY, int minZ, int maxZ)
    {
        int count = 0;
        for (int i = 0; i < size; i++)
        {
            int index = Short.toUnsignedInt(positions[i]);
            int x = EmitterBucket.x(index);
            int y = EmitterBucket.y(index);
            int z = EmitterBucket.z(index);
            if (x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ)
                count++;
        }
        return count;
    }

    @Override
    public void forEach(IndexConsumer consumer)
    {
        for (int i = 0; i < size; i++)
            consumer.accept(Short.toUnsignedInt(positions[i]));
    }
}

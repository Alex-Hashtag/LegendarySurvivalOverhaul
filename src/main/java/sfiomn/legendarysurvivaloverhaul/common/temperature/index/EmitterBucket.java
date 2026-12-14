package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

/**
 * Positions of the sources of one profile in one 16x16x16 section. A position is a section offset
 * {@code (y << 8) | (z << 4) | x}, from 0 to 4095.
 */
interface EmitterBucket
{
    int SECTION_SIZE = 4096;

    /**
     * @return true if the position changed
     */
    boolean set(int index, boolean present);

    boolean contains(int index);

    int count();

    /**
     * @return the number of sources in the inclusive box of section local coordinates
     */
    int countInBox(int minX, int maxX, int minY, int maxY, int minZ, int maxZ);

    void forEach(IndexConsumer consumer);

    @FunctionalInterface
    interface IndexConsumer
    {
        void accept(int index);
    }

    static int x(int index)
    {
        return index & 15;
    }

    static int z(int index)
    {
        return (index >>> 4) & 15;
    }

    static int y(int index)
    {
        return index >>> 8;
    }
}

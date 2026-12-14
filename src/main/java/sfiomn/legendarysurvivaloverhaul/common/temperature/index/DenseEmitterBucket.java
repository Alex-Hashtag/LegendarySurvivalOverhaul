package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

/**
 * Many sources: one bit per position of the section, {@code long[64]} = 512 bytes.
 * Counting a box is a popcount of one 16 bit X row per (Y, Z) pair of the box.
 */
final class DenseEmitterBucket implements EmitterBucket
{
    private final long[] words = new long[SECTION_SIZE / 64];
    private int count;

    @Override
    public boolean set(int index, boolean present)
    {
        if (index < 0 || index >= SECTION_SIZE)
            throw new IndexOutOfBoundsException(index);

        int word = index >>> 6;
        long bit = 1L << (index & 63);
        boolean old = (words[word] & bit) != 0;
        if (old == present)
            return false;

        if (present)
        {
            words[word] |= bit;
            count++;
        } else
        {
            words[word] &= ~bit;
            count--;
        }
        return true;
    }

    @Override
    public boolean contains(int index)
    {
        return (words[index >>> 6] & (1L << (index & 63))) != 0;
    }

    @Override
    public int count()
    {
        return count;
    }

    @Override
    public int countInBox(int minX, int maxX, int minY, int maxY, int minZ, int maxZ)
    {
        // Built in an int so a full 16 wide row doesn't overflow
        long xMask = (((1 << (maxX - minX + 1)) - 1) << minX) & 0xFFFFL;
        int result = 0;
        for (int y = minY; y <= maxY; y++)
        {
            for (int z = minZ; z <= maxZ; z++)
            {
                int rowStart = (y << 8) | (z << 4);
                // A 16 bit X row never crosses a 64 bit word
                long row = (words[rowStart >>> 6] >>> (rowStart & 63)) & 0xFFFFL;
                result += Long.bitCount(row & xMask);
            }
        }
        return result;
    }

    @Override
    public void forEach(IndexConsumer consumer)
    {
        for (int wordIndex = 0; wordIndex < words.length; wordIndex++)
        {
            long remaining = words[wordIndex];
            while (remaining != 0L)
            {
                int bit = Long.numberOfTrailingZeros(remaining);
                consumer.accept((wordIndex << 6) | bit);
                remaining &= remaining - 1;
            }
        }
    }
}

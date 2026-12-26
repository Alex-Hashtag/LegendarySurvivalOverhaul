package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

/**
 * Temperature behavior shared by every source block with the same strength and radius. Sources are indexed by profile,
 * so the strength is stored once per profile and never per block.
 *
 * @param id       index of the profile in its registry, from 0
 * @param strength temperature a source gives, positive hot, negative cold
 * @param radius   a source counts for the positions in the cube of this radius around it (Chebyshev distance)
 */
public record TemperatureProfile(int id, float strength, int radius)
{
    public static final int MAX_RADIUS = 64;

    public TemperatureProfile
    {
        if (id < 0)
            throw new IllegalArgumentException("Invalid profile id " + id);
        if (!Float.isFinite(strength))
            throw new IllegalArgumentException("Non finite profile strength " + strength);
        if (radius < 0 || radius > MAX_RADIUS)
            throw new IllegalArgumentException("Invalid profile radius " + radius);
    }
}

package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

import sfiomn.legendarysurvivaloverhaul.util.EnumUtil;

/**
 * How much a source counts depending on its distance to the player, like the legacy spread without walls in the way.
 *
 * @param curve         how the source fades with the distance
 * @param distanceScale distances are multiplied by this value, more than 1 reduces the reach of the sources (outside, in water)
 * @param upScale       same, only for the height of the sources above the player
 */
public record SourceFalloff(EnumUtil.DistanceFalloff curve, double distanceScale, double upScale)
{
    /** Every source of the cube counts fully. */
    public static final SourceFalloff NONE = new SourceFalloff(EnumUtil.DistanceFalloff.NONE, 1.0, 1.0);

    /**
     * @param dx,dy,dz position of the source relative to the player's feet
     * @param radius   radius of the source's profile
     * @return the part of the source's temperature counting, from 0 (out of reach) to 1
     */
    public float weight(int dx, int dy, int dz, int radius)
    {
        if (curve == EnumUtil.DistanceFalloff.NONE)
            return Math.abs(dx) <= radius && Math.abs(dy) <= radius && Math.abs(dz) <= radius ? 1.0f : 0.0f;

        // From the head for the sources above
        double height = dy > 0 ? (dy - 1) * upScale : dy;
        double distance = Math.sqrt(dx * dx + height * height + dz * dz) * distanceScale;
        return fade(distance, radius);
    }

    /**
     * @param distance distance already scaled, in a straight line or around the walls
     */
    public float fade(double distance, int radius)
    {
        if (radius == 0)
            return distance == 0.0 ? 1.0f : 0.0f;
        // A source touching the player counts fully, then it fades to 0 one block past the radius
        double left = Math.min(1.0, 1.0 - (distance - 1.0) / radius);
        if (left <= 0.0)
            return 0.0f;
        return switch (curve)
        {
            case NONE -> 1.0f;
            case LINEAR -> (float) left;
            case LEGACY_CURVE -> (float) Math.sqrt(left);
        };
    }

    /**
     * @return the distance in blocks a source with this radius reaches
     */
    public int reach(int radius)
    {
        return curve == EnumUtil.DistanceFalloff.NONE ? radius : (int) Math.ceil((radius + 1) / distanceScale) - 1;
    }
}

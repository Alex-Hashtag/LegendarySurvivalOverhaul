package sfiomn.legendarysurvivaloverhaul.util;

public class EnumUtil
{
    public enum CompassInfo
    {
        FULL,
        HORIZONTAL,
        NONE
    }

    public enum DifficultyMode
    {
        PEACEFUL,
        EASY,
        NORMAL,
        HARD
    }

    public enum brokenHeartsPerInjuredLimbMode
    {
        SIMPLE,
        PLAYER_DYNAMIC
    }

    /**
     * How the temperature of the blocks around the player is computed.
     */
    public enum BlockTemperatureEngine
    {
        // Flood fill from the player, stopped by solid blocks, with distance falloff
        LEGACY,
        // Section index of the heat sources, each source fading with the distance, ignoring walls
        INDEXED
    }

    /**
     * How the indexed block sources fade with the distance.
     */
    public enum DistanceFalloff
    {
        // Full temperature in the whole cube of the source
        NONE,
        // Fades regularly until the radius of the source
        LINEAR,
        // Same curve as the legacy engine: stays strong longer, then fades faster near the radius
        LEGACY_CURVE
    }

    /**
     * How the indexed block sources are combined.
     */
    public enum SourceAggregation
    {
        // Same shaping as the legacy engine: strongest source plus a logarithmic bonus for the others
        LEGACY_SHAPED,
        // Plain sum of every source
        RAW_SUM,
        // Plain sum, limited to plus or minus the saturation limit
        SATURATING
    }

    public enum temperatureDisplayMode
    {
        SYMBOL,
        NONE
    }
}

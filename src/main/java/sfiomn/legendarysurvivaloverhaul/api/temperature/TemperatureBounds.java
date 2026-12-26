package sfiomn.legendarysurvivaloverhaul.api.temperature;

/**
 * Numeric storage bounds of the player temperatures (body and target), independent of the {@link TemperatureEnum} condition
 * thresholds. The thresholds say how a temperature feels, these bounds only say which values can be stored.
 * <p>
 * Temperatures stay floats everywhere (simulation, NBT, network). The bounds mirror a signed byte range only as a convention.
 */
public final class TemperatureBounds
{
    public static final float MIN_BODY = -128.0f;
    public static final float MAX_BODY = 127.0f;

    private TemperatureBounds()
    {
    }

    /**
     * @return the temperature clamped to the storage bounds, or {@code fallback} if it isn't a finite number
     */
    public static float clampBody(float value, float fallback)
    {
        if (!Float.isFinite(value))
            return fallback;
        return Math.max(MIN_BODY, Math.min(MAX_BODY, value));
    }

    /**
     * @return the temperature clamped to the storage bounds, {@link TemperatureEnum#NORMAL} if it isn't a finite number
     */
    public static float clampBody(float value)
    {
        return clampBody(value, TemperatureEnum.NORMAL.getValue());
    }
}

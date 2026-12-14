package sfiomn.legendarysurvivaloverhaul.common.temperature;

/**
 * Combination of the hot and cold block sources around a position used by the legacy engine: the strongest hot and cold
 * sources count fully, the other sources only add a logarithmic bonus, and the result can't go more than 2.5 past the
 * strongest source. Shared by the legacy and the indexed engines so they combine sources the same way.
 */
public final class BlockInfluenceShaping
{
    private static final float MAX_OVER_STRONGEST = 2.5f;

    private BlockInfluenceShaping()
    {
    }

    /**
     * @param hottestValue strongest hot source (0 or more)
     * @param hotTotal     sum of every hot source, the strongest included
     * @param coldestValue strongest cold source (0 or less)
     * @param coldTotal    sum of every cold source, the strongest included
     */
    public static float shape(float hottestValue, float hotTotal, float coldestValue, float coldTotal)
    {
        hotTotal -= hottestValue;
        coldTotal -= coldestValue;

        float hotLogValue = hottestValue * (float) Math.sqrt(easyLog(hotTotal));
        float coldLogValue = coldestValue * (float) Math.sqrt(easyLog(coldTotal));

        float result = hotLogValue + coldLogValue;

        if (result > hottestValue)
            // Hotter than the hottest source
            return Math.min(hottestValue + MAX_OVER_STRONGEST, result);
        else if (result < coldestValue)
            // Colder than the coldest source
            return Math.max(coldestValue - MAX_OVER_STRONGEST, result);
        return result;
    }

    private static float easyLog(float f)
    {
        return (float) Math.log10(Math.abs(f) + 10.0f);
    }
}

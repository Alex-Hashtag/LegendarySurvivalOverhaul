package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

import sfiomn.legendarysurvivaloverhaul.common.temperature.BlockInfluenceShaping;
import sfiomn.legendarysurvivaloverhaul.util.EnumUtil;

import java.util.function.IntFunction;

/**
 * Turns the sources of a {@link TemperatureQuery} into a temperature. Positive and negative sources cancel before
 * any limit is applied.
 */
public final class SourceAggregator
{
    private SourceAggregator()
    {
    }

    /**
     * @param profiles        profile of each id of the query
     * @param saturationLimit largest temperature, hot or cold, for {@link EnumUtil.SourceAggregation#SATURATING}
     */
    public static float aggregate(TemperatureQuery query, IntFunction<TemperatureProfile> profiles, EnumUtil.SourceAggregation aggregation, float saturationLimit)
    {
        float hottest = 0.0f, hotTotal = 0.0f;
        float coldest = 0.0f, coldTotal = 0.0f;

        for (int i = 0; i < query.profileCount(); i++)
        {
            int profileId = query.profileId(i);
            float strength = profiles.apply(profileId).strength();
            float total = strength * query.weight(profileId);
            float strongest = strength * query.maxWeight(profileId);
            if (strength > 0)
            {
                hotTotal += total;
                hottest = Math.max(hottest, strongest);
            } else if (strength < 0)
            {
                coldTotal += total;
                coldest = Math.min(coldest, strongest);
            }
        }

        return switch (aggregation)
        {
            case LEGACY_SHAPED -> BlockInfluenceShaping.shape(hottest, hotTotal, coldest, coldTotal);
            case RAW_SUM -> hotTotal + coldTotal;
            case SATURATING -> Math.max(-saturationLimit, Math.min(saturationLimit, hotTotal + coldTotal));
        };
    }
}

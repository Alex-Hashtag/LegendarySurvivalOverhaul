package sfiomn.legendarysurvivaloverhaul.common.integration.sereneseasons;

import sfiomn.legendarysurvivaloverhaul.common.ships.Ships;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import sereneseasons.api.season.ISeasonState;
import sereneseasons.api.season.Season;
import sereneseasons.api.season.SeasonHelper;
import sereneseasons.init.ModConfig;
import sereneseasons.init.ModFertility;
import sereneseasons.init.ModTags;
import sereneseasons.season.SeasonTime;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.util.MathUtil;

import static sereneseasons.init.ModTags.Biomes.BLACKLISTED_BIOMES;
import static sereneseasons.init.ModTags.Biomes.TROPICAL_BIOMES;

public class SereneSeasonsUtil
{
    public static double averageSeasonTemperature;
    public static double averageTropicalSeasonTemperature;

    public static Component seasonTooltip(BlockPos blockPos, Level level)
    {
        if (!hasSeasons(level))
            return Component.translatable("message.legendarysurvivaloverhaul.sereneseasons.no_season_dimension");

        SeasonType seasonType = getSeasonType(level.getBiome(Ships.toWorld(level, blockPos)));
        ISeasonState season = SeasonHelper.getSeasonState(level);
        int subSeasonDuration = (int) ((double) season.getSubSeasonDuration() / (double) season.getDayDuration());

        StringBuilder subSeasonName = new StringBuilder();
        if (seasonType == SeasonType.NO_SEASON)
        {
            return Component.translatable("message.legendarysurvivaloverhaul.sereneseasons.no_season_info");

        } else if (seasonType == SeasonType.TROPICAL_SEASON)
        {
            for (String word : season.getTropicalSeason().toString().split("_", 0))
            {
                subSeasonName.append(word.charAt(0)).append(word.substring(1).toLowerCase()).append(" ");
            }
            return Component.translatable("message.legendarysurvivaloverhaul.sereneseasons.season_info",
                    subSeasonName.toString(),
                    ((season.getDay() + subSeasonDuration) % (subSeasonDuration * 2)) + 1,
                    subSeasonDuration * 2);

        } else
        {
            for (String word : season.getSubSeason().toString().split("_", 0))
            {
                subSeasonName.append(word.charAt(0)).append(word.substring(1).toLowerCase()).append(" ");
            }
            return Component.translatable("message.legendarysurvivaloverhaul.sereneseasons.season_info",
                    subSeasonName.toString(),
                    (season.getDay() % subSeasonDuration) + 1,
                    subSeasonDuration);
        }
    }

    public static SeasonType getSeasonType(Holder<Biome> biome)
    {
        if (Config.Baked.ssTropicalSeasonsEnabled && biome.is(TROPICAL_BIOMES))
            return SeasonType.TROPICAL_SEASON;
        else if (!Config.Baked.ssDefaultSeasonEnabled && biome.is(BLACKLISTED_BIOMES))
            return SeasonType.NO_SEASON;
        return SeasonType.NORMAL_SEASON;
    }

    public static boolean isGlassAboveBlock(Level world, BlockPos cropPos)
    {
        for (int i = 0; i < 16; ++i)
        {
            if (world.getBlockState(cropPos.offset(0, i + 1, 0)).is(ModTags.Blocks.GREENHOUSE_GLASS))
            {
                return true;
            }
        }

        return false;
    }

    public static boolean plantCanGrow(Level level, BlockPos pos, BlockState plant)
    {
        ResourceLocation resourceLocation = BuiltInRegistries.BLOCK.getKey(plant.getBlock());
        if (resourceLocation != null)
        {
            boolean isFertile = ModFertility.isCropFertile(resourceLocation.getPath(), level, pos);
            if (ModConfig.fertility.seasonalCrops && ModFertility.isCrop(plant) && !isFertile && !isGlassAboveBlock(level, pos))
            {
                return ModConfig.fertility.outOfSeasonCropBehavior != 1 && ModConfig.fertility.outOfSeasonCropBehavior != 2;
            }
        }
        return true;
    }

    public static double getTimeInSeasonCycle(Level level)
    {
        int seasonCycleTicks = SeasonHelper.getSeasonState(level).getSeasonCycleTicks();
        return (float) seasonCycleTicks / (float) SeasonTime.ZERO.getCycleDuration();
    }

    public static boolean hasSeasons(Level level)
    {
        return ModConfig.seasons.isDimensionWhitelisted(level.dimension());
    }

    public static float getSeasonModifier(double previousSeasonModifier, double currentSeasonModifier, double nextSeasonModifier, int time, int subSeasonDuration)
    {
        return time < subSeasonDuration / 2 ?
                calculateSinusoidalBetweenSeasons(previousSeasonModifier, currentSeasonModifier, time + (subSeasonDuration / 2), subSeasonDuration) :
                calculateSinusoidalBetweenSeasons(currentSeasonModifier, nextSeasonModifier, time - (subSeasonDuration / 2), subSeasonDuration);
    }

    public static float calculateSinusoidalBetweenSeasons(double previousSeasonModifier, double nextSeasonModifier, int time, int subSeasonDuration)
    {
        double tempDiff = nextSeasonModifier - previousSeasonModifier;
        // PI / 2 = 1.5707963267948966
        double seasonModifier = (Math.sin(((time * Math.PI) / subSeasonDuration) - 1.5707963267948966) + 1) * (tempDiff / 2) + previousSeasonModifier;
        return MathUtil.round((float) seasonModifier, 2);
    }

    public static void initAverageTemperatures()
    {
        averageSeasonTemperature += Config.Baked.ssEarlyAutumnModifier;
        averageSeasonTemperature += Config.Baked.ssEarlySpringModifier;
        averageSeasonTemperature += Config.Baked.ssEarlySummerModifier;
        averageSeasonTemperature += Config.Baked.ssEarlyWinterModifier;
        averageSeasonTemperature += Config.Baked.ssMidAutumnModifier;
        averageSeasonTemperature += Config.Baked.ssMidSpringModifier;
        averageSeasonTemperature += Config.Baked.ssMidSummerModifier;
        averageSeasonTemperature += Config.Baked.ssMidWinterModifier;
        averageSeasonTemperature += Config.Baked.ssLateAutumnModifier;
        averageSeasonTemperature += Config.Baked.ssLateSpringModifier;
        averageSeasonTemperature += Config.Baked.ssLateSummerModifier;
        averageSeasonTemperature += Config.Baked.ssLateWinterModifier;
        averageSeasonTemperature /= 12;

        averageTropicalSeasonTemperature += Config.Baked.ssEarlyWetSeasonModifier;
        averageTropicalSeasonTemperature += Config.Baked.ssEarlyDrySeasonModifier;
        averageTropicalSeasonTemperature += Config.Baked.ssMidWetSeasonModifier;
        averageTropicalSeasonTemperature += Config.Baked.ssMidDrySeasonModifier;
        averageTropicalSeasonTemperature += Config.Baked.ssLateWetSeasonModifier;
        averageTropicalSeasonTemperature += Config.Baked.ssLateDrySeasonModifier;
        averageTropicalSeasonTemperature /= 6;
    }

    public enum TropicalSeason
    {
        DRY(Season.TropicalSeason.EARLY_DRY, Season.TropicalSeason.MID_DRY, Season.TropicalSeason.LATE_DRY),
        WET(Season.TropicalSeason.EARLY_WET, Season.TropicalSeason.MID_WET, Season.TropicalSeason.LATE_WET);

        public final Season.TropicalSeason earlyTropicalSeason;
        public final Season.TropicalSeason midTropicalSeason;
        public final Season.TropicalSeason lateTropicalSeason;

        TropicalSeason(Season.TropicalSeason earlyTropicalSeason, Season.TropicalSeason midTropicalSeason, Season.TropicalSeason lateTropicalSeason)
        {
            this.earlyTropicalSeason = earlyTropicalSeason;
            this.midTropicalSeason = midTropicalSeason;
            this.lateTropicalSeason = lateTropicalSeason;
        }

        public static TropicalSeason getTropicalSeason(Season.TropicalSeason subTropicalSeason)
        {
            for (TropicalSeason season : values())
            {
                if (subTropicalSeason == season.earlyTropicalSeason ||
                        subTropicalSeason == season.midTropicalSeason ||
                        subTropicalSeason == season.lateTropicalSeason)
                {
                    return season;
                }
            }
            return null;
        }
    }

    public enum SeasonType
    {
        NO_SEASON(0.9f),
        TROPICAL_SEASON(0.1f),
        NORMAL_SEASON(0.0f);

        public final float propertyValue;

        SeasonType(float propertyValue)
        {
            this.propertyValue = propertyValue;
        }
    }
}

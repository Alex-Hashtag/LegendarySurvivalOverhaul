package sfiomn.legendarysurvivaloverhaul.common.temperature.debug;

import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureEnum;
import sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureUtil;
import sfiomn.legendarysurvivaloverhaul.common.attachments.temperature.TemperatureAttachment;
import sfiomn.legendarysurvivaloverhaul.common.attachments.wetness.WetnessAttachment;
import sfiomn.legendarysurvivaloverhaul.common.hotspring.HotSpring;
import sfiomn.legendarysurvivaloverhaul.common.hotspring.HotSpringManager;
import sfiomn.legendarysurvivaloverhaul.common.ships.Ships;
import sfiomn.legendarysurvivaloverhaul.common.temperature.BlockModifier;
import sfiomn.legendarysurvivaloverhaul.common.temperature.BodyHeatModifier;
import sfiomn.legendarysurvivaloverhaul.common.temperature.Insulation;
import sfiomn.legendarysurvivaloverhaul.common.temperature.LegacyBlockInfluenceCalculator;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureIndexManager;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureProfile;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureQuery;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureSourceIndex;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.registry.TemperatureModifierRegistry;
import sfiomn.legendarysurvivaloverhaul.util.AttachmentUtil;
import sfiomn.legendarysurvivaloverhaul.util.EnclosedSpace;
import sfiomn.legendarysurvivaloverhaul.util.WorldUtil;
import sfiomn.legendarysurvivaloverhaul.util.internal.TemperatureUtilInternal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Text of the temperature debug overlay. Everything is computed on the server, from what the player's temperature really uses.
 */
final class TemperatureDebugText
{
    private static final int MAX_SOURCE_LINES = 6;
    private static final LegacyBlockInfluenceCalculator LEGACY_CALCULATOR = new LegacyBlockInfluenceCalculator();

    private record SourceLine(String name, long count, float temperature)
    {
    }

    private TemperatureDebugText()
    {
    }

    static List<String> build(ServerPlayer player)
    {
        ServerLevel level = player.serverLevel();
        BlockPos pos = WorldUtil.getSidedBlockPos(level, player);
        List<String> lines = new ArrayList<>();

        lines.add("Temperature debug");
        if (!Config.Baked.temperatureEnabled)
            lines.add("Temperature is disabled in the config");
        addBody(lines, player, level, pos);
        lines.add("");
        addWorld(lines, player, level, pos);
        lines.add("");
        addBlocks(lines, level, pos, player.position());
        addSprings(lines, level, pos);
        return lines;
    }

    private static void addBody(List<String> lines, ServerPlayer player, ServerLevel level, BlockPos pos)
    {
        List<String> influences = new ArrayList<>();
        float target = TemperatureUtilInternal.calculatePlayerTargetTemperature(player, (modifierId, dynamic, worldInfluence, playerInfluence) -> {
            if (worldInfluence == 0.0f && playerInfluence == 0.0f)
                return;
            String influence = shortName(modifierId) + (dynamic ? " (dynamic):" : ":");
            if (worldInfluence != 0.0f)
                influence += format(" %+.2f world", worldInfluence);
            if (playerInfluence != 0.0f)
                influence += format(" %+.2f player", playerInfluence);
            influences.add(influence);
        });

        TemperatureAttachment temperature = AttachmentUtil.getTempAttachment(player);
        boolean frozen = player.isCreative() || player.isSpectator();
        lines.add(format("Body: %.2f %s%s", temperature.getTemperatureLevel(), temperature.getTemperatureEnum(), frozen ? " (not updated in creative)" : ""));
        if (!frozen)
            lines.add("Consequences: " + (temperature.getConsequences().isEmpty() ? "none" : temperature.getConsequences()));
        lines.add(format("Target: %.1f %s", target, TemperatureEnum.get(target)));
        Insulation insulation = Insulation.of(player);
        lines.add(format("Speed: getting hotter %.0f%%, colder %.0f%%", insulation.heatSpeed() * 100, insulation.coldSpeed() * 100));
        lines.add(format("World: %.1f", TemperatureUtil.getWorldTemperature(level, pos)));
        lines.add("");
        lines.addAll(influences);
    }

    private static void addWorld(List<String> lines, ServerPlayer player, ServerLevel level, BlockPos pos)
    {
        var biome = level.getBiome(pos);
        Biome.ClimateSettings climate = biome.value().getModifiedClimateSettings();
        lines.add("Biome: " + biome.unwrapKey().map(key -> shortName(key.location())).orElse("?")
                + format(" (temperature %.2f, humidity %.2f)", climate.temperature(), climate.downfall()));
        lines.add(format("Dimension: %s, altitude: %d, time: %d", shortName(level.dimension().location()), pos.getY(), level.getDayTime() % 24000));
        lines.add(format("Weather: %s, sky visible: %s, underground: %.0f%%",
                level.isThundering() ? "thunder" : level.isRaining() ? "rain" : "clear", level.canSeeSky(pos) ? "yes" : "no",
                level.dimensionType().hasCeiling() ? 0.0f : WorldUtil.getUndergroundEffectAtPos(level, pos) * 100.0f));
        if (Config.Baked.wetnessEnabled)
            lines.add(format("Wetness: %d / %d", AttachmentUtil.getWetnessAttachment(player).getWetness(), WetnessAttachment.WETNESS_LIMIT));

        if (Ships.isLoaded())
            lines.add("Ship: " + (Ships.aboard(level, player.position()) != null ? "aboard" : TemperatureIndexManager.isNearShip(level, pos) ? "close" : "none close")
                    + (Ships.isCovered(level, player.getEyePosition()) ? ", covered by a ship" : ""));

        int maxVolume = Config.Baked.bodyHeatMaxVolume;
        int volume = BodyHeatModifier.measureSpace(player, maxVolume);
        lines.add(volume == EnclosedSpace.NOT_ENCLOSED
                ? format("Enclosed space: none (max %d)", maxVolume)
                : format("Enclosed space: %d / %d blocks", volume, maxVolume));
    }

    private static void addBlocks(List<String> lines, ServerLevel level, BlockPos pos, Vec3 exact)
    {
        long start = System.nanoTime();
        float influence = BlockModifier.get().calculate(level, pos, exact);
        long duration = System.nanoTime() - start;

        List<SourceLine> sources = new ArrayList<>();
        TemperatureSourceIndex index = TemperatureIndexManager.getIndex(level);
        TemperatureIndexManager.Stats stats = TemperatureIndexManager.getStats(level);
        if (index != null && stats != null)
        {
            lines.add("Block engine: INDEXED, " + Config.Baked.indexedSourceAggregation + ", falloff " + Config.Baked.indexedDistanceFalloff + (Config.Baked.indexedWallsBlockHeat ? ", walls" : ", no walls"));
            lines.add(format("Index: %d chunks, %d sections with sources, max radius %d", stats.loadedChunks(), stats.sourceSections(), stats.maxRadius()));
            lines.add(format("Sections to scan: %d, to reconcile: %d", stats.pendingSections(), stats.reconcileSections()));

            TemperatureQuery query = TemperatureIndexManager.querySources(level, pos, exact, null);
            for (int i = 0; i < query.profileCount(); i++)
            {
                TemperatureProfile profile = query.profile(query.profileId(i));
                long count = query.count(query.profileId(i));
                sources.add(new SourceLine(format("%+.1f radius %d", profile.strength(), profile.radius()), count, profile.strength() * query.weight(query.profileId(i))));
            }
        } else
        {
            lines.add("Block engine: LEGACY" + (TemperatureIndexManager.isEngineSelected() ? " (index not ready)" : ""));
            int[] reached = new int[1];
            Map<String, SourceLine> sourcesByBlock = new HashMap<>();
            LEGACY_CALCULATOR.visitSpread(level, pos, (spreadPoint, temperature) -> {
                reached[0]++;
                if (temperature == 0.0f)
                    return;
                String name = shortName(BuiltInRegistries.BLOCK.getKey(spreadPoint.blockState().getBlock()));
                sourcesByBlock.merge(name, new SourceLine(name, 1, temperature),
                        (a, b) -> new SourceLine(name, a.count + b.count, a.temperature + b.temperature));
            });
            lines.add(format("Blocks reached: %d, max distance %d", reached[0], LegacyBlockInfluenceCalculator.tempInfluenceMaximumDist()));
            sources.addAll(sourcesByBlock.values());
        }
        lines.add(format("Block influence: %+.2f in %.3f ms", influence, duration / 1.0e6));

        sources.sort(Comparator.comparingDouble((SourceLine source) -> Math.abs(source.temperature)).reversed());
        for (SourceLine source : sources.subList(0, Math.min(MAX_SOURCE_LINES, sources.size())))
            lines.add(format("%s x%d: %+.1f", source.name, source.count, source.temperature));
        if (sources.size() > MAX_SOURCE_LINES)
            lines.add(format("and %d more", sources.size() - MAX_SOURCE_LINES));
    }

    /** Nothing without hot stones, like most of the time. */
    private static void addSprings(List<String> lines, ServerLevel level, BlockPos pos)
    {
        HotSpringManager.Stats stats = HotSpringManager.getStats(level);
        if (stats.stones() == 0)
            return;

        lines.add("");
        lines.add(format("Hot springs: %d, %d blocks of water, %d hot stones%s", stats.springs(), stats.waterBlocks(), stats.stones(),
                stats.pendingStones() > 0 ? format(" (%d to search)", stats.pendingStones()) : ""));

        boolean inSpring = false;
        HotSpring nearest = null;
        int nearestDistance = Integer.MAX_VALUE;
        for (HotSpring spring : HotSpringManager.getSprings(level))
        {
            if (spring.contains(pos))
            {
                inSpring = true;
                lines.add("In a spring: " + describe(spring));
                continue;
            }
            for (LongIterator stones = spring.stones().iterator(); stones.hasNext(); )
            {
                int distance = pos.distManhattan(BlockPos.of(stones.nextLong()));
                if (distance < nearestDistance)
                {
                    nearestDistance = distance;
                    nearest = spring;
                }
            }
        }

        if (inSpring)
            lines.add(format("Spring temperature here: %+.1f, steam from %.1f", HotSpringManager.temperatureAt(level, pos), Config.Baked.hotSpringSteamTemperature));
        else if (nearest != null)
            lines.add(format("Not in a spring. Nearest, stone %d blocks away: ", nearestDistance) + describe(nearest));
        else
            lines.add("Not in a spring");
    }

    private static String describe(HotSpring spring)
    {
        if (spring.waterBlocks() == 0)
            return format("%+.1f, %d stones, no water", spring.heat(), spring.stoneCount());
        return format("%+.1f, %d stones, %d blocks", spring.heat(), spring.stoneCount(), spring.waterBlocks())
                + (spring.isLimited() ? format(", limit of %d reached", Config.Baked.hotSpringMaxBlocks) : "")
                + (spring.reachedUnloaded() ? ", goes on in unloaded chunks" : "")
                + (spring.isOutdated() ? ", changed" : "");
    }

    private static String shortName(ResourceLocation id)
    {
        String namespace = id.getNamespace();
        boolean obvious = namespace.equals(ResourceLocation.DEFAULT_NAMESPACE) || namespace.equals(LegendarySurvivalOverhaul.MOD_ID);
        return obvious ? id.getPath() : id.toString();
    }

    private static String format(String format, Object... args)
    {
        return String.format(Locale.ROOT, format, args);
    }
}

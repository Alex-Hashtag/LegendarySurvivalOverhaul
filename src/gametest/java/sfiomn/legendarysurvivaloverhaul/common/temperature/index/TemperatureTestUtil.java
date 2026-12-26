package sfiomn.legendarysurvivaloverhaul.common.temperature.index;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.LogicalSide;
import sfiomn.legendarysurvivaloverhaul.common.temperature.LegacyBlockInfluenceCalculator;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Shared by the temperature tests and the benchmark.
 */
public final class TemperatureTestUtil
{
    private static final int MAX_TICKS = 100000;

    /** Time in ms to index every loaded chunk of a level. */
    public record IndexBuild(int ticks, double total, double worstTick)
    {
    }

    /** Differences between the engines, sorted. */
    public record Comparison(double[] differences, int heated, double legacyAverage, double indexedAverage)
    {
        /** @return the part of the positions with at most this difference */
        public double within(double tolerance)
        {
            return (double) Arrays.stream(differences).filter(difference -> difference <= tolerance).count() / differences.length;
        }

        public double worst()
        {
            return differences[differences.length - 1];
        }

        @Override
        public String toString()
        {
            return String.format(Locale.ROOT, "%d positions, %d with heat or cold, %.1f%% within 0.1, %.1f%% within 0.5, worst %.2f, average legacy %.3f indexed %.3f",
                    differences.length, heated, within(0.1) * 100, within(0.5) * 100, worst(), legacyAverage, indexedAverage);
        }
    }

    private TemperatureTestUtil()
    {
    }

    /** Forget the index and build it again at once from the loaded chunks, with the real tick of the engine. */
    public static IndexBuild buildIndex(ServerLevel level)
    {
        TemperatureProfileRegistry.invalidate();
        double total = 0, worst = 0;
        for (int ticks = 1; ticks <= MAX_TICKS; ticks++)
        {
            long start = System.nanoTime();
            MinecraftForge.EVENT_BUS.post(new TickEvent.LevelTickEvent(LogicalSide.SERVER, TickEvent.Phase.END, level, () -> true));
            double duration = (System.nanoTime() - start) / 1.0e6;
            total += duration;
            worst = Math.max(worst, duration);
            TemperatureIndexManager.Stats stats = TemperatureIndexManager.getStats(level);
            if (stats != null && stats.pendingSections() == 0)
                return new IndexBuild(ticks, total, worst);
        }
        throw new IllegalStateException("The index is never ready, is the INDEXED engine selected?");
    }

    public static Comparison compare(ServerLevel level, List<BlockPos> positions)
    {
        LegacyBlockInfluenceCalculator legacy = new LegacyBlockInfluenceCalculator();
        double[] differences = new double[positions.size()];
        double legacySum = 0, indexedSum = 0;
        int heated = 0;
        for (int i = 0; i < differences.length; i++)
        {
            double expected = legacy.calculate(level, positions.get(i));
            double actual = TemperatureIndexManager.query(level, positions.get(i));
            differences[i] = Math.abs(expected - actual);
            legacySum += expected;
            indexedSum += actual;
            if (expected != 0)
                heated++;
        }
        Arrays.sort(differences);
        return new Comparison(differences, heated, legacySum / differences.length, indexedSum / differences.length);
    }
}

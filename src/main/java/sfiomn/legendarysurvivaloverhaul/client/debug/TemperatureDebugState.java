package sfiomn.legendarysurvivaloverhaul.client.debug;

import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.common.temperature.debug.TemperatureDebugMode;
import sfiomn.legendarysurvivaloverhaul.network.payloads.TemperatureDebugViewPayload;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Last temperature debug data received from the server. Referenced by the payloads, so it must not use client classes.
 */
public final class TemperatureDebugState
{
    private static List<String> lines = List.of();
    private static final Map<TemperatureDebugMode, TemperatureDebugViewPayload> VIEWS = new EnumMap<>(TemperatureDebugMode.class);

    private TemperatureDebugState()
    {
    }

    public static void setLines(List<String> newLines)
    {
        lines = newLines;
    }

    public static void setView(TemperatureDebugViewPayload view)
    {
        if (view.visible())
            VIEWS.put(view.mode(), view);
        else
            VIEWS.remove(view.mode());
    }

    public static List<String> getLines()
    {
        return lines;
    }

    @Nullable
    public static TemperatureDebugViewPayload getView(TemperatureDebugMode mode)
    {
        return VIEWS.get(mode);
    }

    public static boolean hasViews()
    {
        return !VIEWS.isEmpty();
    }

    public static void clear()
    {
        lines = List.of();
        VIEWS.clear();
    }
}

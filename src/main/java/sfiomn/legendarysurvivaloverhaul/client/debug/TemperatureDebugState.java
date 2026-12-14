package sfiomn.legendarysurvivaloverhaul.client.debug;

import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.common.temperature.debug.TemperatureDebugMode;
import sfiomn.legendarysurvivaloverhaul.network.packets.TemperatureDebugViewPacket;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Last temperature debug data received from the server. Referenced by the packets, so it must not use client classes.
 */
public final class TemperatureDebugState
{
    private static List<String> lines = List.of();
    private static final Map<TemperatureDebugMode, TemperatureDebugViewPacket> VIEWS = new EnumMap<>(TemperatureDebugMode.class);

    private TemperatureDebugState()
    {
    }

    public static void setLines(List<String> newLines)
    {
        lines = newLines;
    }

    public static void setView(TemperatureDebugViewPacket view)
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
    public static TemperatureDebugViewPacket getView(TemperatureDebugMode mode)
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

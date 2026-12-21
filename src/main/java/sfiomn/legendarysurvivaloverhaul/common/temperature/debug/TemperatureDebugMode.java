package sfiomn.legendarysurvivaloverhaul.common.temperature.debug;

import java.util.Locale;

/**
 * What a player can display with the "/temperature debug" command.
 */
public enum TemperatureDebugMode
{
    // Text at the top right of the screen
    OVERLAY("Info at the top right of the screen"),
    // Heat and cold source blocks around the player
    SOURCES("Heat and cold source blocks"),
    // What the block temperature engine works with: the indexed sections, or the blocks reached by the legacy spread
    SYSTEM("Block engine: indexed sections, or the blocks reached by the legacy spread"),
    // Block temperature on the ground around the player, with the hot springs
    HEATMAP("Block and hot spring temperature on the ground"),
    // The hot stones and the top of the water they heat
    SPRINGS("Hot springs: the hot stones and the water they heat");

    public final String description;

    TemperatureDebugMode(String description)
    {
        this.description = description;
    }

    public String commandName()
    {
        return name().toLowerCase(Locale.ROOT);
    }
}

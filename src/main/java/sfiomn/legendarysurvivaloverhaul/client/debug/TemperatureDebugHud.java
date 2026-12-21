package sfiomn.legendarysurvivaloverhaul.client.debug;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.CustomizeGuiOverlayEvent;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.capabilities.temperature.TemperatureCapability;
import sfiomn.legendarysurvivaloverhaul.common.temperature.debug.TemperatureDebugMode;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.network.packets.TemperatureDebugViewPacket;
import sfiomn.legendarysurvivaloverhaul.util.CapabilityUtil;
import sfiomn.legendarysurvivaloverhaul.util.WorldUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Temperature lines of the F3 screen, and the overlay of the "/temperature debug" command at the top right of the screen.
 */
@Mod.EventBusSubscriber(modid = LegendarySurvivalOverhaul.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class TemperatureDebugHud
{
    // Same look as the F3 screen
    private static final int LINE_HEIGHT = 9;
    private static final int BACKGROUND_COLOR = 0x90505050;
    private static final int TEXT_COLOR = 0xE0E0E0;

    private static final int WORLD_TEMPERATURE_INTERVAL = 20;
    private static float worldTemperature;
    private static int worldTemperatureTick = -WORLD_TEMPERATURE_INTERVAL;

    private TemperatureDebugHud()
    {
    }

    @SubscribeEvent
    public static void onDebugScreen(CustomizeGuiOverlayEvent.DebugText event)
    {
        Player player = Minecraft.getInstance().player;
        // Forge also posts this event when the F3 screen is closed
        if (player == null || !Config.Baked.temperatureEnabled || !Minecraft.getInstance().options.renderDebug)
            return;

        TemperatureCapability temperature = CapabilityUtil.getTempCapability(player);
        boolean frozen = player.isCreative() || player.isSpectator();
        List<String> lines = event.getLeft();
        lines.add("");
        if (Config.Baked.hideInfoFromDebug && !frozen)
        {
            // The exact values need a thermometer, only tell what the temperature symbol already shows
            lines.add("Temperature: " + temperature.getTemperatureEnum());
            return;
        }

        String body = String.format(Locale.ROOT, "Temperature: %.2f %s", temperature.getTemperatureLevel(), temperature.getTemperatureEnum());
        // The server doesn't update the temperature of creative players
        lines.add(frozen ? body + " (not updated in creative)" : body + String.format(Locale.ROOT, ", target: %.1f", temperature.getTargetTemperatureLevel()));
        String world = String.format(Locale.ROOT, "World temperature: %.1f", getWorldTemperature(player));
        if (Config.Baked.wetnessEnabled)
            world += ", wetness: " + CapabilityUtil.getWetnessCapability(player).getWetness();
        lines.add(world);
    }

    /**
     * Too expensive to compute each frame.
     */
    private static float getWorldTemperature(Player player)
    {
        if (Math.abs(player.tickCount - worldTemperatureTick) >= WORLD_TEMPERATURE_INTERVAL)
        {
            worldTemperatureTick = player.tickCount;
            worldTemperature = WorldUtil.calculateClientWorldEntityTemperature(player.level(), player);
        }
        return worldTemperature;
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event)
    {
        TemperatureDebugState.clear();
    }

    public static void renderOverlay(GuiGraphics guiGraphics)
    {
        Minecraft minecraft = Minecraft.getInstance();
        // The right side is used by the F3 screen when it's open
        if (minecraft.options.hideGui || minecraft.options.renderDebug)
            return;

        List<String> lines = new ArrayList<>(TemperatureDebugState.getLines());
        addLegend(lines);
        Font font = minecraft.font;
        for (int i = 0; i < lines.size(); i++)
        {
            String line = lines.get(i);
            if (line.isEmpty())
                continue;
            int width = font.width(line);
            int x = guiGraphics.guiWidth() - 2 - width;
            int y = 2 + LINE_HEIGHT * i;
            guiGraphics.fill(x - 1, y - 1, x + width + 1, y + LINE_HEIGHT - 1, BACKGROUND_COLOR);
            guiGraphics.drawString(font, line, x, y, TEXT_COLOR, false);
        }
    }

    private static void addLegend(List<String> lines)
    {
        if (!TemperatureDebugState.hasViews())
            return;
        if (!lines.isEmpty())
            lines.add("");

        TemperatureDebugViewPacket sources = TemperatureDebugState.getView(TemperatureDebugMode.SOURCES);
        if (sources != null)
        {
            lines.add("Sources: " + count(sources));
            lines.add("red: hot, blue: cold, faded: doesn't count here");
        }
        TemperatureDebugViewPacket system = TemperatureDebugState.getView(TemperatureDebugMode.SYSTEM);
        if (system != null)
        {
            lines.add((system.indexed() ? "Indexed sections: " : "Legacy spread: ") + count(system));
            lines.add(system.indexed() ? "green: sparse, orange: dense" : "green: full spread capacity, red: none left");
        }
        TemperatureDebugViewPacket heatmap = TemperatureDebugState.getView(TemperatureDebugMode.HEATMAP);
        if (heatmap != null)
            lines.add("Heatmap: " + count(heatmap) + " (blocks and hot springs only)");
        TemperatureDebugViewPacket springs = TemperatureDebugState.getView(TemperatureDebugMode.SPRINGS);
        if (springs != null)
        {
            lines.add("Hot springs: " + count(springs));
            lines.add("orange: hot stone, grey: not searched yet");
            lines.add("water: blue cold, red heated, white steaming");
        }
    }

    private static String count(TemperatureDebugViewPacket view)
    {
        int shown = view.markers().size();
        return shown < view.total() ? "nearest " + shown + " of " + view.total() : String.valueOf(shown);
    }
}

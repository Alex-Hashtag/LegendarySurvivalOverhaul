package sfiomn.legendarysurvivaloverhaul.common.temperature.debug;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.TickEvent;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.network.packets.TemperatureDebugTextPacket;
import sfiomn.legendarysurvivaloverhaul.network.packets.TemperatureDebugViewPacket;
import sfiomn.legendarysurvivaloverhaul.util.WorldUtil;

import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Sends the temperature debug views to the players who switched them on with the command. The server computes everything,
 * as the index and the real player temperature only exist there. Costs nothing while nobody uses it. Never saved.
 */
@Mod.EventBusSubscriber(modid = LegendarySurvivalOverhaul.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TemperatureDebugManager
{
    public static final int PERMISSION_LEVEL = 2;

    private static final int FAST_INTERVAL = 10;
    private static final int SLOW_INTERVAL = 20;

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private static final class Session
    {
        final EnumSet<TemperatureDebugMode> modes = EnumSet.noneOf(TemperatureDebugMode.class);
        final HeatmapScan heatmap = new HeatmapScan();
        ResourceKey<Level> dimension;
        int ticks;
    }

    private TemperatureDebugManager()
    {
    }

    /**
     * @return whether the mode is now on
     */
    public static boolean toggle(ServerPlayer player, TemperatureDebugMode mode)
    {
        Session session = SESSIONS.computeIfAbsent(player.getUUID(), id -> new Session());
        if (session.modes.add(mode))
        {
            // Send the new view at the next tick
            session.ticks = 0;
            return true;
        }

        session.modes.remove(mode);
        if (mode == TemperatureDebugMode.HEATMAP)
            session.heatmap.clear();
        if (session.modes.isEmpty())
            SESSIONS.remove(player.getUUID());
        sendHidden(player, mode);
        return false;
    }

    public static void disable(ServerPlayer player)
    {
        Session session = SESSIONS.remove(player.getUUID());
        if (session != null)
            session.modes.forEach(mode -> sendHidden(player, mode));
    }

    public static Set<TemperatureDebugMode> getModes(ServerPlayer player)
    {
        Session session = SESSIONS.get(player.getUUID());
        return session == null ? Set.of() : Collections.unmodifiableSet(session.modes);
    }

    private static void sendHidden(ServerPlayer player, TemperatureDebugMode mode)
    {
        if (mode == TemperatureDebugMode.OVERLAY)
            TemperatureDebugTextPacket.sendTo(player, new TemperatureDebugTextPacket(List.of()));
        else
            TemperatureDebugViewPacket.sendTo(player, TemperatureDebugViewPacket.hidden(mode));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || SESSIONS.isEmpty())
            return;

        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers())
        {
            Session session = SESSIONS.get(player.getUUID());
            if (session == null)
                continue;
            if (player.hasPermissions(PERMISSION_LEVEL))
                tick(player, session);
            else
                disable(player);
        }
    }

    private static void tick(ServerPlayer player, Session session)
    {
        ServerLevel level = player.serverLevel();
        BlockPos pos = WorldUtil.getSidedBlockPos(level, player);
        if (session.dimension != level.dimension())
        {
            session.dimension = level.dimension();
            session.heatmap.clear();
            session.ticks = 0;
        }

        if (session.modes.contains(TemperatureDebugMode.HEATMAP))
            session.heatmap.tick(level, pos);

        if (session.ticks % FAST_INTERVAL == 0)
        {
            if (session.modes.contains(TemperatureDebugMode.OVERLAY))
                TemperatureDebugTextPacket.sendTo(player, new TemperatureDebugTextPacket(TemperatureDebugText.build(player)));
            if (session.modes.contains(TemperatureDebugMode.HEATMAP))
                TemperatureDebugViewPacket.sendTo(player, session.heatmap.payload(level, pos));
        }
        if (session.ticks % SLOW_INTERVAL == 0)
        {
            if (session.modes.contains(TemperatureDebugMode.SOURCES))
                TemperatureDebugViewPacket.sendTo(player, TemperatureDebugViews.sources(level, pos));
            if (session.modes.contains(TemperatureDebugMode.SYSTEM))
                TemperatureDebugViewPacket.sendTo(player, TemperatureDebugViews.system(level, pos));
            if (session.modes.contains(TemperatureDebugMode.SPRINGS))
                TemperatureDebugViewPacket.sendTo(player, TemperatureDebugViews.springs(level, pos));
        }
        session.ticks++;
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event)
    {
        SESSIONS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event)
    {
        SESSIONS.clear();
    }
}

package sfiomn.legendarysurvivaloverhaul.network.packets;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import sfiomn.legendarysurvivaloverhaul.client.debug.TemperatureDebugState;
import sfiomn.legendarysurvivaloverhaul.common.temperature.debug.DebugMarker;
import sfiomn.legendarysurvivaloverhaul.common.temperature.debug.TemperatureDebugMode;
import sfiomn.legendarysurvivaloverhaul.network.NetworkHandler;

import java.util.List;
import java.util.function.Supplier;

/**
 * Markers of one temperature debug view, replacing the previous ones.
 *
 * @param visible false when the view is switched off
 * @param indexed whether the indexed engine answered, or the legacy one
 * @param total   number of markers found, more than sent when there are too many to display
 */
public record TemperatureDebugViewPacket(TemperatureDebugMode mode, boolean visible, boolean indexed, int total, List<DebugMarker> markers)
{
    public static TemperatureDebugViewPacket hidden(TemperatureDebugMode mode)
    {
        return new TemperatureDebugViewPacket(mode, false, false, 0, List.of());
    }

    public static void encode(TemperatureDebugViewPacket message, FriendlyByteBuf buffer)
    {
        buffer.writeEnum(message.mode);
        buffer.writeBoolean(message.visible);
        buffer.writeBoolean(message.indexed);
        buffer.writeVarInt(message.total);
        buffer.writeCollection(message.markers, DebugMarker::write);
    }

    public static TemperatureDebugViewPacket decode(FriendlyByteBuf buffer)
    {
        return new TemperatureDebugViewPacket(buffer.readEnum(TemperatureDebugMode.class), buffer.readBoolean(), buffer.readBoolean(),
                buffer.readVarInt(), buffer.readList(DebugMarker::read));
    }

    public static void handle(TemperatureDebugViewPacket message, Supplier<NetworkEvent.Context> supplier)
    {
        NetworkEvent.Context context = supplier.get();
        if (context.getDirection() == NetworkDirection.PLAY_TO_CLIENT)
            context.enqueueWork(() -> TemperatureDebugState.setView(message));
        context.setPacketHandled(true);
    }

    public static void sendTo(ServerPlayer player, TemperatureDebugViewPacket message)
    {
        NetworkHandler.INSTANCE.send(PacketDistributor.PLAYER.with(() -> player), message);
    }
}

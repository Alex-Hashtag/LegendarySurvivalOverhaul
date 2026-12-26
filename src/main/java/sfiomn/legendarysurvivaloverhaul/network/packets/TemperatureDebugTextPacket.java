package sfiomn.legendarysurvivaloverhaul.network.packets;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import sfiomn.legendarysurvivaloverhaul.client.debug.TemperatureDebugState;
import sfiomn.legendarysurvivaloverhaul.network.NetworkHandler;

import java.util.List;
import java.util.function.Supplier;

/**
 * Lines of the temperature debug overlay. No line hides it.
 */
public record TemperatureDebugTextPacket(List<String> lines)
{
    public static void encode(TemperatureDebugTextPacket message, FriendlyByteBuf buffer)
    {
        buffer.writeCollection(message.lines, FriendlyByteBuf::writeUtf);
    }

    public static TemperatureDebugTextPacket decode(FriendlyByteBuf buffer)
    {
        return new TemperatureDebugTextPacket(buffer.readList(FriendlyByteBuf::readUtf));
    }

    public static void handle(TemperatureDebugTextPacket message, Supplier<NetworkEvent.Context> supplier)
    {
        NetworkEvent.Context context = supplier.get();
        if (context.getDirection() == NetworkDirection.PLAY_TO_CLIENT)
            context.enqueueWork(() -> TemperatureDebugState.setLines(message.lines));
        context.setPacketHandled(true);
    }

    public static void sendTo(ServerPlayer player, TemperatureDebugTextPacket message)
    {
        NetworkHandler.INSTANCE.send(PacketDistributor.PLAYER.with(() -> player), message);
    }
}

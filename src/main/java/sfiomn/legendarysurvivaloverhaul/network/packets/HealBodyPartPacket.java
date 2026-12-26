package sfiomn.legendarysurvivaloverhaul.network.packets;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import sfiomn.legendarysurvivaloverhaul.api.bodydamage.BodyDamageUtil;
import sfiomn.legendarysurvivaloverhaul.api.bodydamage.BodyPartEnum;
import sfiomn.legendarysurvivaloverhaul.network.NetworkHandler;

import java.util.function.Supplier;

/**
 * Sent by the body health screen when the player chooses a limb to heal with the healing item they just used.
 */
public record HealBodyPartPacket(int bodyPartIndex)
{
    public static void encode(HealBodyPartPacket message, FriendlyByteBuf buffer)
    {
        buffer.writeVarInt(message.bodyPartIndex);
    }

    public static HealBodyPartPacket decode(FriendlyByteBuf buffer)
    {
        return new HealBodyPartPacket(buffer.readVarInt());
    }

    public static void handle(HealBodyPartPacket message, Supplier<NetworkEvent.Context> supplier)
    {
        NetworkEvent.Context context = supplier.get();
        if (context.getDirection() == NetworkDirection.PLAY_TO_SERVER)
        {
            context.enqueueWork(() -> {
                BodyPartEnum[] bodyParts = BodyPartEnum.values();
                ServerPlayer player = context.getSender();
                if (player != null && message.bodyPartIndex >= 0 && message.bodyPartIndex < bodyParts.length)
                    BodyDamageUtil.healBodyPartWithHealingSession(player, bodyParts[message.bodyPartIndex]);
            });
        }
        context.setPacketHandled(true);
    }

    public static void sendToServer(BodyPartEnum bodyPart)
    {
        NetworkHandler.INSTANCE.sendToServer(new HealBodyPartPacket(bodyPart.ordinal()));
    }
}

package sfiomn.legendarysurvivaloverhaul.network.payloads;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.client.debug.TemperatureDebugState;

import java.util.List;

/**
 * Lines of the temperature debug overlay. No line hides it.
 */
public record TemperatureDebugTextPayload(List<String> lines) implements CustomPacketPayload
{
    public static final Type<TemperatureDebugTextPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(LegendarySurvivalOverhaul.MOD_ID, "temperature_debug_text"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TemperatureDebugTextPayload> STREAM_CODEC =
            StreamCodec.of(TemperatureDebugTextPayload::write, TemperatureDebugTextPayload::read);

    private static void write(RegistryFriendlyByteBuf buf, TemperatureDebugTextPayload payload)
    {
        buf.writeCollection(payload.lines, (b, line) -> ByteBufCodecs.STRING_UTF8.encode(b, line));
    }

    private static TemperatureDebugTextPayload read(RegistryFriendlyByteBuf buf)
    {
        return new TemperatureDebugTextPayload(buf.readList(b -> ByteBufCodecs.STRING_UTF8.decode(b)));
    }

    public static void handle(TemperatureDebugTextPayload payload, IPayloadContext context)
    {
        context.enqueueWork(() -> TemperatureDebugState.setLines(payload.lines()));
    }

    @Override
    public Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}

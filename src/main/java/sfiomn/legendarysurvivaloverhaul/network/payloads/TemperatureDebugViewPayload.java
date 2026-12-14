package sfiomn.legendarysurvivaloverhaul.network.payloads;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.client.debug.TemperatureDebugState;
import sfiomn.legendarysurvivaloverhaul.common.temperature.debug.DebugMarker;
import sfiomn.legendarysurvivaloverhaul.common.temperature.debug.TemperatureDebugMode;

import java.util.List;

/**
 * Markers of one temperature debug view, replacing the previous ones.
 *
 * @param visible false when the view is switched off
 * @param indexed whether the indexed engine answered, or the legacy one
 * @param total   number of markers found, more than sent when there are too many to display
 */
public record TemperatureDebugViewPayload(TemperatureDebugMode mode, boolean visible, boolean indexed, int total, List<DebugMarker> markers)
        implements CustomPacketPayload
{
    public static final Type<TemperatureDebugViewPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(LegendarySurvivalOverhaul.MOD_ID, "temperature_debug_view"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TemperatureDebugViewPayload> STREAM_CODEC =
            StreamCodec.of(TemperatureDebugViewPayload::write, TemperatureDebugViewPayload::read);

    private static void write(RegistryFriendlyByteBuf buf, TemperatureDebugViewPayload payload)
    {
        buf.writeEnum(payload.mode);
        buf.writeBoolean(payload.visible);
        buf.writeBoolean(payload.indexed);
        buf.writeVarInt(payload.total);
        buf.writeCollection(payload.markers, (b, marker) -> DebugMarker.write(b, marker));
    }

    private static TemperatureDebugViewPayload read(RegistryFriendlyByteBuf buf)
    {
        return new TemperatureDebugViewPayload(buf.readEnum(TemperatureDebugMode.class), buf.readBoolean(), buf.readBoolean(),
                buf.readVarInt(), buf.readList(b -> DebugMarker.read(b)));
    }

    public static TemperatureDebugViewPayload hidden(TemperatureDebugMode mode)
    {
        return new TemperatureDebugViewPayload(mode, false, false, 0, List.of());
    }

    public static void handle(TemperatureDebugViewPayload payload, IPayloadContext context)
    {
        context.enqueueWork(() -> TemperatureDebugState.setView(payload));
    }

    @Override
    public Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}

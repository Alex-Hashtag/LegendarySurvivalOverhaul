package sfiomn.legendarysurvivaloverhaul.common.temperature.debug;

import net.minecraft.network.FriendlyByteBuf;

/**
 * A block or a section to display in the world. Those of a ship have their position in its own grid, the client draws them where the ship
 * is. The meaning of the values depends on the mode:
 * <ul>
 *     <li>SOURCES: value is the temperature of the source, detail the distance it reaches (0 with the legacy engine), active if it counts
 *     at the player's position</li>
 *     <li>SYSTEM, indexed engine: pos is the lowest block of the section, detail its number of sources, active if it has a dense bucket</li>
 *     <li>SYSTEM, legacy engine: value is the part of the spread capacity left, from 0 to 1</li>
 *     <li>HEATMAP: value is the temperature of the blocks and of the hot springs at the position</li>
 *     <li>SPRINGS, active: a hot stone, value is the heat of its spring and detail its blocks of water. A stone still waiting for its
 *     spring has a detail of -1</li>
 *     <li>SPRINGS, not active: a block at the top of the water of a spring, value is the temperature the springs give there, detail is 1
 *     if it's hot enough to steam</li>
 * </ul>
 */
public record DebugMarker(long pos, float value, int detail, boolean active)
{
    public static DebugMarker read(FriendlyByteBuf buf)
    {
        return new DebugMarker(buf.readLong(), buf.readFloat(), buf.readVarInt(), buf.readBoolean());
    }

    public static void write(FriendlyByteBuf buf, DebugMarker marker)
    {
        buf.writeLong(marker.pos);
        buf.writeFloat(marker.value);
        buf.writeVarInt(marker.detail);
        buf.writeBoolean(marker.active);
    }
}

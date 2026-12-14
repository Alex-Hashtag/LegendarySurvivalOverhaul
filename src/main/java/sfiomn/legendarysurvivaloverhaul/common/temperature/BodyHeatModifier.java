package sfiomn.legendarysurvivaloverhaul.common.temperature;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import sfiomn.legendarysurvivaloverhaul.api.temperature.ModifierBase;
import sfiomn.legendarysurvivaloverhaul.common.ships.ShipPose;
import sfiomn.legendarysurvivaloverhaul.common.ships.Ships;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.util.EnclosedSpace;

import java.util.function.Predicate;

/**
 * In a small enclosed space, the player warms the air with their own body heat: the smaller the space, the warmer.
 */
public class BodyHeatModifier extends ModifierBase
{
    // Space taken by a standing player
    private static final int PLAYER_VOLUME = 2;

    public BodyHeatModifier()
    {
        super();
    }

    @Override
    public float getPlayerInfluence(Player player)
    {
        int maxVolume = Config.Baked.bodyHeatMaxVolume;
        if (maxVolume == 0 || Config.Baked.bodyHeatModifier == 0.0d)
            return 0.0f;

        int volume = measureSpace(player, maxVolume);
        return (float) Config.Baked.bodyHeatModifier * getHeatRatio(volume, maxVolume);
    }

    /**
     * @return the number of blocks of the closed space around the player, {@link EnclosedSpace#NOT_ENCLOSED} if it's open or too big
     */
    public static int measureSpace(Player player, int maxVolume)
    {
        Level level = player.level();
        // From the eyes: the feet can be in the block below, on farmland for example
        Vec3 eyes = player.getEyePosition();
        Predicate<BlockPos> isReadable = pos -> !level.isOutsideBuildHeight(pos) && level.hasChunkAt(pos);

        // The cabin of a ship, or else the room in the world: the ship can be in a hangar
        ShipPose ship = Ships.aboard(level, eyes);
        if (ship != null)
        {
            int volume = EnclosedSpace.measure(level, ship.blockAt(eyes), maxVolume, isReadable);
            if (volume != EnclosedSpace.NOT_ENCLOSED)
                return volume;
        }
        return EnclosedSpace.measure(level, BlockPos.containing(eyes), maxVolume, isReadable);
    }

    /**
     * @return 1 in a space just big enough for the player, decreasing linearly to reach 0 just past the maximum volume
     */
    static float getHeatRatio(int volume, int maxVolume)
    {
        if (volume == EnclosedSpace.NOT_ENCLOSED || volume > maxVolume)
            return 0.0f;
        if (volume <= PLAYER_VOLUME)
            return 1.0f;
        return (float) (maxVolume + 1 - volume) / (maxVolume + 1 - PLAYER_VOLUME);
    }
}

package sfiomn.legendarysurvivaloverhaul.common.temperature;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.api.temperature.ModifierBase;
import sfiomn.legendarysurvivaloverhaul.common.hotspring.HotSpringManager;

/**
 * Temperature of the water of a hot spring, for whoever is in it. See {@link HotSpringManager}.
 */
public class HotSpringModifier extends ModifierBase
{
    @Override
    public float getWorldInfluence(@Nullable Player player, Level level, BlockPos pos)
    {
        return HotSpringManager.temperatureAt(level, pos);
    }
}

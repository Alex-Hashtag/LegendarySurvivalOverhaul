package sfiomn.legendarysurvivaloverhaul.common.integration.beachparty;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;

import javax.annotation.Nonnull;

/**
 * Shade from the parasol and the hooded chair of Beachparty.
 * <p>
 * The blocks are found by their id and never by their class: Beachparty moved and removed classes between versions
 * (its chair entity is gone in 2.1.6), which crashed the game the first time a player was ticked.
 */
public class BeachpartyUtil
{
    private static final ResourceLocation HOODED_BEACH_CHAIR = ResourceLocation.fromNamespaceAndPath("beachparty", "hooded_beach_chair");
    private static final ResourceLocation BEACH_PARASOL = ResourceLocation.fromNamespaceAndPath("beachparty", "beach_parasol");

    private static boolean is(BlockState state, ResourceLocation id)
    {
        return id.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    public static boolean isUnderParasol(Level level, Player player, BlockPos pos)
    {
        if (!LegendarySurvivalOverhaul.beachpartyLoaded)
            return false;

        // Sitting in a hooded chair: its upper part is over the player
        if (player != null && player.getVehicle() != null && is(level.getBlockState(player.blockPosition().above()), HOODED_BEACH_CHAIR))
            return true;

        BlockState above = level.getBlockState(pos.above());
        if (!is(above, BEACH_PARASOL))
            return false;
        return !above.hasProperty(BlockStateProperties.OPEN) || above.getValue(BlockStateProperties.OPEN);
    }

    public static boolean canProvideShade(@Nonnull ResourceLocation itemRegistryName)
    {
        return LegendarySurvivalOverhaul.beachpartyLoaded && (itemRegistryName.equals(HOODED_BEACH_CHAIR) || itemRegistryName.equals(BEACH_PARASOL));
    }
}

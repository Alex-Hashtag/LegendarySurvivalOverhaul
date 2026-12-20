package sfiomn.legendarysurvivaloverhaul.common.fluids;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.common.blocks.FreshWaterBlock;
import sfiomn.legendarysurvivaloverhaul.registry.BlockRegistry;
import sfiomn.legendarysurvivaloverhaul.registry.FluidRegistry;

/**
 * What the rest of the mod needs to know about fresh water: where it is, and taking a portion out of a source.
 */
public final class FreshWater
{
    // The look of a clear spring: the water colour of the biome is pulled this much towards this turquoise, and the water
    // lets more of what is under it show. The texture of the bucket (fresh_water_bucket.png) was made with the same colour
    private static final float COLOR_STRENGTH = 0.8f;
    private static final int SPRING_COLOR = 0x22D6DC;
    private static final float OPACITY = 0.8f;

    private FreshWater()
    {
    }

    public static boolean isFreshWater(FluidState fluidState)
    {
        return fluidState.getType().isSame(FluidRegistry.FRESH_WATER.get());
    }

    public static boolean isSource(BlockState state)
    {
        return state.is(BlockRegistry.FRESH_WATER.get()) && state.getValue(LiquidBlock.LEVEL) == 0;
    }

    public static boolean isSource(BlockGetter level, BlockPos pos)
    {
        return isSource(level.getBlockState(pos));
    }

    /**
     * @return the fresh water source the player looks at, or null
     */
    @Nullable
    public static BlockPos getSourceLookedAt(Player player, double distance)
    {
        HitResult hit = player.pick(distance, 0.0F, true);
        if (hit.getType() != HitResult.Type.BLOCK)
            return null;
        BlockPos pos = ((BlockHitResult) hit).getBlockPos();
        return isSource(player.level(), pos) ? pos : null;
    }

    /**
     * Takes one portion out of the source at this position, which disappears with its last portion. Nothing is taken for
     * creative players. Server side only.
     *
     * @return false when there is no fresh water source there
     */
    public static boolean consume(Level level, BlockPos pos, @Nullable Player player)
    {
        BlockState state = level.getBlockState(pos);
        if (!isSource(state))
            return false;
        if (level.isClientSide || (player != null && player.getAbilities().instabuild))
            return true;

        int uses = state.getValue(FreshWaterBlock.USES);
        if (uses <= 1)
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        else
            level.setBlock(pos, state.setValue(FreshWaterBlock.USES, uses - 1), 3); // With updates: the water flowing out of it shrinks too
        level.gameEvent(player, GameEvent.FLUID_PICKUP, pos);
        return true;
    }

    /**
     * Same as {@link #consume(Level, BlockPos, Player)}, for the source the player looks at
     */
    public static void consumeLookedAt(Player player, double distance)
    {
        BlockPos pos = getSourceLookedAt(player, distance);
        if (pos != null)
            consume(player.level(), pos, player);
    }

    /**
     * @return the colour (ARGB) of fresh water where vanilla water has this colour
     */
    public static int tint(int waterColor)
    {
        int a = Math.round((waterColor >>> 24) * OPACITY);
        int r = blendChannel(waterColor >> 16 & 0xFF, SPRING_COLOR >> 16 & 0xFF);
        int g = blendChannel(waterColor >> 8 & 0xFF, SPRING_COLOR >> 8 & 0xFF);
        int b = blendChannel(waterColor & 0xFF, SPRING_COLOR & 0xFF);
        return a << 24 | r << 16 | g << 8 | b;
    }

    private static int blendChannel(int channel, int spring)
    {
        return Math.round(channel + (spring - channel) * COLOR_STRENGTH);
    }
}

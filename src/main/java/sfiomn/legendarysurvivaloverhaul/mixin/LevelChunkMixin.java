package sfiomn.legendarysurvivaloverhaul.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sfiomn.legendarysurvivaloverhaul.common.hotspring.HotSpringManager;

/**
 * Tells the hot springs about every block change, on the server and on the client. The block events of NeoForge miss the
 * client and the changes made without block updates.
 * <p>
 * Same hook as the balloons of Create Aeronautics (its LevelChunkMixin, by The Simulated Team / The Creators of
 * Aeronautics, MIT license).
 */
@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin
{
    @Shadow
    @Final
    Level level;

    // Returns the state replaced, null when nothing changed
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void legendarysurvivaloverhaul$onBlockChanged(BlockPos pos, BlockState state, boolean isMoving, CallbackInfoReturnable<BlockState> cir)
    {
        BlockState oldState = cir.getReturnValue();
        if (oldState != null && oldState != state)
            HotSpringManager.onBlockChanged(level, pos, oldState, state);
    }
}

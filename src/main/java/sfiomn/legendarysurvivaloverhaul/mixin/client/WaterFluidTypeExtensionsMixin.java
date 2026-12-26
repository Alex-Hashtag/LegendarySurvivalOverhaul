package sfiomn.legendarysurvivaloverhaul.mixin.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sfiomn.legendarysurvivaloverhaul.common.fluids.FreshWater;

/**
 * Fresh water has the fluid type of vanilla water, which decides the colour. This gives it its own.
 * <p>
 * The target is the client side of the water fluid type in Forge, the one place both the vanilla fluid renderer and
 * Embeddium's ask for the colour. It's an anonymous class: if Forge reorders them this finds another fluid type, or
 * nothing, and fresh water is simply drawn like water.
 */
@Mixin(targets = "net.minecraftforge.common.ForgeMod$2$1", remap = false)
public abstract class WaterFluidTypeExtensionsMixin
{
    @Inject(method = "getTintColor(Lnet/minecraft/world/level/material/FluidState;Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I",
            at = @At("RETURN"), cancellable = true, remap = false)
    private void legendarysurvivaloverhaul$tintFreshWater(FluidState state, BlockAndTintGetter level, BlockPos pos, CallbackInfoReturnable<Integer> cir)
    {
        if (FreshWater.isFreshWater(state))
            cir.setReturnValue(FreshWater.tint(cir.getReturnValue()));
    }
}

package sfiomn.legendarysurvivaloverhaul.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sfiomn.legendarysurvivaloverhaul.common.fluids.FreshWater;

/**
 * Fresh water has the fluid type of vanilla water, which decides the colour. This gives it its own.
 * <p>
 * The target is the client side of the water fluid type in NeoForge, the one place both the vanilla fluid renderer and
 * Sodium's ask for the colour. It's an anonymous class: if NeoForge reorders them this finds another fluid type, or
 * nothing, and fresh water is simply drawn like water.
 */
@Mixin(targets = "net.neoforged.neoforge.client.ClientNeoForgeMod$1", remap = false)
public abstract class WaterFluidTypeExtensionsMixin
{
    @ModifyReturnValue(method = "getTintColor(Lnet/minecraft/world/level/material/FluidState;Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I",
            at = @At("RETURN"))
    private int legendarysurvivaloverhaul$tintFreshWater(int tint, FluidState state, BlockAndTintGetter level, BlockPos pos)
    {
        return FreshWater.isFreshWater(state) ? FreshWater.tint(tint) : tint;
    }
}

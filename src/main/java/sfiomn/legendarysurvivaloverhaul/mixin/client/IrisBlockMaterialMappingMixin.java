package sfiomn.legendarysurvivaloverhaul.mixin.client;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Shader packs recognise water by its block id, listed in their block.properties, and only then give it waves, reflections
 * and refraction. Fresh water isn't in these lists, so it's given whatever the pack says about vanilla water. Only its
 * colour is different, and that comes from the tint.
 * <p>
 * Nothing here is specific to a pack or to fresh water: every liquid block whose fluid has the fluid type of water gets
 * the material and the render layer the loaded pack gives to vanilla water, at the same level. A pack that lists such a
 * block itself keeps its own choice. Without Oculus this does nothing. Its class moved between versions, both are named.
 */
@Pseudo
@Mixin(targets = {"net.irisshaders.iris.shaderpack.materialmap.BlockMaterialMapping", "net.coderbot.iris.block_rendering.BlockMaterialMapping"}, remap = false)
public abstract class IrisBlockMaterialMappingMixin
{
    @Unique
    private static List<Block> legendarysurvivaloverhaul$waterLikeBlocks()
    {
        List<Block> blocks = new ArrayList<>();
        for (Block block : ForgeRegistries.BLOCKS)
        {
            if (block != Blocks.WATER && block instanceof LiquidBlock liquid
                    && liquid.getFluid().getFluidType() == ForgeMod.WATER_TYPE.get())
                blocks.add(block);
        }
        return blocks;
    }

    @Inject(method = "createBlockStateIdMap", at = @At("RETURN"), remap = false)
    private static void legendarysurvivaloverhaul$waterLikeIsWater(CallbackInfoReturnable<Object2IntMap<BlockState>> cir)
    {
        Object2IntMap<BlockState> ids = cir.getReturnValue();
        for (Block block : legendarysurvivaloverhaul$waterLikeBlocks())
        {
            for (BlockState state : block.getStateDefinition().getPossibleStates())
            {
                BlockState water = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, state.getValue(LiquidBlock.LEVEL));
                if (ids.containsKey(water) && !ids.containsKey(state))
                    ids.put(state, ids.getInt(water));
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Inject(method = "createBlockTypeMap", at = @At("RETURN"), remap = false)
    private static void legendarysurvivaloverhaul$waterLikeLayerIsWaterLayer(CallbackInfoReturnable<Map> cir)
    {
        Map layers = cir.getReturnValue();
        Object waterLayer = layers.get(Blocks.WATER);
        if (waterLayer == null)
            return;

        for (Block block : legendarysurvivaloverhaul$waterLikeBlocks())
            layers.putIfAbsent(block, waterLayer);
    }
}

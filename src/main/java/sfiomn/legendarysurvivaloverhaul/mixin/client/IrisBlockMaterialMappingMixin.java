package sfiomn.legendarysurvivaloverhaul.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForgeMod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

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
 * block itself keeps its own choice. Without Iris this does nothing.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shaderpack.materialmap.BlockMaterialMapping", remap = false)
public abstract class IrisBlockMaterialMappingMixin
{
    @Unique
    private static List<Block> legendarysurvivaloverhaul$waterLikeBlocks()
    {
        List<Block> blocks = new ArrayList<>();
        for (Block block : BuiltInRegistries.BLOCK)
        {
            if (block != Blocks.WATER && block instanceof LiquidBlock liquid
                    && liquid.fluid.getFluidType() == NeoForgeMod.WATER_TYPE.value())
                blocks.add(block);
        }
        return blocks;
    }

    @ModifyReturnValue(method = "createBlockStateIdMap", at = @At("RETURN"))
    private static Object2IntMap<BlockState> legendarysurvivaloverhaul$waterLikeIsWater(Object2IntMap<BlockState> ids)
    {
        for (Block block : legendarysurvivaloverhaul$waterLikeBlocks())
        {
            for (BlockState state : block.getStateDefinition().getPossibleStates())
            {
                BlockState water = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, state.getValue(LiquidBlock.LEVEL));
                if (ids.containsKey(water) && !ids.containsKey(state))
                    ids.put(state, ids.getInt(water));
            }
        }
        return ids;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @ModifyReturnValue(method = "createBlockTypeMap", at = @At("RETURN"))
    private static Map legendarysurvivaloverhaul$waterLikeLayerIsWaterLayer(Map layers)
    {
        Object waterLayer = layers.get(Blocks.WATER);
        if (waterLayer == null)
            return layers;

        for (Block block : legendarysurvivaloverhaul$waterLikeBlocks())
            layers.putIfAbsent(block, waterLayer);
        return layers;
    }
}

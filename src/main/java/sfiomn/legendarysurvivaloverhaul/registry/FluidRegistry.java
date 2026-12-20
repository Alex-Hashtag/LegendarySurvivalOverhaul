package sfiomn.legendarysurvivaloverhaul.registry;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.fluids.FreshWaterFluid;

public class FluidRegistry
{
    /** The liquids a hot stone heats, see the hot springs. */
    public static final TagKey<Fluid> HOT_SPRING_FLUIDS = TagKey.create(Registries.FLUID, ResourceLocation.fromNamespaceAndPath(LegendarySurvivalOverhaul.MOD_ID, "hot_spring_fluids"));

    public static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, LegendarySurvivalOverhaul.MOD_ID);

    public static final DeferredHolder<Fluid, FlowingFluid> FRESH_WATER =
            FLUIDS.register("fresh_water", () -> new FreshWaterFluid.Source(freshWaterProperties()));
    public static final DeferredHolder<Fluid, FlowingFluid> FLOWING_FRESH_WATER =
            FLUIDS.register("flowing_fresh_water", () -> new FreshWaterFluid.Flowing(freshWaterProperties()));

    // Fresh water uses the fluid type of vanilla water: swimming, drowning, splashes and fish all depend on it
    private static BaseFlowingFluid.Properties freshWaterProperties()
    {
        return new BaseFlowingFluid.Properties(NeoForgeMod.WATER_TYPE::value, FRESH_WATER, FLOWING_FRESH_WATER)
                .bucket(ItemRegistry.FRESH_WATER_BUCKET)
                .block(BlockRegistry.FRESH_WATER)
                .explosionResistance(100.0F);
    }

    public static void register(IEventBus eventBus)
    {
        FLUIDS.register(eventBus);
    }
}

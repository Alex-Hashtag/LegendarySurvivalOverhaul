package sfiomn.legendarysurvivaloverhaul.registry;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.fluids.ForgeFlowingFluid;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.fluids.FreshWaterFluid;

public class FluidRegistry
{
    /** The liquids a hot stone heats, see the hot springs. */
    public static final TagKey<Fluid> HOT_SPRING_FLUIDS = TagKey.create(Registries.FLUID, new ResourceLocation(LegendarySurvivalOverhaul.MOD_ID, "hot_spring_fluids"));

    public static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(ForgeRegistries.FLUIDS, LegendarySurvivalOverhaul.MOD_ID);

    public static final RegistryObject<FlowingFluid> FRESH_WATER =
            FLUIDS.register("fresh_water", () -> new FreshWaterFluid.Source(freshWaterProperties()));
    public static final RegistryObject<FlowingFluid> FLOWING_FRESH_WATER =
            FLUIDS.register("flowing_fresh_water", () -> new FreshWaterFluid.Flowing(freshWaterProperties()));

    // Fresh water uses the fluid type of vanilla water: swimming, drowning, splashes and fish all depend on it
    private static ForgeFlowingFluid.Properties freshWaterProperties()
    {
        return new ForgeFlowingFluid.Properties(ForgeMod.WATER_TYPE, FRESH_WATER, FLOWING_FRESH_WATER)
                .bucket(ItemRegistry.FRESH_WATER_BUCKET)
                .block(BlockRegistry.FRESH_WATER)
                .explosionResistance(100.0F);
    }

    public static void register(IEventBus eventBus)
    {
        FLUIDS.register(eventBus);
    }
}

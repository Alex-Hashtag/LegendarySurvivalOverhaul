package sfiomn.legendarysurvivaloverhaul.data.providers;

import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.FluidTagsProvider;
import net.minecraft.tags.FluidTags;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.registry.FluidRegistry;

import java.util.concurrent.CompletableFuture;

public class ModFluidTagProvider extends FluidTagsProvider
{
    public ModFluidTagProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider, @Nullable ExistingFileHelper existingFileHelper)
    {
        super(output, lookupProvider, LegendarySurvivalOverhaul.MOD_ID, existingFileHelper);
    }

    @Override
    protected void addTags(HolderLookup.@NotNull Provider provider)
    {
        // Fresh water is water: for the game (fog, fishing, lava, concrete...) and for the recipes of other mods
        tag(FluidTags.WATER).add(FluidRegistry.FRESH_WATER.get(), FluidRegistry.FLOWING_FRESH_WATER.get());
        tag(Tags.Fluids.WATER).add(FluidRegistry.FRESH_WATER.get(), FluidRegistry.FLOWING_FRESH_WATER.get());
        // The liquids a hot stone heats. Fresh water is in the water tag
        tag(FluidRegistry.HOT_SPRING_FLUIDS).addTag(FluidTags.WATER);
    }
}

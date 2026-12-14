package sfiomn.legendarysurvivaloverhaul.data.integration.providers;

import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.world.item.DyeColor;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import sfiomn.legendarysurvivaloverhaul.api.data.providers.TemperatureDataProvider;

import java.util.concurrent.CompletableFuture;

public class SimulatedTemperatureProvider extends TemperatureDataProvider
{

    public SimulatedTemperatureProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider, ExistingFileHelper fileHelper)
    {
        super("simulated", output, lookupProvider, fileHelper);
    }

    @Override
    public void generate(HolderLookup.Provider provider, ExistingFileHelper existingFileHelper)
    {
        for (DyeColor color : DyeColor.values())
            block(color.getSerializedName() + "_portable_engine")
                    .addTemperature(temperatureBlock(5.0f).addProperty("lit", "true"))
                    .addTemperature(temperatureBlock(0.0f).addProperty("lit", "false"));
    }
}

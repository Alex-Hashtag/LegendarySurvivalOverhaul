package sfiomn.legendarysurvivaloverhaul.common.attachments.temperature;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.util.INBTSerializable;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.api.temperature.ITemperatureAttachment;
import sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureBounds;
import sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureEnum;
import sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureUtil;
import sfiomn.legendarysurvivaloverhaul.common.temperature.BlockModifier;
import sfiomn.legendarysurvivaloverhaul.common.temperature.Insulation;
import sfiomn.legendarysurvivaloverhaul.common.temperature.TemperatureConsequence;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.util.WorldUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// Code adapted from 
// https://github.com/Charles445/SimpleDifficulty/blob/v0.3.4/src/main/java/com/charles445/simpledifficulty/capability/TemperatureAttachment.java

public class TemperatureAttachment implements ITemperatureAttachment, INBTSerializable<CompoundTag>
{
    private float temperature;
    private Set<Integer> temperatureImmunities;
    private int temperatureTickTimer;
    private int freezeTickTimer;

    //Unsaved data
    private float oldTemperature;
    private float targetTemp;
    private boolean manualDirty;
    private int packetTimer;
    // Found by the server from the temperature, sent to the client but not saved
    private Set<TemperatureConsequence> consequences;
    // Last search of the source blocks: dimension, result, time, and the position of the previous tick to notice teleports
    private static final double TELEPORT_DISTANCE_SQR = 8.0 * 8.0;
    private ResourceKey<Level> blockInfluenceDimension;
    private float blockInfluence;
    private long blockInfluenceTime;
    private ResourceKey<Level> lastTickDimension;
    private double lastTickX;
    private double lastTickY;
    private double lastTickZ;

    public TemperatureAttachment()
    {
        this.init();
    }

    public void init()
    {
        this.temperature = TemperatureEnum.NORMAL.getValue();
        this.temperatureImmunities = new HashSet<>();
        this.temperatureTickTimer = 0;
        this.freezeTickTimer = 0;

        this.oldTemperature = 0;
        this.targetTemp = 0;
        this.manualDirty = false;
        this.packetTimer = 0;
        this.blockInfluenceDimension = null;
        this.consequences = EnumSet.noneOf(TemperatureConsequence.class);
    }

    @Override
    public float getTemperatureLevel()
    {
        return temperature;
    }

    @Override
    public void setTemperatureLevel(float temperature)
    {
        this.temperature = temperature;
    }

    @Override
    public float getTargetTemperatureLevel()
    {
        return targetTemp;
    }

    @Override
    public void setTargetTemperatureLevel(float targetTemperature)
    {
        this.targetTemp = targetTemperature;
    }

    @Override
    public int getTemperatureTickTimer()
    {
        return temperatureTickTimer;
    }

    @Override
    public void setTemperatureTickTimer(int tickTimer)
    {
        this.temperatureTickTimer = tickTimer;
    }

    @Override
    public int getFreezeTickTimer()
    {
        return freezeTickTimer;
    }

    @Override
    public void setFreezeTickTimer(int tickTimer)
    {
        this.freezeTickTimer = tickTimer;
    }

    @Override
    public void addTemperatureLevel(float temperature)
    {
        this.setTemperatureLevel(getTemperatureLevel() + temperature);
    }

    @Override
    public void addTemperatureTickTimer(int tickTimer)
    {
        this.setTemperatureTickTimer(this.getTemperatureTickTimer() + tickTimer);
    }

    @Override
    public void addFreezeTickTimer(int tickTimer)
    {
        this.setFreezeTickTimer(Mth.clamp(this.getFreezeTickTimer() + tickTimer, 0, Config.Baked.maxFreezeEffectTick));
    }

    @Override
    public void addTemperatureImmunityId(int immunityId)
    {
        this.temperatureImmunities.add(immunityId);
    }

    public void removeTemperatureImmunityId(int immunityId)
    {
        this.temperatureImmunities.remove(immunityId);
    }

    @Override
    public void tickUpdate(Player player, Level level, boolean isStart)
    {
        if (isStart)
        {
            return;
        }

        // The client forgets the temperature when it changes dimension
        if (this.lastTickDimension != level.dimension())
        {
            this.lastTickDimension = level.dimension();
            this.manualDirty = true;
        }

        addTemperatureTickTimer(1);

        if (player.isFreezing())
            addFreezeTickTimer(1);
        else if (getFreezeTickTimer() > 0)
            addFreezeTickTimer(-1);

        // Searching the blocks around the player is expensive: done on its own cadence, the rest at each temperature tick
        int refreshInterval = Config.Baked.blockTemperatureRefreshInterval;
        if (refreshInterval > 0 && shouldRefreshBlocks(player, level, refreshInterval))
            refreshBlocks(player, level);
        this.lastTickX = player.getX();
        this.lastTickY = player.getY();
        this.lastTickZ = player.getZ();

        if (getTemperatureTickTimer() >= Config.Baked.tempTickTime)
        {
            setTemperatureTickTimer(0);

            refreshTarget(player);
            if (getTemperatureLevel() != this.targetTemp)
            {
                tickTemperature(player, getTemperatureLevel(), this.targetTemp);
            }

            TemperatureEnum tempEnum = getTemperatureEnum();

            if (player.getItemBySlot(EquipmentSlot.MAINHAND).getItem() == Items.DEBUG_STICK)
            {
                LegendarySurvivalOverhaul.LOGGER.info(tempEnum + ", " + getTemperatureLevel() + " -> " + this.targetTemp);
            }

            refreshConsequences(player);
        }

        if (!this.consequences.isEmpty() && player.isAlive() && player.tickCount % TemperatureConsequence.INTERVAL == 0)
        {
            // The player may have become immune since the last temperature tick
            refreshConsequences(player);
            TemperatureConsequence.applyAll(this.consequences, player);
        }
    }

    private void refreshTarget(Player player)
    {
        this.targetTemp = TemperatureBounds.clampBody(TemperatureUtil.getPlayerTargetTemperature(player), this.targetTemp);
    }

    private void refreshBlocks(Player player, Level level)
    {
        this.blockInfluence = BlockModifier.get().calculate(level, WorldUtil.getSidedBlockPos(level, player), player.position());
        this.blockInfluenceTime = level.getGameTime();
        this.blockInfluenceDimension = level.dimension();
    }

    /**
     * @return the temperature of the blocks around the player found by the last search, NaN if it's outdated
     * (search at each temperature tick, creative player)
     */
    public float getBlockInfluence(Level level)
    {
        long age = level.getGameTime() - this.blockInfluenceTime;
        boolean valid = this.blockInfluenceDimension == level.dimension() && age >= 0 && age < Config.Baked.blockTemperatureRefreshInterval;
        return valid ? this.blockInfluence : Float.NaN;
    }

    /**
     * Players are spread over the refresh interval by their UUID. The search is also done at once when joining,
     * after a dimension change and after a teleport, so the player doesn't keep the temperature of where he was.
     */
    private boolean shouldRefreshBlocks(Player player, Level level, int refreshInterval)
    {
        if (this.blockInfluenceDimension != level.dimension())
            return true;

        double dx = player.getX() - this.lastTickX;
        double dy = player.getY() - this.lastTickY;
        double dz = player.getZ() - this.lastTickZ;
        if (dx * dx + dy * dy + dz * dz > TELEPORT_DISTANCE_SQR)
            return true;

        long phase = Math.floorMod(player.getUUID().hashCode(), refreshInterval);
        return (level.getGameTime() + phase) % refreshInterval == 0;
    }

    @Override
    public void tickClient(Player player, boolean isStart)
    {
        if (isStart) return;
        if (getTemperatureEnum() == TemperatureEnum.FROSTBITE && !TemperatureConsequence.isImmuneToCold(player))
        {
            shakePlayer(player);
        }
    }

    private void shakePlayer(Player player)
    {
        player.setYBodyRot(player.getYRot() + (float) (Math.cos((double) player.tickCount * 3.25D) * 1.25663706144));
    }

    private void refreshConsequences(Player player)
    {
        Set<TemperatureConsequence> current = TemperatureConsequence.of(player, getTemperatureLevel());
        if (!current.equals(this.consequences))
        {
            this.consequences = current;
            this.manualDirty = true;
        }
    }

    /**
     * @return whether the player currently suffers from a consequence of its temperature, on both sides
     */
    public boolean hasConsequence(TemperatureConsequence consequence)
    {
        return this.consequences.contains(consequence);
    }

    public Set<TemperatureConsequence> getConsequences()
    {
        return Collections.unmodifiableSet(this.consequences);
    }

    private void tickTemperature(Player player, float currentTemp, float destination)
    {
        float diff = Math.abs(destination - currentTemp);

        // The response is scaled by a reference difference (40 by default, the old 0-40 range), not by the storage bounds,
        // so widening the bounds doesn't slow the body down
        double temperatureTowards = ((diff * (Config.Baked.maxTemperatureModification - Config.Baked.minTemperatureModification)) / Config.Baked.referenceTemperatureDelta) + Config.Baked.minTemperatureModification;

        this.temperature = TemperatureBounds.clampBody(Insulation.of(player).move(currentTemp, destination, temperatureTowards, Config.Baked.resistanceSlowsRecovery));
    }

    @Override
    public boolean isDirty()
    {
        return manualDirty || this.temperature != this.oldTemperature;
    }

    @Override
    public void setClean()
    {
        this.oldTemperature = this.temperature;
        this.manualDirty = false;
    }

    @Override
    public int getPacketTimer()
    {
        return packetTimer;
    }

    @Override
    public TemperatureEnum getTemperatureEnum()
    {
        return TemperatureEnum.get(temperature);
    }

    @Override
    public List<Integer> getTemperatureImmunities()
    {
        return new ArrayList<>(this.temperatureImmunities);
    }

    public CompoundTag writeNBT()
    {
        CompoundTag compound = new CompoundTag();

        compound.putFloat("temperature", TemperatureBounds.clampBody(this.getTemperatureLevel()));
        compound.putFloat("targettemperature", TemperatureBounds.clampBody(this.getTargetTemperatureLevel()));
        compound.putInt("ticktimer", this.getTemperatureTickTimer());
        compound.putInt("freezeticktimer", this.getFreezeTickTimer());
        compound.putIntArray("immunities", this.getTemperatureImmunities());

        compound.putByte("consequences", (byte) TemperatureConsequence.toBits(this.consequences));

        return compound;
    }

    public void readNBT(CompoundTag compound)
    {
        this.init();
        if (compound.contains("temperature"))
            this.setTemperatureLevel(TemperatureBounds.clampBody(compound.getFloat("temperature")));
        if (compound.contains("targettemperature"))
            this.setTargetTemperatureLevel(TemperatureBounds.clampBody(compound.getFloat("targettemperature")));
        // Written as "ticktimer", but older versions read "tickTimer"
        if (compound.contains("ticktimer"))
            this.setTemperatureTickTimer(compound.getInt("ticktimer"));
        else if (compound.contains("tickTimer"))
            this.setTemperatureTickTimer(compound.getInt("tickTimer"));
        if (compound.contains("freezeticktimer"))
            this.setFreezeTickTimer(compound.getInt("freezeticktimer"));
        if (compound.contains("immunities"))
            for (int immunityId : compound.getIntArray("immunities"))
                this.addTemperatureImmunityId(immunityId);
        this.consequences = TemperatureConsequence.fromBits(compound.getByte("consequences"));
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider)
    {
        CompoundTag compound = writeNBT();
        compound.remove("consequences");
        return compound;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag nbt)
    {
        readNBT(nbt);
    }
}

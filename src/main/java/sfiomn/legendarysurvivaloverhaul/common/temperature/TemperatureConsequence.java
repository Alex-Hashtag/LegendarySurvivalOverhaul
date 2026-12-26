package sfiomn.legendarysurvivaloverhaul.common.temperature;

import net.minecraft.world.entity.player.Player;
import sfiomn.legendarysurvivaloverhaul.api.ModDamageTypes;
import sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureEnum;
import sfiomn.legendarysurvivaloverhaul.api.thirst.ThirstUtil;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.registry.MobEffectRegistry;
import sfiomn.legendarysurvivaloverhaul.util.CapabilityUtil;
import sfiomn.legendarysurvivaloverhaul.util.DifficultyUtil;

import java.util.EnumSet;
import java.util.Set;

/**
 * What a body too cold or too hot does to the player. Each side has two levels:
 * <ol>
 *     <li>in the {@link TemperatureEnum#FROSTBITE} or {@link TemperatureEnum#HEAT_STROKE} range: hunger or thirst goes down faster</li>
 *     <li>at the value of the range or beyond: the player is also damaged</li>
 * </ol>
 * They're part of the player's temperature, not potion effects. The server finds the active ones from the body temperature,
 * and sends them to the client with it.
 */
public enum TemperatureConsequence
{
    COLD_HUNGER
    {
        @Override
        void apply(Player player)
        {
            player.causeFoodExhaustion((float) Config.Baked.coldHungerEffectModifier);
        }
    },
    FROSTBITE
    {
        @Override
        void apply(Player player)
        {
            if (canDamage(player))
                ModDamageTypes.hypothermia(player, DAMAGE);
        }
    },
    HEAT_THIRST
    {
        @Override
        void apply(Player player)
        {
            CapabilityUtil.getThirstCapability(player).addThirstExhaustion((float) Config.Baked.heatThirstEffectModifier);
        }
    },
    HEAT_STROKE
    {
        @Override
        void apply(Player player)
        {
            if (canDamage(player))
                ModDamageTypes.hyperthermia(player, DAMAGE);
        }
    };

    /** In ticks, between two applications of the active consequences. */
    public static final int INTERVAL = 50;
    private static final float DAMAGE = 1.0f;

    abstract void apply(Player player);

    /**
     * Server only, the client may have another config.
     *
     * @return the consequences of a body temperature on a player
     */
    public static Set<TemperatureConsequence> of(Player player, float temperature)
    {
        Set<TemperatureConsequence> consequences = EnumSet.noneOf(TemperatureConsequence.class);
        TemperatureEnum range = TemperatureEnum.get(temperature);
        if (range == TemperatureEnum.FROSTBITE && !isImmuneToCold(player))
        {
            if (Config.Baked.coldTemperatureSecondaryEffects)
                consequences.add(COLD_HUNGER);
            if (Config.Baked.dangerousColdTemperature && temperature <= TemperatureEnum.FROSTBITE.getValue())
                consequences.add(FROSTBITE);
        } else if (range == TemperatureEnum.HEAT_STROKE && !isImmuneToHeat(player))
        {
            if (Config.Baked.heatTemperatureSecondaryEffects)
                consequences.add(HEAT_THIRST);
            if (Config.Baked.dangerousHeatTemperature && temperature >= TemperatureEnum.HEAT_STROKE.getValue() && ThirstUtil.isThirstActive(player))
                consequences.add(HEAT_STROKE);
        }
        return consequences;
    }

    public static void applyAll(Set<TemperatureConsequence> consequences, Player player)
    {
        for (TemperatureConsequence consequence : consequences)
            consequence.apply(player);
    }

    public static boolean isImmuneToCold(Player player)
    {
        return player.hasEffect(MobEffectRegistry.COLD_IMMUNITY.get()) || player.hasEffect(MobEffectRegistry.TEMPERATURE_IMMUNITY.get());
    }

    public static boolean isImmuneToHeat(Player player)
    {
        return player.hasEffect(MobEffectRegistry.HEAT_IMMUNITY.get()) || player.hasEffect(MobEffectRegistry.TEMPERATURE_IMMUNITY.get());
    }

    private static boolean canDamage(Player player)
    {
        return DifficultyUtil.isModDangerous() && DifficultyUtil.healthAboveDifficulty(player) && !player.isSleeping();
    }

    /**
     * @return the consequences as bits, for the network
     */
    public static int toBits(Set<TemperatureConsequence> consequences)
    {
        int bits = 0;
        for (TemperatureConsequence consequence : consequences)
            bits |= 1 << consequence.ordinal();
        return bits;
    }

    public static Set<TemperatureConsequence> fromBits(int bits)
    {
        Set<TemperatureConsequence> consequences = EnumSet.noneOf(TemperatureConsequence.class);
        for (TemperatureConsequence consequence : values())
        {
            if ((bits & 1 << consequence.ordinal()) != 0)
                consequences.add(consequence);
        }
        return consequences;
    }
}

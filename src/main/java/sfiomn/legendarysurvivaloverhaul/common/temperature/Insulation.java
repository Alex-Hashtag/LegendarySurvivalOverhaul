package sfiomn.legendarysurvivaloverhaul.common.temperature;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.player.Player;
import sfiomn.legendarysurvivaloverhaul.api.data.json.JsonTemperatureResistance;
import sfiomn.legendarysurvivaloverhaul.api.data.manager.TemperatureDataManager;
import sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureEnum;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.registry.AttributeRegistry;

/**
 * Insulation given by the heat, cold and thermal resistances (coats, armors, curios, potions, mount). It doesn't change the
 * temperature the body goes to, only how fast it gets there: heat resistance slows the way up, cold resistance the way down,
 * and thermal resistance both.
 *
 * @param heatSpeed part of the normal speed left when the body gets hotter, from 0 to 1
 * @param coldSpeed same, when the body gets colder
 */
public record Insulation(double heatSpeed, double coldSpeed)
{
    public static Insulation of(Player player)
    {
        double heat = resistance(player, AttributeRegistry.HEAT_RESISTANCE);
        double cold = resistance(player, AttributeRegistry.COLD_RESISTANCE);
        double thermal = resistance(player, AttributeRegistry.THERMAL_RESISTANCE);

        Entity vehicle = player.getVehicle();
        JsonTemperatureResistance mount = vehicle == null ? null : TemperatureDataManager.getMount(BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()));
        if (mount != null)
        {
            heat += mount.heatResistance;
            cold += mount.coldResistance;
            thermal += mount.thermalResistance;
        }
        return new Insulation(
                speed(heat + thermal, Config.Baked.resistanceSpeedReduction, Config.Baked.maxResistanceSpeedReduction),
                speed(cold + thermal, Config.Baked.resistanceSpeedReduction, Config.Baked.maxResistanceSpeedReduction));
    }

    private static double resistance(Player player, Holder<Attribute> attribute)
    {
        return player.getAttributes().hasAttribute(attribute) ? player.getAttributeValue(attribute) : 0.0;
    }

    /**
     * @param reductionPerPoint percentage of the speed removed by each point of resistance
     * @param maxReduction      largest percentage removed
     * @return the part of the normal speed left, from 0 to 1
     */
    static double speed(double resistance, double reductionPerPoint, double maxReduction)
    {
        return 1.0 - Math.max(0.0, Math.min(maxReduction, resistance * reductionPerPoint)) / 100.0;
    }

    /**
     * Move a body temperature towards its target.
     *
     * @param step          amount it moves by without insulation
     * @param slowsRecovery whether the way back to the normal temperature is slowed too
     * @return the new body temperature
     */
    public float move(float temperature, float target, double step, boolean slowsRecovery)
    {
        boolean heating = target > temperature;
        double limit = target;
        double speed = heating ? heatSpeed : coldSpeed;

        float normal = TemperatureEnum.NORMAL.getValue();
        boolean recovering = heating ? temperature < normal : temperature > normal;
        if (recovering && !slowsRecovery)
        {
            speed = 1.0;
            // Insulated again from the normal temperature
            limit = heating ? Math.min(target, normal) : Math.max(target, normal);
        }

        double change = Math.min(step * speed, Math.abs(limit - temperature));
        return (float) (heating ? temperature + change : temperature - change);
    }
}

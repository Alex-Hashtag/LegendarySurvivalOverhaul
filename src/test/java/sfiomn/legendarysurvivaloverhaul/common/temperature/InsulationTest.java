package sfiomn.legendarysurvivaloverhaul.common.temperature;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InsulationTest
{
    private static final Insulation NONE = new Insulation(1.0, 1.0);

    private static int ticks(Insulation insulation, float from, float to, boolean slowsRecovery)
    {
        int ticks = 0;
        for (float temperature = from; temperature != to && ticks < 100000; ticks++)
            temperature = insulation.move(temperature, to, 0.5, slowsRecovery);
        return ticks;
    }

    @Test
    void eachPointRemovesFourPercentUpToTheLimit()
    {
        assertEquals(1.0, Insulation.speed(0, 4, 96), 1e-9);
        assertEquals(0.96, Insulation.speed(1, 4, 96), 1e-9);
        assertEquals(0.5, Insulation.speed(12.5, 4, 96), 1e-9);
        assertEquals(0.04, Insulation.speed(24, 4, 96), 1e-9);
        assertEquals(0.04, Insulation.speed(1000, 4, 96), 1e-9);
        assertEquals(1.0, Insulation.speed(-5, 4, 96), 1e-9);
    }

    @Test
    void fullInsulationTakesTwentyFiveTimesLonger()
    {
        Insulation full = new Insulation(0.04, 0.04);
        assertEquals(40, ticks(NONE, 20, 40, false));
        assertEquals(1000, ticks(full, 20, 40, false), 2);
        assertEquals(1000, ticks(full, 20, 0, false), 2);
    }

    @Test
    void heatAndColdResistancesOnlyWorkInTheirDirection()
    {
        Insulation heat = new Insulation(0.04, 1.0);
        assertEquals(1000, ticks(heat, 20, 40, false), 2);
        assertEquals(40, ticks(heat, 20, 0, false));
    }

    @Test
    void recoveryIsOnlySlowedWhenAsked()
    {
        Insulation full = new Insulation(0.04, 0.04);
        assertEquals(40, ticks(full, 40, 20, false));
        assertEquals(40, ticks(full, 0, 20, false));
        assertEquals(1000, ticks(full, 40, 20, true), 2);
    }

    @Test
    void crossingTheNormalTemperatureIsOnlySlowedPastIt()
    {
        Insulation full = new Insulation(0.04, 0.04);
        // A big step stops at the normal temperature
        assertEquals(20.0f, full.move(19.9f, 40.0f, 1.0, false));
        assertEquals(20.04f, full.move(20.0f, 40.0f, 1.0, false), 1e-5f);
    }
}

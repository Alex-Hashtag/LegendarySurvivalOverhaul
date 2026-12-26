package sfiomn.legendarysurvivaloverhaul.client.effects;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.TickEvent;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.hotspring.HotSpring;
import sfiomn.legendarysurvivaloverhaul.common.hotspring.HotSpringManager;
import sfiomn.legendarysurvivaloverhaul.config.Config;

import java.util.List;

/**
 * Steam over the hot springs which are hot enough: campfire smoke rising from their surface.
 * <p>
 * Each block of the surface steams in turn, at a steady pace, instead of at random: random blocks leave clumps and holes.
 * The turns jump through the surface by a golden ratio step, so two puffs in a row are far apart and the surface fills
 * evenly. Nothing is kept between ticks, the turn comes from the time of the level. A few blocks are tried each tick,
 * whatever the size of the spring.
 */
@Mod.EventBusSubscriber(modid = LegendarySurvivalOverhaul.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class HotSpringSteam
{
    private static final int RANGE = 64;
    /** Ticks between two puffs of the same block of surface. A puff lasts around 15 seconds. */
    private static final int BLOCK_INTERVAL = 120;
    /** Most puffs per tick for a spring, for the large ones. */
    private static final int MAX_PER_TICK = 4;
    private static final double GOLDEN_RATIO = 0.6180339887498949;

    private HotSpringSteam()
    {
    }

    /** @return a step near the golden ratio of the size which goes through every index before coming back to one */
    private static int step(int size)
    {
        int step = Math.max(1, (int) Math.round(size * GOLDEN_RATIO));
        while (gcd(step, size) != 1)
            step++;
        return step;
    }

    private static int gcd(int a, int b)
    {
        while (b != 0)
        {
            int rest = a % b;
            a = b;
            b = rest;
        }
        return a;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END)
            return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.isPaused() || !Config.Baked.temperatureEnabled)
            return;
        List<HotSpring> springs = HotSpringManager.getSprings(level);
        if (springs.isEmpty())
            return;

        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        RandomSource random = level.random;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < springs.size(); i++)
        {
            HotSpring spring = springs.get(i);
            LongArrayList surface = spring.surface();
            if (surface.isEmpty() || spring.heat() <= 0.0f || !spring.isNear(camera.x, camera.y, camera.z, RANGE))
                continue;

            int size = surface.size();
            // Puffs since the start of the level, at this tick and at the next: the difference is what's due now
            long time = level.getGameTime();
            long puffsPerInterval = Math.min(size, (long) MAX_PER_TICK * BLOCK_INTERVAL);
            long first = time * puffsPerInterval / BLOCK_INTERVAL;
            long end = (time + 1) * puffsPerInterval / BLOCK_INTERVAL;
            long step = step(size);
            for (long puff = first; puff < end; puff++)
            {
                pos.set(surface.getLong((int) (puff % size * step % size)));
                if (pos.distToCenterSqr(camera) > RANGE * RANGE)
                    continue;
                // Springs sharing water add up
                if (HotSpringManager.temperatureAt(level, pos) < Config.Baked.hotSpringSteamTemperature)
                    continue;

                // Near the middle of the block, so neighbors don't end up in the same spot
                double x = pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.5;
                double y = pos.getY() + level.getFluidState(pos).getHeight(level, pos) + 0.1;
                double z = pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.5;
                level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x, y, z,
                        (random.nextDouble() - 0.5) * 0.01, 0.02 + random.nextDouble() * 0.012, (random.nextDouble() - 0.5) * 0.01);
            }
        }
    }
}

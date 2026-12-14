package sfiomn.legendarysurvivaloverhaul.common.temperature;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureUtil;
import sfiomn.legendarysurvivaloverhaul.common.attachments.temperature.TemperatureAttachment;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureIndexManager;
import sfiomn.legendarysurvivaloverhaul.common.temperature.index.TemperatureTestUtil;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.registry.ItemRegistry;
import sfiomn.legendarysurvivaloverhaul.registry.MobEffectRegistry;
import sfiomn.legendarysurvivaloverhaul.util.AttachmentUtil;
import sfiomn.legendarysurvivaloverhaul.util.EnumUtil;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Temperature tests in a real server, with the default config. Run them with {@code gradlew runGameTestServer}.
 */
@GameTestHolder(LegendarySurvivalOverhaul.MOD_ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = LegendarySurvivalOverhaul.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public class TemperatureGameTests
{
    private static final String EMPTY = "empty";

    // Player whose damage is counted and cancelled
    @Nullable
    private static ServerPlayer victim;
    private static int hits;

    @SubscribeEvent
    public static void onDamage(LivingIncomingDamageEvent event)
    {
        if (victim != null && event.getEntity() == victim)
        {
            hits++;
            event.setCanceled(true);
        }
    }

    /** The config files of the test server may be old or edited: the tests and the benchmark always use the default temperature config. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void useDefaultConfig(ServerStartedEvent event) throws IllegalAccessException
    {
        for (Field field : Config.TEMPERATURE.getClass().getFields())
        {
            if (field.get(Config.TEMPERATURE) instanceof ModConfigSpec.ConfigValue<?> value)
                reset(value);
        }
        Config.Baked.bakeTemperature();
    }

    private static <T> void reset(ModConfigSpec.ConfigValue<T> value)
    {
        value.set(value.getDefault());
    }

    static void check(GameTestHelper helper, boolean condition, String format, Object... args)
    {
        helper.assertTrue(condition, String.format(Locale.ROOT, format, args));
    }

    static void near(GameTestHelper helper, String name, double expected, double actual, double tolerance)
    {
        check(helper, Math.abs(expected - actual) <= tolerance, "%s: expected %.3f but got %.3f", name, expected, actual);
    }

    /** A survival player which isn't in the level nor connected. */
    static ServerPlayer player(ServerLevel level)
    {
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "test"), ClientInformation.createDefault());
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        try
        {
            var invulnerableTime = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            invulnerableTime.setAccessible(true);
            invulnerableTime.setInt(player, 0);
        } catch (ReflectiveOperationException e)
        {
            throw new IllegalStateException(e);
        }
        return player;
    }

    private static void wear(ServerPlayer player, @Nullable String coat, Item... armor)
    {
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < slots.length; i++)
        {
            ItemStack stack = new ItemStack(armor[i]);
            if (coat != null)
                TemperatureUtil.setArmorCoatTag(stack, coat);
            player.setItemSlot(slots[i], stack);
            // Done by the player's tick otherwise
            stack.forEachModifier(slots[i], (attribute, modifier) -> {
                AttributeInstance instance = player.getAttribute(attribute);
                if (instance != null)
                    instance.addOrUpdateTransientModifier(modifier);
            });
        }
    }

    // ---------------------------------------------------------------- Consequences

    private static void consequences(GameTestHelper helper, float temperature, @Nullable Holder<MobEffect> immunity, int expectedHits, TemperatureConsequence... expected)
    {
        ServerPlayer player = player(helper.getLevel());
        // Directly in the map: adding it would send it to the missing connection
        if (immunity != null)
            player.getActiveEffectsMap().put(immunity, new MobEffectInstance(immunity, 10000));
        TemperatureAttachment attachment = AttachmentUtil.getTempAttachment(player);
        var thirst = AttachmentUtil.getThirstAttachment(player);
        float food = player.getFoodData().getExhaustionLevel();
        float water = thirst.getThirstExhaustion();

        EnumUtil.DifficultyMode difficulty = Config.Baked.difficultyMode;
        Config.Baked.difficultyMode = EnumUtil.DifficultyMode.HARD;
        victim = player;
        hits = 0;
        try
        {
            for (int i = 0; i < 500; i++)
            {
                player.tickCount++;
                // Hold the temperature, whatever the surroundings are
                attachment.setTemperatureLevel(temperature);
                attachment.setTemperatureTickTimer(i % 20 == 0 ? Config.Baked.tempTickTime - 1 : 0);
                attachment.tickUpdate(player, helper.getLevel(), false);
            }
        } finally
        {
            victim = null;
            Config.Baked.difficultyMode = difficulty;
        }

        Set<TemperatureConsequence> expectedSet = EnumSet.noneOf(TemperatureConsequence.class);
        expectedSet.addAll(List.of(expected));
        // What the temperature itself gives, the surroundings may have moved it a bit meanwhile
        Set<TemperatureConsequence> actual = TemperatureConsequence.of(player, temperature);
        String name = "At " + temperature + (immunity == null ? "" : " with " + immunity.getRegisteredName());
        check(helper, expectedSet.equals(actual), "%s: expected %s but got %s", name, expectedSet, actual);
        check(helper, hits == expectedHits, "%s: expected %d hits but got %d", name, expectedHits, hits);
        near(helper, name + " food", expectedSet.contains(TemperatureConsequence.COLD_HUNGER) ? 10 * Config.Baked.coldHungerEffectModifier : 0.0,
                player.getFoodData().getExhaustionLevel() - food, 0.01);
        near(helper, name + " thirst", expectedSet.contains(TemperatureConsequence.HEAT_THIRST) ? 10 * Config.Baked.heatThirstEffectModifier : 0.0,
                thirst.getThirstExhaustion() - water, 0.01);
        check(helper, player.getActiveEffects().size() == (immunity == null ? 0 : 1), "%s: got a potion effect", name);
    }

    @GameTest(template = EMPTY)
    public static void coldAndHeatConsequences(GameTestHelper helper)
    {
        // Applied every 50 ticks: 10 times in 500 ticks
        consequences(helper, 3.0f, null, 10, TemperatureConsequence.COLD_HUNGER, TemperatureConsequence.FROSTBITE);
        consequences(helper, 6.0f, null, 0, TemperatureConsequence.COLD_HUNGER);
        consequences(helper, 12.0f, null, 0);
        consequences(helper, 20.0f, null, 0);
        consequences(helper, 28.0f, null, 0);
        consequences(helper, 34.0f, null, 0, TemperatureConsequence.HEAT_THIRST);
        consequences(helper, 38.0f, null, 10, TemperatureConsequence.HEAT_THIRST, TemperatureConsequence.HEAT_STROKE);
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void immunitiesPreventConsequences(GameTestHelper helper)
    {
        consequences(helper, 3.0f, MobEffectRegistry.COLD_IMMUNITY, 0);
        consequences(helper, 38.0f, MobEffectRegistry.COLD_IMMUNITY, 10, TemperatureConsequence.HEAT_THIRST, TemperatureConsequence.HEAT_STROKE);
        consequences(helper, 38.0f, MobEffectRegistry.HEAT_IMMUNITY, 0);
        consequences(helper, 3.0f, MobEffectRegistry.TEMPERATURE_IMMUNITY, 0);
        consequences(helper, 38.0f, MobEffectRegistry.TEMPERATURE_IMMUNITY, 0);
        helper.succeed();
    }

    // ---------------------------------------------------------------- Insulation

    private static double speed(double resistance)
    {
        return 1.0 - Math.min(Config.Baked.maxResistanceSpeedReduction, resistance * Config.Baked.resistanceSpeedReduction) / 100.0;
    }

    private static void insulation(GameTestHelper helper, String name, double heatResistance, double coldResistance, @Nullable String coat, Item... armor)
    {
        ServerPlayer player = player(helper.getLevel());
        if (armor.length > 0)
            wear(player, coat, armor);
        Insulation insulation = Insulation.of(player);
        near(helper, name + " hotter", speed(heatResistance), insulation.heatSpeed(), 1.0e-6);
        near(helper, name + " colder", speed(coldResistance), insulation.coldSpeed(), 1.0e-6);
    }

    @GameTest(template = EMPTY)
    public static void armorsAndCoatsInsulate(GameTestHelper helper)
    {
        Item[] iron = {Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS};
        Item[] snow = {ItemRegistry.SNOW_HELMET.get(), ItemRegistry.SNOW_CHEST.get(), ItemRegistry.SNOW_LEGGINGS.get(), ItemRegistry.SNOW_BOOTS.get()};
        Item[] desert = {ItemRegistry.DESERT_HELMET.get(), ItemRegistry.DESERT_CHEST.get(), ItemRegistry.DESERT_LEGGINGS.get(), ItemRegistry.DESERT_BOOTS.get()};

        insulation(helper, "nothing", 0, 0, null);
        insulation(helper, "iron", 3, 0, null, iron);
        insulation(helper, "iron + thermal coat", 3 + 4 * Config.Baked.thermalCoat3Modifier, 4 * Config.Baked.thermalCoat3Modifier, "thermal3", iron);
        insulation(helper, "snow + heating coat", 0, 7.5 + 4 * Config.Baked.heatingCoat3Modifier, "heating3", snow);
        insulation(helper, "desert + cooling coat", 7.5 + 4 * Config.Baked.coolingCoat3Modifier, 0, "cooling3", desert);
        helper.succeed();
    }

    // ---------------------------------------------------------------- Heat and cold sources

    static void fill(ServerLevel level, BlockPos from, BlockPos to, BlockState state)
    {
        for (BlockPos pos : BlockPos.betweenClosed(from, to))
            level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    static BlockPos workspace(GameTestHelper helper, int height)
    {
        return helper.absolutePos(BlockPos.ZERO).atY(height);
    }

    @GameTest(template = EMPTY, batch = "sources")
    public static void wallsBlockHeat(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        BlockPos player = workspace(helper, 200);
        try
        {
            level.setBlock(player.east(3), Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);
            TemperatureTestUtil.buildIndex(level);
            float open = TemperatureIndexManager.query(level, player);
            check(helper, open > 5.0f, "A campfire 3 blocks away gives %.2f", open);

            // Closed room of 1 x 2 x 1 around the player
            fill(level, player.offset(-1, -1, -1), player.offset(1, 2, 1), Blocks.STONE.defaultBlockState());
            fill(level, player, player.above(), Blocks.AIR.defaultBlockState());
            near(helper, "behind walls", 0.0, TemperatureIndexManager.query(level, player), 1.0e-6);

            // The heat goes around the wall through an opening, weaker, as long as the way isn't longer than its radius
            LegacyBlockInfluenceCalculator legacy = new LegacyBlockInfluenceCalculator();
            level.setBlock(player.west(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            float longWay = TemperatureIndexManager.query(level, player);
            float legacyLongWay = legacy.calculate(level, player);
            level.setBlock(player.north(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            float shortWay = TemperatureIndexManager.query(level, player);
            float legacyShortWay = legacy.calculate(level, player);
            LegendarySurvivalOverhaul.LOGGER.info("Campfire around a wall: open {}, short way {} (legacy {}), long way {} (legacy {})", open, shortWay, legacyShortWay, longWay, legacyLongWay);
            check(helper, shortWay > 0.0f && shortWay < open, "Around the wall: %.2f, in the open: %.2f", shortWay, open);
            near(helper, "short way, compared to the legacy engine", legacyShortWay, shortWay, 0.1);
            near(helper, "long way, compared to the legacy engine", legacyLongWay, longWay, 0.1);
        } finally
        {
            fill(level, player.offset(-4, -4, -4), player.offset(4, 4, 4), Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    /**
     * Both engines in a random mess of walls, slabs, stairs, doors, water and sources. They aren't the same everywhere: the diagonal
     * steps of the legacy one sometimes reach sources out of range.
     */
    @GameTest(template = EMPTY, batch = "sources", timeoutTicks = 1200)
    public static void indexedEngineMatchesLegacy(GameTestHelper helper)
    {
        BlockState[] blocks = {Blocks.STONE.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.STONE_SLAB.defaultBlockState(),
                Blocks.OAK_STAIRS.defaultBlockState(), Blocks.OAK_TRAPDOOR.defaultBlockState(), Blocks.OAK_DOOR.defaultBlockState(), Blocks.GLASS.defaultBlockState(),
                Blocks.WATER.defaultBlockState(), Blocks.OAK_FENCE.defaultBlockState()};
        BlockState[] sources = {Blocks.CAMPFIRE.defaultBlockState(), Blocks.TORCH.defaultBlockState(), Blocks.SOUL_CAMPFIRE.defaultBlockState(), Blocks.MAGMA_BLOCK.defaultBlockState()};

        ServerLevel level = helper.getLevel();
        BlockPos center = workspace(helper, 150);
        BlockPos min = center.offset(-24, -16, -24), max = center.offset(24, 16, 24);
        Random random = new Random(7);
        List<BlockPos> positions = new ArrayList<>();
        try
        {
            for (BlockPos pos : BlockPos.betweenClosed(min, max))
            {
                double density = 0.2 + 0.5 * (pos.getX() - min.getX()) / 48.0;
                BlockState state = random.nextInt(700) == 0 ? sources[random.nextInt(sources.length)]
                        : random.nextDouble() < density ? blocks[random.nextInt(blocks.length)] : Blocks.AIR.defaultBlockState();
                level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                if (random.nextInt(40) == 0)
                    positions.add(pos.immutable());
            }
            TemperatureTestUtil.buildIndex(level);
            TemperatureTestUtil.Comparison comparison = TemperatureTestUtil.compare(level, positions);
            LegendarySurvivalOverhaul.LOGGER.info("Engines in a maze: {}", comparison);
            check(helper, comparison.heated() > positions.size() / 2, "Only %d positions with sources", comparison.heated());
            check(helper, comparison.within(0.1) > 0.75, "Too many differences: %s", comparison);
            near(helper, "average", comparison.legacyAverage(), comparison.indexedAverage(), 0.15);
        } finally
        {
            fill(level, min, max, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }
}

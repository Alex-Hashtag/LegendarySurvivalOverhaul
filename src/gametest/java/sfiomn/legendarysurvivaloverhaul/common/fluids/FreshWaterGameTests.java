package sfiomn.legendarysurvivaloverhaul.common.fluids;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.api.thirst.HydrationEnum;
import sfiomn.legendarysurvivaloverhaul.api.thirst.ThirstUtil;
import sfiomn.legendarysurvivaloverhaul.common.blocks.FreshWaterBlock;
import sfiomn.legendarysurvivaloverhaul.common.items.FreshWaterBucketItem;
import sfiomn.legendarysurvivaloverhaul.common.items.drink.CanteenItem;
import sfiomn.legendarysurvivaloverhaul.registry.BlockRegistry;
import sfiomn.legendarysurvivaloverhaul.registry.DataComponentRegistry;
import sfiomn.legendarysurvivaloverhaul.registry.FluidRegistry;
import sfiomn.legendarysurvivaloverhaul.registry.ItemRegistry;

import java.util.Locale;

/**
 * Fresh water tests in a real server. Run them with {@code gradlew runGameTestServer}.
 */
@GameTestHolder(LegendarySurvivalOverhaul.MOD_ID)
@PrefixGameTestTemplate(false)
public class FreshWaterGameTests
{
    private static final String EMPTY = "empty";

    // Low enough for the eyes of a player standing over it to stay under the barrier ceiling of the test
    private static final BlockPos SOURCE = new BlockPos(2, 1, 2);

    private static void check(GameTestHelper helper, boolean condition, String format, Object... args)
    {
        helper.assertTrue(condition, String.format(Locale.ROOT, format, args));
    }

    private static BlockState source(int uses)
    {
        return BlockRegistry.FRESH_WATER.get().defaultBlockState().setValue(FreshWaterBlock.USES, uses);
    }

    /** A source which can't flow away. */
    private static void placeSource(GameTestHelper helper, BlockPos pos, int uses)
    {
        for (BlockPos around : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 0, 1)))
            helper.setBlock(around, Blocks.STONE);
        helper.setBlock(pos, source(uses));
    }

    private static int uses(GameTestHelper helper, BlockPos pos)
    {
        BlockState state = helper.getBlockState(pos);
        return FreshWater.isSource(state) ? state.getValue(FreshWaterBlock.USES) : 0;
    }

    /** A survival player right over the source, looking down at it. */
    private static Player playerOver(GameTestHelper helper, BlockPos pos)
    {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos absolute = helper.absolutePos(pos);
        player.moveTo(absolute.getX() + 0.5, absolute.getY() + 1, absolute.getZ() + 0.5, 0.0f, 90.0f);
        return player;
    }

    @GameTest(template = EMPTY)
    public static void freshWaterIsWaterAndRunsOut(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        placeSource(helper, SOURCE, FreshWaterFluid.MAX_USES);
        BlockPos pos = helper.absolutePos(SOURCE);

        FluidState full = level.getFluidState(pos);
        check(helper, full.isSource() && FreshWater.isFreshWater(full), "Not a fresh water source: %s", full);
        check(helper, full.is(FluidTags.WATER) && full.is(Tags.Fluids.WATER), "Fresh water isn't in the water tags");
        check(helper, full.getValue(FreshWaterFluid.USES) == FreshWaterFluid.MAX_USES, "The fluid state doesn't follow the block: %s", full);

        for (int left = FreshWaterFluid.MAX_USES - 1; left >= 1; left--)
        {
            check(helper, FreshWater.consume(level, pos, null), "Nothing to take with %d portions left", left + 1);
            check(helper, uses(helper, SOURCE) == left, "Expected %d portions left but got %d", left, uses(helper, SOURCE));
        }

        FluidState last = level.getFluidState(pos);
        check(helper, last.getOwnHeight() < full.getOwnHeight(), "The surface didn't go down: %.3f then %.3f", full.getOwnHeight(), last.getOwnHeight());

        check(helper, FreshWater.consume(level, pos, null), "Nothing to take with 1 portion left");
        check(helper, helper.getBlockState(SOURCE).isAir(), "The empty source is still there: %s", helper.getBlockState(SOURCE));
        check(helper, !FreshWater.consume(level, pos, null), "Took a portion out of air");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void bucketKeepsPortions(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        placeSource(helper, SOURCE, 4);
        BlockPos pos = helper.absolutePos(SOURCE);

        ItemStack bucket = BlockRegistry.FRESH_WATER.get().pickupBlock(null, level, pos, level.getBlockState(pos));
        check(helper, bucket.is(ItemRegistry.FRESH_WATER_BUCKET.get()), "Picked up %s", bucket);
        check(helper, FreshWaterBucketItem.getUses(bucket) == 4, "The bucket has %d portions", FreshWaterBucketItem.getUses(bucket));
        check(helper, helper.getBlockState(SOURCE).isAir(), "The source wasn't picked up");

        IFluidHandlerItem handler = bucket.getCapability(Capabilities.FluidHandler.ITEM);
        check(helper, handler != null, "The bucket has no fluid handler");
        FluidStack held = handler.getFluidInTank(0);
        check(helper, held.is(FluidRegistry.FRESH_WATER.get()) && held.getAmount() == 400, "The bucket holds %s", held);
        check(helper, handler.drain(300, IFluidHandler.FluidAction.SIMULATE).isEmpty(), "Part of the bucket can be drained");
        check(helper, handler.drain(1000, IFluidHandler.FluidAction.EXECUTE).getAmount() == 400, "The bucket can't be drained");
        check(helper, handler.getContainer().is(Items.BUCKET), "A drained bucket is %s", handler.getContainer());

        check(helper, ((BucketItem) bucket.getItem()).emptyContents(null, level, pos, null, bucket), "The bucket can't be emptied");
        check(helper, uses(helper, SOURCE) == 4, "The placed source has %d portions", uses(helper, SOURCE));

        ItemStack full = FreshWaterBucketItem.withUses(FreshWaterFluid.MAX_USES);
        check(helper, !full.has(DataComponentRegistry.FRESH_WATER_USES), "A full bucket carries a component");
        check(helper, full.is(Tags.Items.BUCKETS_WATER), "The bucket isn't a water bucket for recipes");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void bucketTopsUpSources(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        Item bucketItem = ItemRegistry.FRESH_WATER_BUCKET.get();

        // It all fits: the source gets the sum and the bucket is empty
        placeSource(helper, SOURCE, 5);
        Player player = playerOver(helper, SOURCE);
        player.setItemInHand(InteractionHand.MAIN_HAND, FreshWaterBucketItem.withUses(3));
        ItemStack result = bucketItem.use(level, player, InteractionHand.MAIN_HAND).getObject();
        check(helper, uses(helper, SOURCE) == 8, "5 + 3 portions made a source of %d", uses(helper, SOURCE));
        check(helper, result.is(Items.BUCKET), "The emptied bucket is %s", result);

        // It doesn't all fit: the source is full and the bucket keeps the rest
        player.setItemInHand(InteractionHand.MAIN_HAND, FreshWaterBucketItem.withUses(6));
        result = bucketItem.use(level, player, InteractionHand.MAIN_HAND).getObject();
        check(helper, uses(helper, SOURCE) == 10, "8 + 6 portions made a source of %d", uses(helper, SOURCE));
        check(helper, result.is(bucketItem) && FreshWaterBucketItem.getUses(result) == 4, "The bucket is left with %s, %d portions", result, FreshWaterBucketItem.getUses(result));

        // A full source takes nothing
        result = bucketItem.use(level, player, InteractionHand.MAIN_HAND).getObject();
        check(helper, uses(helper, SOURCE) == 10 && FreshWaterBucketItem.getUses(result) == 4, "A full source took water: source %d, bucket %d", uses(helper, SOURCE), FreshWaterBucketItem.getUses(result));

        // Callers that always empty the bucket: only when it all fits, never losing water
        BlockPos pos = helper.absolutePos(SOURCE);
        helper.setBlock(SOURCE, source(7));
        BucketItem bucket = (BucketItem) bucketItem;
        check(helper, !bucket.emptyContents(null, level, pos, null, FreshWaterBucketItem.withUses(4)), "4 portions were emptied in a source with room for 3");
        check(helper, uses(helper, SOURCE) == 7, "The refused bucket changed the source to %d", uses(helper, SOURCE));
        check(helper, bucket.emptyContents(null, level, pos, null, FreshWaterBucketItem.withUses(3)), "3 portions weren't emptied in a source with room for 3");
        check(helper, uses(helper, SOURCE) == 10, "7 + 3 portions made a source of %d", uses(helper, SOURCE));
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void canteenAndBottleTakePortions(GameTestHelper helper)
    {
        ServerLevel level = helper.getLevel();
        placeSource(helper, SOURCE, FreshWaterFluid.MAX_USES);
        Player player = playerOver(helper, SOURCE);

        // An empty canteen gets clean water
        ItemStack canteen = new ItemStack(ItemRegistry.CANTEEN.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, canteen);
        canteen.use(level, player, InteractionHand.MAIN_HAND);
        check(helper, ThirstUtil.getCapacityTag(canteen) == 1, "The canteen holds %d", ThirstUtil.getCapacityTag(canteen));
        check(helper, ThirstUtil.getHydrationEnumTag(canteen) == HydrationEnum.PURIFIED, "The canteen holds %s water", ThirstUtil.getHydrationEnumTag(canteen));
        check(helper, uses(helper, SOURCE) == 9, "After the canteen the source has %d portions", uses(helper, SOURCE));

        // Dirty water spoils it
        ItemStack dirty = new ItemStack(ItemRegistry.CANTEEN.get());
        ThirstUtil.setCapacityTag(dirty, 1);
        ThirstUtil.setHydrationEnumTag(dirty, HydrationEnum.NORMAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, dirty);
        dirty.use(level, player, InteractionHand.MAIN_HAND);
        check(helper, ThirstUtil.getCapacityTag(dirty) == 2 && ThirstUtil.getHydrationEnumTag(dirty) == HydrationEnum.NORMAL,
                "The dirty canteen holds %d of %s water", ThirstUtil.getCapacityTag(dirty), ThirstUtil.getHydrationEnumTag(dirty));
        check(helper, uses(helper, SOURCE) == 8, "After two canteens the source has %d portions", uses(helper, SOURCE));

        // A full canteen takes nothing
        ItemStack fullCanteen = new ItemStack(ItemRegistry.CANTEEN.get());
        ThirstUtil.setCapacityTag(fullCanteen, ((CanteenItem) fullCanteen.getItem()).getMaxCapacity(fullCanteen, level));
        ThirstUtil.setHydrationEnumTag(fullCanteen, HydrationEnum.PURIFIED);
        player.setItemInHand(InteractionHand.MAIN_HAND, fullCanteen);
        fullCanteen.use(level, player, InteractionHand.MAIN_HAND);
        check(helper, uses(helper, SOURCE) == 8, "A full canteen left %d portions", uses(helper, SOURCE));

        // A glass bottle gives purified water, not the water bottle of the game
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
        check(helper, CommonHooks.onItemRightClick(player, InteractionHand.MAIN_HAND) != null, "The glass bottle wasn't handled");
        ItemStack bottle = player.getItemInHand(InteractionHand.MAIN_HAND);
        check(helper, bottle.is(ItemRegistry.PURIFIED_WATER_BOTTLE.get()), "The bottle became %s", bottle);
        check(helper, uses(helper, SOURCE) == 7, "After the bottle the source has %d portions", uses(helper, SOURCE));
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void twoSourcesDontMakeAThird(GameTestHelper helper)
    {
        // A closed trough of three blocks, with a source at each end
        for (BlockPos around : BlockPos.betweenClosed(new BlockPos(0, 1, 1), new BlockPos(4, 2, 3)))
            helper.setBlock(around, Blocks.STONE);
        BlockPos middle = new BlockPos(2, 2, 2);
        helper.setBlock(middle, Blocks.AIR);
        helper.setBlock(middle.west(), source(FreshWaterFluid.MAX_USES));
        helper.setBlock(middle.east(), source(FreshWaterFluid.MAX_USES));

        helper.runAfterDelay(60, () -> {
            FluidState fluid = helper.getBlockState(middle).getFluidState();
            check(helper, FreshWater.isFreshWater(fluid), "Fresh water didn't flow: %s", helper.getBlockState(middle));
            check(helper, !fluid.isSource(), "Two sources made a third one");
            check(helper, uses(helper, middle.west()) == FreshWaterFluid.MAX_USES && uses(helper, middle.east()) == FreshWaterFluid.MAX_USES, "The sources changed");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void streamShrinksWithTheSource(GameTestHelper helper)
    {
        // A closed channel with the source at its west end
        for (BlockPos around : BlockPos.betweenClosed(new BlockPos(0, 1, 1), new BlockPos(9, 2, 3)))
            helper.setBlock(around, Blocks.STONE);
        BlockPos sourcePos = new BlockPos(1, 2, 2);
        for (int x = 2; x <= 8; x++)
            helper.setBlock(new BlockPos(x, 2, 2), Blocks.AIR);
        helper.setBlock(sourcePos, source(FreshWaterFluid.MAX_USES));

        helper.runAfterDelay(60, () -> {
            check(helper, reach(helper, sourcePos) == 7, "A full source flows %d blocks far", reach(helper, sourcePos));
            for (int i = 0; i < FreshWaterFluid.MAX_USES - 1; i++)
                FreshWater.consume(helper.getLevel(), helper.absolutePos(sourcePos), null);
        });
        helper.runAfterDelay(160, () -> {
            check(helper, uses(helper, sourcePos) == 1, "The source has %d portions", uses(helper, sourcePos));
            check(helper, reach(helper, sourcePos) == 1, "A nearly empty source flows %d blocks far", reach(helper, sourcePos));
            helper.succeed();
        });
    }

    /** Blocks of flowing fresh water east of this source. */
    private static int reach(GameTestHelper helper, BlockPos sourcePos)
    {
        int reach = 0;
        while (FreshWater.isFreshWater(helper.getBlockState(sourcePos.east(reach + 1)).getFluidState()))
            reach++;
        return reach;
    }
}

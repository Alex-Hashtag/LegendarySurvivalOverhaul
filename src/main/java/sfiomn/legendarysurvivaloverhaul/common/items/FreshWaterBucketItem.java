package sfiomn.legendarysurvivaloverhaul.common.items;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.blocks.FreshWaterBlock;
import sfiomn.legendarysurvivaloverhaul.common.fluids.FreshWater;
import sfiomn.legendarysurvivaloverhaul.common.fluids.FreshWaterBucketFluidHandler;
import sfiomn.legendarysurvivaloverhaul.common.fluids.FreshWaterFluid;
import sfiomn.legendarysurvivaloverhaul.registry.FluidRegistry;
import sfiomn.legendarysurvivaloverhaul.registry.ItemRegistry;

import java.util.List;

/**
 * A bucket of fresh water. It remembers the portions the source had left and gives them back to the source it places.
 * Emptied on a source it adds its portions to it, up to a full source, and keeps the rest.
 * A full bucket has no tag, so full buckets are all the same item.
 */
public class FreshWaterBucketItem extends BucketItem
{
    // Portions left, absent when the bucket is full
    public static final String USES_TAG = "FreshWaterUses";

    public FreshWaterBucketItem(Properties properties)
    {
        super(FluidRegistry.FRESH_WATER, properties);
    }

    // Forge only does it for the buckets of the plain bucket class
    @Override
    public ICapabilityProvider initCapabilities(@NotNull ItemStack stack, @Nullable CompoundTag nbt)
    {
        return new FreshWaterBucketFluidHandler(stack);
    }

    public static int getUses(ItemStack stack)
    {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(USES_TAG, Tag.TAG_ANY_NUMERIC))
            return FreshWaterFluid.MAX_USES;
        return Mth.clamp(tag.getInt(USES_TAG), 1, FreshWaterFluid.MAX_USES);
    }

    public static void setUses(ItemStack stack, int uses)
    {
        if (uses >= FreshWaterFluid.MAX_USES)
            stack.removeTagKey(USES_TAG);
        else
            stack.getOrCreateTag().putInt(USES_TAG, Math.max(1, uses));
    }

    public static ItemStack withUses(int uses)
    {
        ItemStack stack = new ItemStack(ItemRegistry.FRESH_WATER_BUCKET.get());
        setUses(stack, uses);
        return stack;
    }

    /**
     * Pours portions into the source at this position, as many as fit.
     *
     * @return the portions poured, 0 when there's no source here or it's full
     */
    public static int pourInto(Level level, BlockPos pos, int uses)
    {
        BlockState state = level.getBlockState(pos);
        if (!FreshWater.isSource(state))
            return 0;

        int held = state.getValue(FreshWaterBlock.USES);
        int poured = Math.min(uses, FreshWaterFluid.MAX_USES - held);
        if (poured > 0)
            level.setBlock(pos, state.setValue(FreshWaterBlock.USES, held + poured), 11);
        return poured;
    }

    // On a source that isn't full the bucket tops it up and keeps what didn't fit, instead of replacing it
    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand)
    {
        ItemStack stack = player.getItemInHand(hand);
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (hit.getType() == HitResult.Type.BLOCK && FreshWater.isSource(level, hit.getBlockPos()))
        {
            BlockPos pos = hit.getBlockPos();
            if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, hit.getDirection(), stack))
                return InteractionResultHolder.fail(stack);

            int uses = getUses(stack);
            int poured = pourInto(level, pos, uses);
            // A full source: nothing to do here, and no second source next to it either
            if (poured == 0)
                return InteractionResultHolder.fail(stack);

            playEmptySound(player, level, pos);
            player.awardStat(Stats.ITEM_USED.get(this));
            if (player.getAbilities().instabuild)
                return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
            if (poured == uses)
                return InteractionResultHolder.sidedSuccess(ItemUtils.createFilledResult(stack, player, new ItemStack(Items.BUCKET)), level.isClientSide());

            setUses(stack, uses - poured);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }
        return super.use(level, player, hand);
    }

    /**
     * Whoever calls this replaces the bucket by an empty one, so on a source it only works when the whole bucket fits.
     * {@link #use} and the dispenser handle the buckets that don't fit themselves, with {@link #pourInto}.
     */
    @Override
    public boolean emptyContents(@Nullable Player player, @NotNull Level level, @NotNull BlockPos pos, @Nullable BlockHitResult hitResult, @Nullable ItemStack container)
    {
        int uses = container != null ? getUses(container) : FreshWaterFluid.MAX_USES;

        BlockState existing = level.getBlockState(pos);
        if (FreshWater.isSource(existing))
        {
            if (existing.getValue(FreshWaterBlock.USES) + uses > FreshWaterFluid.MAX_USES)
                return false;

            pourInto(level, pos, uses);
            playEmptySound(player, level, pos);
            return true;
        }

        if (!super.emptyContents(player, level, pos, hitResult, container))
            return false;

        BlockState state = level.getBlockState(pos);
        if (FreshWater.isSource(state) && state.getValue(FreshWaterBlock.USES) != uses)
            level.setBlock(pos, state.setValue(FreshWaterBlock.USES, uses), 11);
        return true;
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @Nullable Level level, @NotNull List<Component> tooltipComponents, @NotNull TooltipFlag tooltipFlag)
    {
        super.appendHoverText(stack, level, tooltipComponents, tooltipFlag);
        tooltipComponents.add(Component.translatable("tooltip." + LegendarySurvivalOverhaul.MOD_ID + ".fresh_water_bucket.uses",
                getUses(stack), FreshWaterFluid.MAX_USES).withStyle(ChatFormatting.GRAY));
    }
}

package sfiomn.legendarysurvivaloverhaul.common.events;

import net.minecraft.core.BlockPos;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DispensibleContainerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.NotNull;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.fluids.FreshWater;
import sfiomn.legendarysurvivaloverhaul.common.fluids.FreshWaterBucketFluidHandler;
import sfiomn.legendarysurvivaloverhaul.common.items.FreshWaterBucketItem;
import sfiomn.legendarysurvivaloverhaul.registry.ItemRegistry;

public final class FreshWaterEvents
{
    private FreshWaterEvents()
    {
    }

    @EventBusSubscriber(modid = LegendarySurvivalOverhaul.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
    public static final class Game
    {
        private Game()
        {
        }

        /**
         * A glass bottle filled at a fresh water source takes one portion and gives purified water.
         * Without this the bottle would treat it as vanilla water: dirty, and endless.
         */
        @SubscribeEvent
        public static void onRightClickItem(PlayerInteractEvent.RightClickItem event)
        {
            ItemStack stack = event.getItemStack();
            if (!stack.is(Items.GLASS_BOTTLE))
                return;

            Player player = event.getEntity();
            Level level = event.getLevel();

            // The same look as the glass bottle of the game: sources only
            Vec3 eyes = player.getEyePosition();
            Vec3 reach = eyes.add(player.calculateViewVector(player.getXRot(), player.getYRot()).scale(player.blockInteractionRange()));
            BlockHitResult hit = level.clip(new ClipContext(eyes, reach, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, player));
            if (hit.getType() != HitResult.Type.BLOCK)
                return;

            BlockPos pos = hit.getBlockPos();
            if (!FreshWater.isSource(level, pos) || !level.mayInteract(player, pos))
                return;

            level.playSound(player, player.getX(), player.getY(), player.getZ(), SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 1.0F, 1.0F);
            if (!level.isClientSide)
            {
                FreshWater.consume(level, pos, player);
                player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
                ItemStack filled = ItemUtils.createFilledResult(stack, player, new ItemStack(ItemRegistry.PURIFIED_WATER_BOTTLE.get()));
                player.setItemInHand(event.getHand(), filled);
            }

            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        }
    }

    @EventBusSubscriber(modid = LegendarySurvivalOverhaul.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Mod
    {
        private Mod()
        {
        }

        // NeoForge only does it for the buckets of the plain bucket class
        @SubscribeEvent
        public static void onRegisterCapabilities(RegisterCapabilitiesEvent event)
        {
            event.registerItem(Capabilities.FluidHandler.ITEM, (stack, context) -> new FreshWaterBucketFluidHandler(stack), ItemRegistry.FRESH_WATER_BUCKET.get());
        }

        @SubscribeEvent
        public static void onCommonSetup(FMLCommonSetupEvent event)
        {
            // Same as the buckets of the game
            event.enqueueWork(() -> DispenserBlock.registerBehavior(ItemRegistry.FRESH_WATER_BUCKET.get(), new DefaultDispenseItemBehavior()
            {
                private final DefaultDispenseItemBehavior defaultBehavior = new DefaultDispenseItemBehavior();

                @Override
                public @NotNull ItemStack execute(@NotNull BlockSource source, @NotNull ItemStack stack)
                {
                    DispensibleContainerItem bucket = (DispensibleContainerItem) stack.getItem();
                    BlockPos pos = source.pos().relative(source.state().getValue(DispenserBlock.FACING));
                    Level level = source.level();
                    // Into a source: what doesn't fit stays in the bucket
                    if (FreshWater.isSource(level, pos))
                    {
                        int uses = FreshWaterBucketItem.getUses(stack);
                        int poured = FreshWaterBucketItem.pourInto(level, pos, uses);
                        if (poured == uses)
                            return this.consumeWithRemainder(source, stack, new ItemStack(Items.BUCKET));
                        if (poured > 0)
                            FreshWaterBucketItem.setUses(stack, uses - poured);
                        return stack;
                    }
                    if (bucket.emptyContents(null, level, pos, null, stack))
                    {
                        bucket.checkExtraContent(null, level, stack, pos);
                        return this.consumeWithRemainder(source, stack, new ItemStack(Items.BUCKET));
                    }
                    return this.defaultBehavior.dispense(source, stack);
                }
            }));
        }
    }
}

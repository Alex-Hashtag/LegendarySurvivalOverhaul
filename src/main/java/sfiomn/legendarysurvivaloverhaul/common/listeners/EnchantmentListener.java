package sfiomn.legendarysurvivaloverhaul.common.listeners;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.event.GrindstoneEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.items.drink.CanteenItem;
import sfiomn.legendarysurvivaloverhaul.registry.EnchantmentRegistry;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;

import static sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul.LOGGER;

@Mod.EventBusSubscriber(modid = LegendarySurvivalOverhaul.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class EnchantmentListener {

    private static final int TOO_EXPENSIVE_COST = 40;

    /**
     * Vanilla only combines two identical items in an anvil if they are damageable, which canteens aren't.
     * Merge the enchantments of two canteens of the same type the vanilla way instead.
     */
    @SubscribeEvent
    public static void onCanteenCombine(AnvilUpdateEvent event) {
        ItemStack left = event.getLeft();
        ItemStack right = event.getRight();

        if (!(left.getItem() instanceof CanteenItem) || !right.is(left.getItem()) || !event.getOutput().isEmpty())
            return;

        Map<Enchantment, Integer> rightEnchantments = EnchantmentHelper.getEnchantments(right);
        if (rightEnchantments.isEmpty())
            return;

        Map<Enchantment, Integer> merged = EnchantmentHelper.getEnchantments(left);
        int cost = 0;
        boolean changed = false;

        for (Map.Entry<Enchantment, Integer> entry : rightEnchantments.entrySet()) {
            Enchantment enchantment = entry.getKey();
            int rightLevel = entry.getValue();
            int leftLevel = merged.getOrDefault(enchantment, 0);

            boolean compatible = true;
            for (Enchantment other : merged.keySet()) {
                if (other != enchantment && !enchantment.isCompatibleWith(other)) {
                    compatible = false;
                    break;
                }
            }
            if (!compatible) {
                cost++;
                continue;
            }

            int newLevel = leftLevel == rightLevel ? rightLevel + 1 : Math.max(leftLevel, rightLevel);
            newLevel = Math.min(newLevel, enchantment.getMaxLevel());
            if (newLevel != leftLevel) {
                merged.put(enchantment, newLevel);
                changed = true;
            }
            cost += getAnvilCost(enchantment) * newLevel;
        }

        if (!changed)
            return;

        ItemStack output = left.copy();
        EnchantmentHelper.setEnchantments(merged, output);

        cost += left.getBaseRepairCost() + right.getBaseRepairCost();
        output.setRepairCost(AnvilMenu.calculateIncreasedRepairCost(Math.max(left.getBaseRepairCost(), right.getBaseRepairCost())));

        String name = event.getName();
        if (name != null && !name.isBlank() && !name.equals(left.getHoverName().getString())) {
            output.setHoverName(Component.literal(name));
            cost++;
        }

        if (cost >= TOO_EXPENSIVE_COST && (event.getPlayer() == null || !event.getPlayer().getAbilities().instabuild))
            return;

        event.setOutput(output);
        event.setCost(cost);
        event.setMaterialCost(1);
    }

    /** Same costs as the anvil. */
    private static int getAnvilCost(Enchantment enchantment) {
        return switch (enchantment.getRarity()) {
            case COMMON -> 1;
            case UNCOMMON -> 2;
            case RARE -> 4;
            case VERY_RARE -> 8;
        };
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onAnvilUpdate(AnvilUpdateEvent event) {
        ItemStack left = event.getLeft();
        ItemStack right = event.getRight();

        int leftPurity = EnchantmentHelper.getItemEnchantmentLevel(EnchantmentRegistry.PURITY.get(), left);
        int rightPurity = EnchantmentHelper.getItemEnchantmentLevel(EnchantmentRegistry.PURITY.get(), right);
        boolean leftHasPurity = leftPurity > 0 || stackHasPurityOnBook(left);
        boolean rightHasPurity = rightPurity > 0 || stackHasPurityOnBook(right);

        LOGGER.debug("AnvilUpdateEvent: side={}, left={}, right={}, leftPurity={}, rightPurity={}, leftHasPurityBook={}, rightHasPurityBook={}",
                event.getPlayer() != null ? (event.getPlayer().level().isClientSide ? "client" : "server") : "unknown",
                left.isEmpty() ? "empty" : left.getItem().getDescriptionId(),
                right.isEmpty() ? "empty" : right.getItem().getDescriptionId(),
                leftPurity, rightPurity,
                stackHasPurityOnBook(left), stackHasPurityOnBook(right));

        // Only mutate stacks on the server side to persist changes
        if (event.getPlayer() == null || event.getPlayer().level().isClientSide) {
            return;
        }

        // Case 1: Left is canteen (usual target), right provides Purity (book or another item with Purity)
        if (!left.isEmpty() && left.getItem() instanceof CanteenItem && leftPurity == 0 && rightHasPurity) {
            CanteenItem.onPurityApplied(left);
            LOGGER.debug("Purified LEFT canteen via anvil (book on right)");
        }

        // Case 2: Right is canteen (if user swaps), left provides Purity
        if (!right.isEmpty() && right.getItem() instanceof CanteenItem && rightPurity == 0 && leftHasPurity) {
            CanteenItem.onPurityApplied(right);
            LOGGER.debug("Purified RIGHT canteen via anvil (book on left)");
        }
    }

    private static boolean stackHasPurityOnBook(ItemStack stack) {
        if (stack.isEmpty() || stack.getItem() != Items.ENCHANTED_BOOK)
            return false;
        ListTag listtag = EnchantedBookItem.getEnchantments(stack);
        if (listtag == null)
            return false;
        ResourceLocation purityId = ForgeRegistries.ENCHANTMENTS.getKey(EnchantmentRegistry.PURITY.get());
        if (purityId == null)
            return false;
        for (int i = 0; i < listtag.size(); ++i) {
            CompoundTag tag = listtag.getCompound(i);
            String id = tag.getString("id");
            if (purityId.toString().equals(id)) {
                return tag.getShort("lvl") > 0;
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void onGrindstone(GrindstoneEvent.OnPlaceItem event) {
        ItemStack topItem = event.getTopItem();
        ItemStack bottomItem = event.getBottomItem();
        
        // Check if either item is a canteen with Purity
        if (topItem.getItem() instanceof CanteenItem) {
            int purityLevel = EnchantmentHelper.getItemEnchantmentLevel(EnchantmentRegistry.PURITY.get(), topItem);
            if (purityLevel > 0) {
                // Grindstone removes enchantments, so we don't need to do anything special here
                // The water will remain purified even after enchantment removal
            }
        }
        
        if (bottomItem.getItem() instanceof CanteenItem) {
            int purityLevel = EnchantmentHelper.getItemEnchantmentLevel(EnchantmentRegistry.PURITY.get(), bottomItem);
            if (purityLevel > 0) {
                // Same as above
            }
        }
    }
}

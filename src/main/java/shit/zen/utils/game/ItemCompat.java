package shit.zen.utils.game;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;

/**
 * Stand-in for the 1.20.1 item subclasses that Mojang flattened away in 1.21.
 * <p>
 * {@code SwordItem}, {@code PickaxeItem}, {@code DiggerItem}, {@code ArmorItem}, {@code BookItem},
 * {@code BowlFoodItem} and {@code ItemNameBlockItem} no longer exist: swords are plain {@code Item}s carrying an
 * {@code ATTRIBUTE_MODIFIERS} component and are identified through item tags, while armour is identified through the
 * {@code EQUIPPABLE} component. Everything below funnels those new data-driven definitions back into the boolean /
 * numeric predicates the ported modules were written against.
 */
public final class ItemCompat {
    private ItemCompat() {
    }

    public static boolean isSword(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(ItemTags.SWORDS);
    }

    public static boolean isPickaxe(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(ItemTags.PICKAXES);
    }

    public static boolean isAxe(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(ItemTags.AXES);
    }

    public static boolean isShovel(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(ItemTags.SHOVELS);
    }

    public static boolean isHoe(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(ItemTags.HOES);
    }

    /** Replaces {@code instanceof DiggerItem}: pickaxe, shovel, axe or hoe. */
    public static boolean isDigger(ItemStack stack) {
        return isPickaxe(stack) || isShovel(stack) || isAxe(stack) || isHoe(stack);
    }

    /** Replaces {@code instanceof ArmorItem}: the equipment slot declared by the {@code EQUIPPABLE} component. */
    public static EquipmentSlot armorSlot(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        if (equippable == null) {
            return null;
        }
        EquipmentSlot slot = equippable.slot();
        return switch (slot) {
            case HEAD, CHEST, LEGS, FEET -> slot;
            default -> null;
        };
    }

    public static boolean isArmor(ItemStack stack) {
        return armorSlot(stack) != null;
    }

    /** Replaces {@code ArmorItem#getDefense()}: summed {@code ARMOR} attribute modifier on the stack. */
    public static float armorDefense(ItemStack stack) {
        return attributeValue(stack, Attributes.ARMOR);
    }

    /** Summed {@code ARMOR_TOUGHNESS} modifier, used to break ties between materials. */
    public static float armorToughness(ItemStack stack) {
        return attributeValue(stack, Attributes.ARMOR_TOUGHNESS);
    }

    /** Replaces {@code SwordItem#getDamage()}: total {@code ATTACK_DAMAGE} the stack grants. */
    public static float attackDamage(ItemStack stack) {
        return attributeValue(stack, Attributes.ATTACK_DAMAGE);
    }

    /** Replaces {@code SwordItem#getDamage() + 1}: the tier bonus, approximated from the total attack damage. */
    public static float swordDamage(ItemStack stack) {
        float total = attackDamage(stack);
        return total <= 0.0f ? 0.0f : Math.max(0.0f, total - 3.0f);
    }

    private static float attributeValue(ItemStack stack, Holder<Attribute> attribute) {
        if (stack == null || stack.isEmpty()) {
            return 0.0f;
        }
        ItemAttributeModifiers modifiers = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (modifiers == null) {
            return 0.0f;
        }
        float[] total = { 0.0f };
        modifiers.forEach(EquipmentSlotGroup.ANY, (attrib, modifier) -> {
            if (attrib == attribute) {
                total[0] += (float) modifier.amount();
            }
        });
        return total[0];
    }

    /**
     * Replaces {@code Enchantments.SHARPNESS.getDamageBonus(level, MobType.UNDEFINED)}. Sharpness is now data driven
     * with an {@code additive} damage bonus of {@code 1 + 0.5 * (level - 1)} against every target.
     */
    public static float sharpnessBonus(int level) {
        return level <= 0 ? 0.0f : 0.5f + 0.5f * level;
    }

    public static boolean isBook(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return stack.is(Items.BOOK) || stack.is(Items.WRITABLE_BOOK) || stack.is(Items.WRITTEN_BOOK);
    }

    /** Replaces {@code instanceof BowlFoodItem}: the four stew/soup items served in a bowl. */
    public static boolean isBowlFood(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return stack.is(Items.MUSHROOM_STEW) || stack.is(Items.RABBIT_STEW)
                || stack.is(Items.BEETROOT_SOUP) || stack.is(Items.SUSPICIOUS_STEW);
    }

    /** Replaces {@code instanceof ItemNameBlockItem}: items that place a block but are not {@code BlockItem}s. */
    public static boolean isItemNameBlock(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return stack.is(Items.WHEAT_SEEDS) || stack.is(Items.BEETROOT_SEEDS) || stack.is(Items.MELON_SEEDS)
                || stack.is(Items.PUMPKIN_SEEDS) || stack.is(Items.TORCHFLOWER_SEEDS) || stack.is(Items.PITCHER_POD)
                || stack.is(Items.NETHER_WART);
    }
    /** Armour slots in the order the 1.20 {@code Inventory.armor} list used: feet, legs, chest, head. */
    public static java.util.List<ItemStack> armorSlots(net.minecraft.world.entity.LivingEntity entity) {
        return java.util.List.of(
                entity.getItemBySlot(EquipmentSlot.FEET),
                entity.getItemBySlot(EquipmentSlot.LEGS),
                entity.getItemBySlot(EquipmentSlot.CHEST),
                entity.getItemBySlot(EquipmentSlot.HEAD));
    }

    /** Stand-in for the removed {@code Inventory.offhand} list. */
    public static java.util.List<ItemStack> offhandSlots(net.minecraft.world.entity.LivingEntity entity) {
        return java.util.List.of(entity.getItemBySlot(EquipmentSlot.OFFHAND));
    }

    /**
     * Enchantment levels became registry driven in 1.21, so {@code EnchantmentHelper} wants a
     * {@code Holder<Enchantment>} instead of the old {@code Enchantment} constant. This resolves the
     * {@code ResourceKey} against the client level's registries and returns {@code 0} when unavailable.
     */
    public static int enchantLevel(ItemStack stack,
                                   net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> key) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        try {
            net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
            if (level == null) {
                return 0;
            }
            net.minecraft.core.HolderGetter<net.minecraft.world.item.enchantment.Enchantment> getter =
                    (net.minecraft.core.HolderGetter<net.minecraft.world.item.enchantment.Enchantment>) (net.minecraft.core.HolderGetter<?>)
                            level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
            return stack.getEnchantments().getLevel(getter.getOrThrow(key));
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
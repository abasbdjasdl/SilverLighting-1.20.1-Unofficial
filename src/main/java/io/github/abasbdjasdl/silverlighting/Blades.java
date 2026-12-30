package io.github.abasbdjasdl.silverlighting;

import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.registry.SlashBladeItems;
import mods.flammpfeil.slashblade.registry.slashblade.SlashBladeDefinition;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import javax.annotation.Nullable;
import java.util.HashMap;

import static io.github.abasbdjasdl.silverlighting.SilverLighting.id;

final class Blades {
    private static final String PREFIX = "item.silverlighting.";
    private Blades() {}

    @Nullable
    static ISlashBladeState state(ItemStack stack) {
        if (!(stack.getItem() instanceof ItemSlashBlade)) return null;
        return stack.getCapability(ItemSlashBlade.BLADESTATE).orElse(null);
    }

    static String name(ItemStack stack) {
        if (!stack.is(SilverLighting.BLADE.get())) return "";
        ISlashBladeState state = state(stack);
        if (state == null) return "";
        String key = state.getTranslationKey();
        return key.startsWith(PREFIX) ? key.substring(PREFIX.length()) : "";
    }

    static ItemStack create(RegistryAccess registry, String name) {
        var definition = registry.registryOrThrow(SlashBladeDefinition.REGISTRY_KEY).get(id(name));
        return definition == null ? ItemStack.EMPTY : definition.getBlade();
    }

    static ItemStack sync(ItemStack stack) {
        var state = state(stack);
        if (state != null && !stack.isEmpty()) {
            state.setNonEmpty();
            stack.getOrCreateTag().put("bladeState", state.serializeNBT());
        }
        return stack;
    }

    static boolean pay(ISlashBladeState state, int souls) {
        if (state.getProudSoulCount() < souls) return false;
        state.setProudSoulCount(state.getProudSoulCount() - souls);
        return true;
    }

    static ItemStack crystal(ResourceLocation key) {
        ItemStack crystal = new ItemStack(SlashBladeItems.PROUDSOUL_CRYSTAL.get());
        crystal.getOrCreateTag().putString("SpecialEffectType", key.toString());
        return crystal;
    }

    /** Only training, enchantments, placement and a custom name transfer across physical blades. */
    static ItemStack inherit(ItemStack from, ItemStack into) {
        var old = state(from);
        var next = state(into);
        if (next == null || old == null) return ItemStack.EMPTY;
        next.setKillCount(old.getKillCount());
        next.setRefine(old.getRefine());
        next.setProudSoulCount(old.getProudSoulCount());
        next.setAdjust(old.getAdjust());
        var enchantments = new HashMap<>(into.getAllEnchantments());
        from.getAllEnchantments().forEach((key, level) -> enchantments.merge(key, level, Math::max));
        EnchantmentHelper.setEnchantments(enchantments, into);
        if (from.hasCustomHoverName()) into.setHoverName(from.getHoverName());
        return sync(into);
    }

    static int number(ItemStack stack, String key) {
        CompoundTag tag = stack.getTagElement(SilverLighting.ID);
        return tag == null ? 0 : tag.getInt(key);
    }

    static void number(ItemStack stack, String key, int value) {
        if (value != 0) stack.getOrCreateTagElement(SilverLighting.ID).putInt(key, value);
        else if (stack.getTagElement(SilverLighting.ID) != null) stack.getTagElement(SilverLighting.ID).remove(key);
    }
}

package io.github.abasbdjasdl.silverlighting;

import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.item.ItemTierSlashBlade;
import mods.flammpfeil.slashblade.slasharts.SlashArts;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

final class AnimaBlade extends ItemSlashBlade {
    AnimaBlade() {
        super(new ItemTierSlashBlade(40, 4), 4, 0, new Properties());
    }

    @Override public void inventoryTick(ItemStack blade, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide && Blades.state(blade).isEmpty()) {
            // /give without a blade definition is the plain spiritual sheath.
            var base = Blades.create(level.registryAccess(), "animasheath");
            if (base.isEmpty()) return;
            Blades.state(blade).deserializeNBT(Blades.state(base).serializeNBT());
            blade.getOrCreateTag().putBoolean("Unbreakable", true);
            Blades.sync(blade);
        }
        super.inventoryTick(blade, level, entity, slot, selected);
    }

    @Override public void releaseUsing(ItemStack blade, Level level, LivingEntity user, int left) {
        var state = Blades.state(blade);
        if (!(user instanceof ServerPlayer player) || state.isBroken()) return;
        String name = Blades.name(blade);
        if (name.equals("animasheath") && SilverLighting.id("dress").equals(state.getSlashArtsKey())) {
            if (getUseDuration(blade) - left >= SlashArts.ChargeTicks) BladeArt.DRESS.cast(player, SlashArts.ArtsType.Success);
            return;
        }
        // Dokkaebi spawns without enchantments. Despell can also deliberately remove
        // the last enchantment. Neither situation should disable the route back.
        if (!blade.isEnchanted() && state.getSlashArtsKey() != null && SilverLighting.ID.equals(state.getSlashArtsKey().getNamespace())) {
            state.doChargeAction(user, getUseDuration(blade) - left);
            return;
        }
        super.releaseUsing(blade, level, user, left);
    }

    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, level, lines, flag);
        var boost = Boost.forBlade(stack);
        if (boost != null) {
            boolean enabled = boost.enabled(stack);
            lines.add(boost.label().copy().append(" ").append(Component.translatable(enabled ? "options.on" : "options.off")
                    .withStyle(enabled ? ChatFormatting.DARK_GREEN : ChatFormatting.DARK_RED)));
        }
        if (Blades.name(stack).equals(DemonSheath.DEMON)) {
            lines.add(Component.literal(Blades.number(stack, "energy") + " / " + DemonSheath.CAPACITY + " FE")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        int gift = Blades.number(stack, "gift");
        if (gift > 0) lines.add(Component.translatable("silverlighting.gift", gift).withStyle(ChatFormatting.GOLD));
    }
}

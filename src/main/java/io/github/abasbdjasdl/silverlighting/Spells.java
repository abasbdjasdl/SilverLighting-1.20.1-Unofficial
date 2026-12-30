package io.github.abasbdjasdl.silverlighting;

import mods.flammpfeil.slashblade.ability.StunManager;
import mods.flammpfeil.slashblade.ability.Untouchable;
import mods.flammpfeil.slashblade.capability.concentrationrank.ConcentrationRankCapabilityProvider;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.registry.SlashBladeItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

final class Spells {
    private Spells() {}

    static boolean isGleam(ItemStack blade) {
        String name = Blades.name(blade);
        return name.equals("animasheath_gold") || name.equals("animasheath_gleam");
    }

    static int levels(ItemStack stack) {
        return stack.isEnchanted() ? stack.getAllEnchantments().values().stream().mapToInt(Integer::intValue).sum() : 0;
    }

    private static Enchantment choose(ServerPlayer player, boolean rare, boolean all) {
        var pool = ForgeRegistries.ENCHANTMENTS.getValues().stream().filter(e -> !e.isCurse()
                && (all || (e.isDiscoverable() && (rare || !e.isTreasureOnly())
                && e.canEnchant(player.getMainHandItem())))).toList();
        return pool.isEmpty() ? null : pool.get(player.getRandom().nextInt(pool.size()));
    }

    /** Merge instead of appending duplicate enchantment tags. Never downgrade an over-level enchantment. */
    private static int add(ItemStack stack, Enchantment enchantment, int gift) {
        var enchants = new HashMap<>(stack.getAllEnchantments());
        int before = enchants.getOrDefault(enchantment, 0);
        int cap = Math.min(255, enchantment.getMaxLevel() + gift / 10);
        if (before >= cap) return 0;
        enchants.put(enchantment, before + 1);
        EnchantmentHelper.setEnchantments(enchants, stack);
        return before + 1;
    }

    static void enchant(ServerPlayer player, ItemStack blade, boolean just) {
        if (!just && player.isShiftKeyDown() && isGleam(blade)) {
            gift(player, blade);
            return;
        }
        var state = Blades.state(blade);
        int xp = just ? 100 : 500;
        int soul = just ? 1000 : 50;
        if (availableExperience(player) < xp || state.getProudSoulCount() < soul) return;
        var enchantment = choose(player, just, false);
        if (enchantment == null) return;
        int level = add(blade, enchantment, isGleam(blade) ? Blades.number(blade, "gift") : 0);
        if (level == 0) {
            if (!just) return;
            drop(player, enchantment, 1);
        }
        Blades.pay(state, soul);
        player.giveExperiencePoints(-xp);
    }

    static int availableExperience(ServerPlayer player) {
        // totalExperience can be stale after enchanting or /experience add ... levels.
        double n = player.experienceLevel;
        double atLevel = n <= 16 ? n * n + 6 * n : n <= 31 ? 2.5 * n * n - 40.5 * n + 360
                : 4.5 * n * n - 162.5 * n + 2220;
        return (int) Math.min(Integer.MAX_VALUE, atLevel + Math.round(player.experienceProgress * player.getXpNeededForNextLevel()));
    }

    private static void gift(ServerPlayer player, ItemStack blade) {
        var off = player.getOffhandItem();
        if (player.experienceLevel < 3 || off.isEmpty() || Blades.state(blade).getProudSoulCount() < 300) return;
        var enchants = new HashMap<>(blade.getAllEnchantments());
        if (enchants.isEmpty()) return;
        var key = new ArrayList<>(enchants.keySet()).get(player.getRandom().nextInt(enchants.size()));
        var single = off.copyWithCount(1);
        int gift = Blades.number(blade, "gift");
        int level = add(single, key, gift);
        if (level == 0) return;
        if (off.getCount() == 1) player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, single);
        else {
            off.shrink(1);
            player.getInventory().placeItemBackInInventory(single);
        }
        Blades.number(blade, "gift", gift + enchants.remove(key));
        EnchantmentHelper.setEnchantments(enchants, blade);
        player.giveExperienceLevels(-3);
        Blades.pay(Blades.state(blade), 300);
    }

    static void dispel(ServerPlayer player, ItemStack blade) {
        var state = Blades.state(blade);
        var enchantments = new HashMap<>(blade.getAllEnchantments());
        for (var it = enchantments.entrySet().iterator(); it.hasNext() && Blades.pay(state, 200); ) {
            var entry = it.next();
            drop(player, entry.getKey(), entry.getValue());
            it.remove();
        }
        EnchantmentHelper.setEnchantments(enchantments, blade);
    }

    private static void drop(ServerPlayer player, Enchantment enchantment, int level) {
        var soul = new ItemStack(SlashBladeItems.PROUDSOUL.get());
        soul.enchant(enchantment, level);
        player.drop(soul, false);
    }

    static void surge(ServerPlayer player, ItemStack blade) {
        var state = Blades.state(blade);
        var targets = Combat.targets(player, player.getBoundingBox().inflate(32, 16, 32));
        Untouchable.setUntouchable(player, 30);
        player.getCapability(ConcentrationRankCapabilityProvider.RANK_POINT)
                .ifPresent(rank -> rank.addRankPoint(player, rank.getMaxCapacity()));
        boolean protectedByGear = false;
        float damage = Combat.power(player) * (1 + .05f * levels(blade));
        for (var target : targets) {
            for (var item : target.getAllSlots()) protectedByGear |= item.isEnchanted();
            Combat.strike(player, target, damage);
            StunManager.setStun(target, 40);
        }
        var enchantment = choose(player, true, true);
        if (enchantment != null) add(blade, enchantment, 0);
        if (state.getRefine() > 0) state.setRefine(state.getRefine() - 1);
        else if (!protectedByGear) state.addSpecialEffect(BladeEffect.SPELL_WEAK.id());
    }

    static void decay(ServerPlayer player, ItemStack blade, boolean held) {
        var state = Blades.state(blade);
        if (held) {
            if (player.getRandom().nextFloat() >= .01f) return;
            var enchants = new HashMap<>(blade.getAllEnchantments());
            if (enchants.isEmpty()) return;
            enchants.remove(new ArrayList<>(enchants.keySet()).get(player.getRandom().nextInt(enchants.size())));
            EnchantmentHelper.setEnchantments(enchants, blade);
        } else if (!Blades.pay(state, 1)) {
            if (state.getKillCount() > 0) state.setKillCount(state.getKillCount() - 1);
            else if (state.getRefine() > 0) state.setRefine(state.getRefine() - 1);
            else if (!state.isBroken()) blade.hurtAndBreak(1, player, ItemSlashBlade.getOnBroken(blade));
        }
        Blades.sync(blade);
    }

    static void loot(ServerPlayer player, ItemStack blade, LivingEntity target) {
        int active = Blades.number(blade, "active");
        if (player.getRandom().nextFloat() >= .01f * (5 + active / 10) || !Combat.target(player, target)) return;
        List<ItemStack> gear = new ArrayList<>();
        int total = 0;
        for (var piece : target.getAllSlots()) {
            if (piece.isEnchanted()) gear.add(piece);
            total += levels(piece);
        }
        if (!gear.isEmpty()) {
            var item = gear.get(player.getRandom().nextInt(gear.size()));
            var enchants = new HashMap<>(item.getAllEnchantments());
            if (!enchants.isEmpty()) {
                var key = new ArrayList<>(enchants.keySet()).get(player.getRandom().nextInt(enchants.size()));
                int level = add(blade, key, Blades.number(blade, "gift"));
                if (level > 0) {
                    enchants.remove(key);
                    EnchantmentHelper.setEnchantments(enchants, item);
                }
            }
        }
        player.giveExperienceLevels(1 + total / 25 + active / 100);
        Blades.number(blade, "loot", Blades.number(blade, "loot") + 1);
        Blades.number(blade, "active", Math.max(0, active - 15));
    }
}

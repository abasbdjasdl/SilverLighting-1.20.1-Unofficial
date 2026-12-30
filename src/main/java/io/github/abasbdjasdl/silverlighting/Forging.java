package io.github.abasbdjasdl.silverlighting;

import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import mods.flammpfeil.slashblade.event.SlashBladeRegistryEvent;
import mods.flammpfeil.slashblade.event.bladestand.CopySpecialEffectFromBladeEvent;
import mods.flammpfeil.slashblade.event.bladestand.PreCopySpecialEffectFromBladeEvent;
import mods.flammpfeil.slashblade.registry.SlashBladeItems;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Set;

import static io.github.abasbdjasdl.silverlighting.SilverLighting.*;

@Mod.EventBusSubscriber(modid = ID)
public final class Forging {
    private static final String SLEEP = "silverlighting:sleep";
    private static final Set<String> HOLLOW = Set.of("silverlighting", "animasheath_wood", "animasheath_stone",
            "animasheath_iron", "animasheath_gold", "animasheath_diamond");

    private Forging() {}

    @SubscribeEvent
    public static void initialSeal(SlashBladeRegistryEvent.Post event) {
        // A declared sword_type:sealed is permanent on Resharped 1.9.68.
        if (event.getSlashBladeDefinition().getName().equals(id("animasheath"))) {
            Blades.state(event.getBlade()).setSealed(true);
            Blades.sync(event.getBlade());
        }
    }

    public static boolean onBreak(ItemStack blade, LivingEntity user) {
        var state = Blades.state(blade);
        if (state == null || !state.isBroken() || user == null || user.level().isClientSide) return false;
        if (state.onClick() && user instanceof Player player && BladeEffect.SOUL_FORGE.active(state, player)
                && Blades.pay(state, 2)) {
            state.setBroken(false);
            Blades.sync(blade);
            return true;
        }
        if (user instanceof ServerPlayer player) BladeVoices.say(player, blade, "bladebroken");
        if (Blades.number(blade, "fragile") != 0) {
            blade.shrink(1);
            user.broadcastBreakEvent(InteractionHand.MAIN_HAND);
            return true;
        }

        String name = Blades.name(blade);
        if (name.equals("dokkaebisheath")) {
            DemonSheath.release(blade);
            return true;
        }

        ItemStack result;
        if (blade.is(SlashBladeItems.SLASHBLADE_SILVERBAMBOO.get()) && state.getKillCount() >= 100) {
            result = new ItemStack(SHEATH.get());
        } else if (HOLLOW.contains(name)) {
            result = Blades.create(user.level().registryAccess(), "animasheath");
        } else {
            return false;
        }
        if (Blades.inherit(blade, result).isEmpty()) return false;
        if (user.getMainHandItem() == blade) {
            user.setItemInHand(InteractionHand.MAIN_HAND, result);
        } else if (user.getOffhandItem() == blade) {
            user.setItemInHand(InteractionHand.OFF_HAND, result);
        } else if (user instanceof Player player) {
            int slot = 0;
            while (slot < player.getInventory().getContainerSize() && player.getInventory().getItem(slot) != blade) slot++;
            if (slot == player.getInventory().getContainerSize()) return false;
            player.getInventory().setItem(slot, result);
        } else return false;
        Combat.sound(user, SoundEvents.ITEM_BREAK, 1, 1);
        return true;
    }

    @SubscribeEvent
    public static void sleep(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        var tag = player.getPersistentData();
        if (!player.isSleeping()) {
            tag.remove(SLEEP);
            return;
        }
        if (tag.getBoolean(SLEEP)) return;
        tag.putBoolean(SLEEP, true);
        ItemStack held = player.getMainHandItem();
        if (!held.is(SHEATH.get()) && !Blades.name(held).equals("animasheath")) return;
        var state = Blades.state(held);
        if (state.getRefine() <= 0) return;
        state.setRefine(state.getRefine() - 1);
        Blades.sync(held);
        ItemStack shard = new ItemStack(SHARD.get());
        if (!player.addItem(shard)) player.drop(shard, false);
    }

    @SubscribeEvent
    public static void anvil(AnvilUpdateEvent event) {
        ItemStack source = event.getLeft();
        ItemStack material = event.getRight();
        if (material.is(HEART.get()) && source.is(SlashBladeItems.PROUDSOUL_CRYSTAL.get())
                && source.hasTag() && BladeEffect.SPELL_WEAK.id().toString().equals(source.getTag().getString("SpecialEffectType"))) {
            ItemStack anti = new ItemStack(ANTI.get());
            anti.getOrCreateTag().putInt("proudSoul", 8000);
            anti.getTag().putInt("killCount", 100);
            anti.getTag().putInt("RepairCounter", 5);
            output(event, anti, 1);
            return;
        }
        if (!material.is(SHARD.get()) && !material.is(HEART.get()) && !material.is(ANTI.get())) return;
        if (Blades.state(source) == null) return;
        if (material.is(ANTI.get())) {
            if (Blades.name(source).equals("animasheath") && Blades.state(source).getKillCount() >= 1000) {
                var demon = Blades.create(event.getPlayer().level().registryAccess(), "dokkaebisheath");
                output(event, Blades.inherit(source, demon), 30);
            }
            return;
        }

        ItemStack result = source.copy();
        var state = Blades.state(result);
        if (material.is(SHARD.get())) {
            boolean restore = state.isSealed() || Blades.number(result, "fragile") != 0;
            state.setSealed(false);
            if (Blades.number(result, "restoreUnbreakable") != 0) {
                result.getOrCreateTag().putBoolean("Unbreakable", true);
                Blades.number(result, "restoreUnbreakable", 0);
            }
            Blades.number(result, "fragile", 0);
            state.setRefine(state.getRefine() + 1);
            output(event, Blades.sync(result), restore ? 30 : 2);
        } else {
            var enchants = new HashMap<>(result.getAllEnchantments());
            enchants.keySet().removeIf(Enchantment::isCurse);
            EnchantmentHelper.setEnchantments(enchants, result);
            state.setDefaultBewitched(true);
            state.setKillCount(state.getKillCount() + 100);
            state.setProudSoulCount(state.getProudSoulCount() + 8000);
            state.setRefine(state.getRefine() + 5);
            state.setDamage(0);
            state.setBroken(false);
            output(event, Blades.sync(result), 1);
        }
    }

    private static void output(AnvilUpdateEvent event, ItemStack stack, int cost) {
        if (stack.isEmpty()) return;
        if (event.getName() != null && !event.getName().isBlank() && !event.getName().equals(event.getLeft().getHoverName().getString())) {
            stack.setHoverName(Component.literal(event.getName()));
        }
        event.setOutput(stack);
        event.setCost(cost);
        event.setMaterialCost(1);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void extract(SlashBladeEvent.BladeStandAttackEvent event) {
        if (!(event.getDamageSource().getEntity() instanceof ServerPlayer player)) return;
        ItemStack anti = player.getMainHandItem();
        if (!anti.is(ANTI.get())) return;
        event.setCanceled(true);
        if (!Settings.ANTI.get() || event.getBlade().isEmpty()) return;
        var state = event.getSlashBladeState();
        var tag = anti.getTag();
        int kills = tag == null ? 0 : Math.max(0, tag.getInt("killCount"));
        int refine = tag == null ? 0 : Math.max(0, tag.getInt("RepairCounter"));
        int soul = tag == null ? 0 : Math.max(0, tag.getInt("proudSoul"));
        if (state.getKillCount() < kills || state.getRefine() < refine || !Blades.pay(state, soul)) return;
        state.setKillCount(state.getKillCount() - kills);
        state.setRefine(state.getRefine() - refine);
        state.setSealed(true);
        ItemStack blade = event.getBlade();
        if (blade.getOrCreateTag().getBoolean("Unbreakable")) {
            Blades.number(blade, "restoreUnbreakable", 1);
            blade.removeTagKey("Unbreakable");
        }
        Blades.number(blade, "fragile", 1);
        var stand = event.getBladeStand();
        if (state.getSpecialEffects().isEmpty()) stand.spawnAtLocation(SlashBladeItems.PROUDSOUL_CRYSTAL.get());
        for (var effect : List.copyOf(state.getSpecialEffects())) {
            stand.spawnAtLocation(Blades.crystal(effect));
            state.removeSpecialEffect(effect);
        }
        stand.setItem(Blades.sync(blade), false);
        if (!player.isCreative()) anti.shrink(1);
        stand.playSound(SoundEvents.GLASS_BREAK, 1, .7f);
    }

    @SubscribeEvent
    public static void checkWeakness(PreCopySpecialEffectFromBladeEvent event) {
        if (!event.getSEKey().equals(BladeEffect.SPELL_WEAK.id()) || event.getOriginalEvent() == null) return;
        boolean valid = event.getOriginalEvent().getDamageSource().getEntity() instanceof ServerPlayer player
                && player.experienceLevel >= 30
                && player.getOffhandItem().getAllEnchantments().values().stream().anyMatch(level -> level >= 5);
        event.setCopiable(valid);
        event.setRemovable(valid);
    }

    @SubscribeEvent
    public static void payForCure(CopySpecialEffectFromBladeEvent event) {
        if (!event.getSEKey().equals(BladeEffect.SPELL_WEAK.id()) || !event.isRemovable()
                || event.getOriginalEvent() == null
                || !(event.getOriginalEvent().getDamageSource().getEntity() instanceof ServerPlayer player)) return;
        if (!player.isCreative()) {
            player.getOffhandItem().shrink(1);
            player.giveExperienceLevels(-30);
        }
        var blade = event.getBlade();
        Blades.number(blade, "gift", Blades.number(blade, "gift") + 10);
        Blades.sync(blade);
    }
}

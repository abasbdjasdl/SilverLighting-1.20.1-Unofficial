package io.github.abasbdjasdl.silverlighting;

import mods.flammpfeil.slashblade.capability.concentrationrank.ConcentrationRankCapabilityProvider;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

@Mod.EventBusSubscriber(modid = SilverLighting.ID)
public final class Combat {
    private Combat() {}

    static boolean target(ServerPlayer player, LivingEntity mob) {
        if (mob == player || !mob.isAlive() || !mob.isAttackable() || mob.isSpectator()
                || mob instanceof ArmorStand || player.isAlliedTo(mob) || mob.isAlliedTo(player)) return false;
        if (mob instanceof Player other) return Settings.PVP.get() && !other.isCreative()
                && player.server.isPvpAllowed() && player.canHarmPlayer(other);
        if (mob instanceof TamableAnimal pet && pet.isTame()) return false;
        return Settings.PASSIVE.get() || mob instanceof Enemy;
    }

    static List<LivingEntity> targets(ServerPlayer player, AABB box) {
        return player.level().getEntitiesOfClass(LivingEntity.class, box, mob -> target(player, mob));
    }

    static void sound(LivingEntity entity, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        entity.level().playSound(null, entity.getX(), entity.getY(), entity.getZ(), sound,
                net.minecraft.sounds.SoundSource.PLAYERS, volume, pitch);
    }

    static float power(Player player) {
        return Math.max(.5f, (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE));
    }

    static void strike(ServerPlayer player, LivingEntity mob, float damage) {
        if (damage <= 0 || !mob.isAlive()) return;
        mob.invulnerableTime = 0;
        mob.hurt(player.damageSources().playerAttack(player), damage);
    }

    @SubscribeEvent
    public static void attackPower(SlashBladeEvent.UpdateAttackEvent event) {
        if (!event.getBlade().is(SilverLighting.BLADE.get())) return;
        var state = event.getSlashBladeState();
        float attack = state.getBaseAttackModifier();
        if (!state.isBroken() && !state.isSealed()) attack += state.getAttackAmplifier();
        event.setNewDamage(attack - 1);
    }

    static void updatePower(ServerPlayer player, ItemStack blade, ISlashBladeState state) {
        int rank = player.getCapability(ConcentrationRankCapabilityProvider.RANK_POINT)
                .map(cap -> cap.getRank(player.level().getGameTime()).level).orElse(0);
        float attack = state.getBaseAttackModifier();
        float bonus = Boost.SPELLING.enabled(blade) ? Blades.number(blade, "inventoryLevels") : 0;
        if (rank >= 3) {
            float extra = 0;
            float multiplier = DemonSheath.DEMON.equals(Blades.name(blade)) ? 1.314f : 1;
            if (BladeEffect.BLOODED.active(state, player)) {
                int thousands = state.getKillCount() / 1000;
                extra += thousands * .5f;
                multiplier += thousands * .05f;
            }
            if (BladeEffect.SPELL_WEAVE.active(state, player)) {
                multiplier += .05f * (Spells.levels(blade) + Blades.number(blade, "gift") * .1f);
            }
            bonus += extra;
            if (rank == 7 || (rank >= 5 && state.getKillCount() >= 1000)) {
                bonus = (attack + bonus + Math.min(player.experienceLevel, 10 + state.getRefine())) * multiplier - attack;
            }
        }
        if (BladeEffect.PSEUDO_FORM.active(state, player)) bonus += state.getMaxDamage() / 100;
        if (state.getAttackAmplifier() != bonus) {
            state.setAttackAmplifier(bonus);
            Blades.sync(blade);
        }
    }

    @SubscribeEvent
    public static void protectAllies(LivingAttackEvent event) {
        if (event.getSource().getDirectEntity() instanceof mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword shot
                && shot.getPersistentData().getBoolean(SilverLighting.ID)
                && shot.getOwner() instanceof ServerPlayer player && !target(player, event.getEntity())) {
            event.setCanceled(true);
        }
    }
}

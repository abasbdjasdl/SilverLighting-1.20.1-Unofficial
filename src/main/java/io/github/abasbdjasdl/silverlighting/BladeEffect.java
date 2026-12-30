package io.github.abasbdjasdl.silverlighting;

import mods.flammpfeil.slashblade.ability.StunManager;
import mods.flammpfeil.slashblade.client.renderer.CarryType;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = SilverLighting.ID)
public enum BladeEffect {
    SOUL_FORGE(15), PNEUMA(20), TREMOR(35), BLOODED(35), SPELL_WEAVE(70), SPELL_WEAK(30), PSEUDO_FORM(50);

    private static final UUID ARMOR_REDUCTION = UUID.fromString("39ed0aba-7565-4055-8aff-6dc22e058e67");
    final String path = name().toLowerCase(Locale.ROOT);
    final int level;
    private final ResourceLocation key = SilverLighting.id(path);

    BladeEffect(int level) {
        this.level = level;
    }

    ResourceLocation id() { return key; }

    boolean active(ISlashBladeState state, Player player) {
        return state != null && player.experienceLevel >= level && state.hasSpecialEffect(key);
    }

    @SubscribeEvent
    public static void update(SlashBladeEvent.UpdateEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var blade = event.getBlade();
        var state = event.getSlashBladeState();
        // NONE leaves the entire model at the player's feet, with no carry transform.
        if ((blade.is(SilverLighting.SHEATH.get()) || blade.is(SilverLighting.BLADE.get()))
                && state.getCarryType() == CarryType.NONE) {
            state.setCarryType(CarryType.NINJA);
            Blades.sync(blade);
        }
        boolean held = player.getMainHandItem() == blade || player.getOffhandItem() == blade;
        if (blade.is(SilverLighting.BLADE.get())) {
            Boost.tick(player, blade, held);
            if (held) Combat.updatePower(player, blade, state);
        }
        BladeVoices.tick(player, event, held);
        if (state.getSpecialEffects().isEmpty()) return;
        if (held && player.tickCount % 20 == 0 && PNEUMA.active(state, player)) {
            for (var mob : Combat.targets(player, player.getBoundingBox().inflate(16))) {
                mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60));
            }
        }
        if (held && player.tickCount % 15 == 0 && state.hasSpecialEffect(SPELL_WEAVE.key)) {
            int count = Math.min(blade.getEnchantmentTags().size(), 7);
            if (count > 0) player.serverLevel().sendParticles(ParticleTypes.ENCHANT, player.getX(), player.getEyeY(),
                    player.getZ(), count, .5, .5, .5, .3);
        }
        if (state.hasSpecialEffect(SPELL_WEAK.key)) Spells.decay(player, blade, held);
    }

    @SubscribeEvent
    public static void protect(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var source = event.getSource();
        if (!source.is(DamageTypes.FALL) && !source.is(DamageTypes.DROWN) && !source.is(DamageTypes.IN_WALL)) return;
        if (PNEUMA.active(Blades.state(player.getMainHandItem()), player)
                || PNEUMA.active(Blades.state(player.getOffhandItem()), player)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void hit(SlashBladeEvent.HitEvent event) {
        if (!(event.getUser() instanceof ServerPlayer player)) return;
        var blade = event.getBlade();
        var target = event.getTarget();
        var state = event.getSlashBladeState();
        boolean killingBlow = !target.isAlive() && target.deathTime == 0;
        if (killingBlow && PSEUDO_FORM.active(state, player) && state.getMaxDamage() > 0) {
            state.setMaxDamage(state.getMaxDamage() + 1);
            Blades.sync(blade);
        }
        if (!killingBlow && TREMOR.active(state, player) && player.getRandom().nextFloat() < .25f) {
            tremor(target, (int) Combat.power(player) + state.getRefine());
        }
        if (SPELL_WEAVE.active(state, player) && Blades.number(blade, "gift") >= 50
                && player.getRandom().nextFloat() < .2f) {
            int sum = Spells.levels(blade);
            state.setProudSoulCount(state.getProudSoulCount() + sum * 10);
            player.giveExperiencePoints(sum);
        }
        if (Boost.SPELLING.enabled(blade)) Spells.loot(player, blade, target);
        if (killingBlow && player.getRandom().nextFloat() < .2f) BladeVoices.say(player, blade, "kill");
    }

    private static void tremor(LivingEntity target, int damage) {
        StunManager.setStun(target, 80);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() == EquipmentSlot.Type.ARMOR) {
                target.getItemBySlot(slot).hurtAndBreak(damage, target, entity -> entity.broadcastBreakEvent(slot));
            }
        }
        var armor = target.getAttribute(Attributes.ARMOR);
        if (!(target instanceof Player) && armor != null && armor.getModifier(ARMOR_REDUCTION) == null) {
            armor.addPermanentModifier(new AttributeModifier(ARMOR_REDUCTION, "Tremor", -.3,
                    AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
    }
}

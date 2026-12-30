package io.github.abasbdjasdl.silverlighting;

import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.slasharts.SlashArts.ArtsType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Locale;

/** Executed by the selected Resharped combo, never when merely querying a slash art. */
enum BladeArt {
    DRESS(21, 41), DEDICATION(400, 459), HOPE(230, 281),
    LEAFSWIM(700, 743), DESTROY(500, 576), MURDEROUS(2000, 2019),
    SPELL(800, 839), DESPELL(839, 877), RECRYSTAL(200, 218), NOUTOU(100, 132);

    final String path = name().toLowerCase(Locale.ROOT);
    final int startFrame;
    final int endFrame;

    BladeArt(int startFrame, int endFrame) {
        this.startFrame = startFrame;
        this.endFrame = endFrame;
    }

    boolean hasJust() { return this == SPELL || this == MURDEROUS; }
    boolean hasSuper() { return this == HOPE || this == DEDICATION || this == SPELL || this == DESPELL; }

    void cast(LivingEntity user, ArtsType type) {
        if (!(user instanceof ServerPlayer player) || type == ArtsType.Fail) return;
        ItemStack blade = player.getMainHandItem();
        var state = Blades.state(blade);
        if (state == null || state.isBroken() || blade.is(SilverLighting.SHEATH.get())) return;
        if (type == ArtsType.Super && hasSuper()) {
            if (this == SPELL && Spells.isGleam(blade)) {
                Spells.surge(player, blade);
            } else {
                if ((this == DEDICATION || this == HOPE) && !Blades.name(blade).equals("puresilver")) return;
                BladeArt next = switch (this) {
                    case DEDICATION -> HOPE;
                    case HOPE -> DEDICATION;
                    case SPELL -> DESPELL;
                    default -> SPELL;
                };
                state.setSlashArtsKey(SilverLighting.id(next.path));
            }
        } else {
            switch (this) {
                case DRESS -> dress(player, blade);
                case DEDICATION -> dedicate(player, blade);
                case HOPE -> Techniques.hope(player, blade);
                case LEAFSWIM -> Techniques.leafSwim(player, blade);
                case DESTROY -> Techniques.shatter(player, blade);
                case MURDEROUS -> Techniques.rush(player, blade, type == ArtsType.Jackpot);
                case SPELL -> Spells.enchant(player, blade, type == ArtsType.Jackpot);
                case DESPELL -> Spells.dispel(player, blade);
                case RECRYSTAL -> recrystallize(player, blade);
                case NOUTOU -> DemonSheath.swallow(player, blade);
            }
        }
        if (player.getMainHandItem() == blade) Blades.sync(blade);
    }

    private static void dress(ServerPlayer player, ItemStack blade) {
        ItemStack source = player.getOffhandItem();
        if (source.isEmpty()) {
            String name = Blades.name(blade);
            if (name.isEmpty()) return;
            source = Blades.create(player.level().registryAccess(), name);
        }
        var appearance = Blades.state(source);
        if (appearance == null) return;
        var state = Blades.state(blade);
        state.setModel(appearance.getModel().orElse(null));
        state.setTexture(appearance.getTexture().orElse(null));
        Combat.sound(player, SoundEvents.ARMOR_EQUIP_LEATHER, 1, 1);
    }

    private static void dedicate(ServerPlayer player, ItemStack blade) {
        var state = Blades.state(blade);
        boolean silver = Blades.name(blade).equals("silverlighting");
        if (!silver && !Blades.name(blade).equals("puresilver")) {
            int ticks = (int) (400 * Math.log1p(Math.max(1, state.getMaxDamage())));
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, ticks));
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, ticks));
            return;
        }

        int duration = Math.min(3000, Math.max(1, state.getMaxDamage())) * 20;
        int missing = Math.max(0, 120 - (state.getMaxDamage() - state.getDamage()));
        int souls = 2 * missing;
        boolean collapse = !silver && state.getProudSoulCount() < souls;
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, duration / 20, silver ? 5 : collapse ? 4 : 2));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, duration / 2, silver ? 1 : 0));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, silver || collapse ? duration : duration / 2, 1));
        player.addEffect(new MobEffectInstance(MobEffects.JUMP, duration / 2, silver ? 1 : 0));
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, duration / 2, collapse ? 1 : 0));
        if (silver || collapse) {
            player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, duration / 2, (int) (player.getMaxHealth() * .1f)));
        }
        if (collapse) Techniques.vortex(player);
        if (player.isCreative()) return;
        if (silver || collapse) {
            // A deliberate sacrifice must not roll Unbreaking.
            blade.getItem().damageItem(blade, state.getMaxDamage(), player, ItemSlashBlade.getOnBroken(blade));
        } else {
            Blades.pay(state, souls);
            state.setDamage(state.getMaxDamage() - 1);
        }
    }

    private static void recrystallize(ServerPlayer player, ItemStack blade) {
        var state = Blades.state(blade);
        // Zero is Resharped's indestructible sentinel. Never grant it by consuming the last 16 points.
        if (state.getMaxDamage() <= 16 || blade.getOrCreateTag().getBoolean("Unbreakable")) return;
        state.setMaxDamage(state.getMaxDamage() - 16);
        state.setDamage(Math.min(state.getDamage(), state.getMaxDamage() - 1));
        player.drop(new ItemStack(Items.DIAMOND), false);
        player.serverLevel().sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1, player.getZ(),
                10, .25, .35, .25, .05);
        if (Blades.name(blade).equals("animasheath_phos")) {
            player.setAbsorptionAmount(player.getAbsorptionAmount() + 4);
            Techniques.crystalDrive(player, state.getColorCode());
        }
    }
}

package io.github.abasbdjasdl.silverlighting;

import mods.flammpfeil.slashblade.SlashBlade;
import mods.flammpfeil.slashblade.ability.StunManager;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import mods.flammpfeil.slashblade.event.handler.InputCommandEvent;
import mods.flammpfeil.slashblade.registry.ComboStateRegistry;
import mods.flammpfeil.slashblade.slasharts.Drive;
import mods.flammpfeil.slashblade.util.InputCommand;
import mods.flammpfeil.slashblade.util.KnockBacks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import static io.github.abasbdjasdl.silverlighting.SilverLighting.id;
import static io.github.abasbdjasdl.silverlighting.SilverLighting.NETWORK;

@Mod.EventBusSubscriber(modid = SilverLighting.ID)
public enum Boost {
    PURECLEAR(false), SOUND(false), BREAK(true), PRESSURE(false), SPELLING(true), SHARDSTORM(true);

    private static final UUID PRESSURE_HEALTH = UUID.fromString("7aacf5ab-e711-4cf7-87d0-6586d773ab91");
    private static final Map<ServerPlayer, Map<BlockPos, BlockState>> MARKS = new WeakHashMap<>();
    private final boolean heldOnly;
    private final String translation = "boost.silverlighting." + name().toLowerCase(Locale.ROOT);

    Boost(boolean heldOnly) { this.heldOnly = heldOnly; }

    Component label() { return Component.translatable(translation); }

    @Nullable static Boost forBlade(ItemStack stack) {
        return switch (Blades.name(stack)) {
            case "puresilver" -> PURECLEAR;
            case "animasheath_drape" -> SOUND;
            case "animasheath_spite" -> BREAK;
            case "animasheath_edge" -> PRESSURE;
            case "animasheath_gleam" -> SPELLING;
            case "animasheath_phos" -> SHARDSTORM;
            default -> null;
        };
    }

    boolean enabled(ItemStack blade) { return Blades.number(blade, "boost") == 1 && forBlade(blade) == this; }

    private ItemStack heldBy(Player player) {
        if (enabled(player.getMainHandItem())) return player.getMainHandItem();
        if (enabled(player.getOffhandItem())) return player.getOffhandItem();
        return ItemStack.EMPTY;
    }

    record Toggle(boolean offHand) {}

    static void request(boolean offHand) { NETWORK.sendToServer(new Toggle(offHand)); }

    static void registerNetwork() {
        NETWORK.messageBuilder(Toggle.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((message, buffer) -> buffer.writeBoolean(message.offHand))
                .decoder(buffer -> new Toggle(buffer.readBoolean()))
                .consumerMainThread((message, context) -> {
                    var player = context.get().getSender();
                    if (player == null || !player.isAlive() || player.isSpectator()) return;
                    var data = player.getPersistentData();
                    long now = player.level().getGameTime();
                    if (data.getLong("silverlighting:toggle") > now) return;
                    data.putLong("silverlighting:toggle", now + 4);
                    toggle(player, message.offHand ? player.getOffhandItem() : player.getMainHandItem());
                }).add();
    }

    static void toggle(ServerPlayer player, ItemStack blade) {
        Boost boost = forBlade(blade);
        if (boost == null) return;
        var state = Blades.state(blade);
        if (boost.enabled(blade)) boost.close(player, blade);
        else {
            if (state.isBroken() || state.isSealed()) return;
            if (boost == SPELLING) {
                if (state.hasSpecialEffect(BladeEffect.SPELL_WEAK.id())) return;
                state.addSpecialEffect(BladeEffect.SPELL_WEAK.id());
            }
            if (boost == SHARDSTORM) {
                if (state.getMaxDamage() <= 1) return;
                state.setMaxDamage(Math.max(1, (int) (state.getMaxDamage() * .8f)));
                state.setDamage(Math.min(state.getDamage(), state.getMaxDamage() - 1));
            }
            var inventory = player.getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                var other = inventory.getItem(i);
                if (other != blade && boost.enabled(other)) boost.close(player, other);
            }
            Blades.number(blade, "boost", 1);
            Blades.sync(blade);
        }
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
    }

    private void close(ServerPlayer player, ItemStack blade) {
        Blades.number(blade, "boost", 0);
        if (this == SPELLING) {
            int loot = Blades.number(blade, "loot");
            int active = Blades.number(blade, "active");
            float chance = Mth.clamp(.5f + .05f * loot - .001f * active, 0, 1);
            if (player.getRandom().nextFloat() < chance) Blades.state(blade).removeSpecialEffect(BladeEffect.SPELL_WEAK.id());
            Blades.number(blade, "loot", 0);
            Blades.number(blade, "active", 0);
            Blades.number(blade, "inventoryLevels", 0);
            Combat.updatePower(player, blade, Blades.state(blade));
        } else if (this == BREAK) {
            var marks = MARKS.remove(player);
            if (marks != null) marks.forEach((pos, state) -> {
                if (player.level().hasChunkAt(pos) && player.level().getBlockState(pos) == state) {
                    Techniques.breakBlock(player, pos, true);
                }
            });
        }
        Blades.sync(blade);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) { MARKS.remove(event.getEntity()); }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { MARKS.remove(event.getEntity()); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void drop(ItemTossEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) return;
        var blade = event.getEntity().getItem();
        Boost boost = forBlade(blade);
        if (boost != null && boost.heldOnly && boost.enabled(blade)) boost.close(player, blade);
    }

    static void tick(ServerPlayer player, ItemStack blade, boolean held) {
        if (Blades.number(blade, "boost") == 0) return;
        Boost boost = forBlade(blade);
        if (boost == null) return;
        var state = Blades.state(blade);
        if (state.isBroken() || state.isSealed() || boost.heldOnly && !held) {
            boost.close(player, blade);
            return;
        }
        switch (boost) {
            case PURECLEAR -> {
                if (id("hope").equals(state.getSlashArtsKey())) {
                    if (player.getHealth() <= player.getMaxHealth() * .25f && Blades.pay(state, 50)) {
                        player.heal(1);
                        Blades.sync(blade);
                    }
                } else if (id("dedication").equals(state.getSlashArtsKey())) {
                    if (player.tickCount % 5 == 0) Techniques.rain(player, blade, player.position(), true);
                } else if (player.getRandom().nextFloat() < .01f) player.heal(1);
            }
            case SOUND -> sound(player);
            case PRESSURE -> {
                if (player.tickCount % 20 == 0) pressure(player, blade);
            }
            case SPELLING -> {
                if (!state.hasSpecialEffect(BladeEffect.SPELL_WEAK.id())) {
                    boost.close(player, blade);
                    return;
                }
                if (player.tickCount % 20 == 0) {
                    Blades.number(blade, "active", Math.min(350, Blades.number(blade, "active") + 1));
                }
                if (player.tickCount % 5 == 0) {
                    int sum = 0;
                    var inventory = player.getInventory();
                    for (int i = 0; i < inventory.getContainerSize(); i++) sum += Spells.levels(inventory.getItem(i));
                    Blades.number(blade, "inventoryLevels", sum);
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void stealLife(LivingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0
                || player.getHealth() >= player.getMaxHealth() || !Combat.target(player, event.getEntity())
                || Blades.state(player.getMainHandItem()) == null) return;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (PURECLEAR.enabled(stack) && id("hope").equals(Blades.state(stack).getSlashArtsKey())) {
                player.heal(Math.min(event.getAmount(), event.getEntity().getHealth()) * .03f);
                return;
            }
        }
    }

    private static void sound(ServerPlayer player) {
        double speed = player.getDeltaMovement().length();
        var area = player.getBoundingBox().inflate(5);
        if (speed > player.getAttributeValue(Attributes.MOVEMENT_SPEED)) {
            for (var target : Combat.targets(player, area)) {
                if (target instanceof Player) target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40));
                else {
                    StunManager.setStun(target, 20);
                    target.setDeltaMovement(Vec3.ZERO);
                }
            }
        }
        for (var shot : player.level().getEntitiesOfClass(Projectile.class, area,
                p -> p.getOwner() != player && p.getDeltaMovement().lengthSqr() > speed * speed)) {
            if (shot.getOwner() instanceof LivingEntity owner && !Combat.target(player, owner)) continue;
            shot.setDeltaMovement(shot.getDeltaMovement().normalize().scale(speed));
            shot.hasImpulse = true;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void mark(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof EntityAbstractSummonedSword shot)
                || !(event.getRayTraceResult() instanceof BlockHitResult hit)
                || !(shot.getOwner() instanceof ServerPlayer player) || BREAK.heldBy(player).isEmpty()) return;
        var pos = hit.getBlockPos().immutable();
        var block = player.level().getBlockState(pos);
        if (block.getDestroySpeed(player.level(), pos) < 2 || block.hasBlockEntity()) return;
        var marks = MARKS.computeIfAbsent(player, ignored -> new HashMap<>());
        if (marks.remove(pos) == block) Techniques.breakBlock(player, pos, true);
        else if (marks.size() < 256) marks.put(pos, block);
    }

    private static ItemStack weapon(LivingEntity entity) {
        return Blades.state(entity.getMainHandItem()) != null ? entity.getMainHandItem() : entity.getOffhandItem();
    }

    private static void pressure(ServerPlayer player, ItemStack blade) {
        var state = Blades.state(blade);
        ItemStack weapon = weapon(player);
        var attack = Blades.state(weapon);
        if (attack == null || state.getKillCount() < 2 || !(attack.getTargetEntity(player.level()) instanceof LivingEntity target)
                || !Combat.target(player, target)) return;
        var opponent = Blades.state(weapon(target));
        double kills = state.getKillCount() + (weapon == blade ? 0d : attack.getKillCount());
        double m = kills / Math.max(1f, target.getHealth() + (opponent == null ? 0 : opponent.getKillCount()));
        if (m < 10) return;
        state.setKillCount(state.getKillCount() - 2);
        Blades.sync(blade);
        int slow = m < 20 ? 0 : m < 25 ? 1 : m < 50 ? 2 : 4;
        int weak = m < 25 ? 0 : m < 50 ? 1 : m < 70 ? 3 : 4;
        int fatigue = m < 100 ? 0 : m < 150 ? 1 : m < 300 ? 2 : 4;
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, slow));
        if (m >= 15) target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, weak));
        if (m >= 50) target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40));
        if (m >= 70) target.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 40, fatigue));
        if (m < 100) return;
        int period = m < 200 ? 10 : m < 500 ? 7 : m < 700 ? 5 : m < 900 ? 3 : m < 1000 ? 2 : 1;
        if (m >= 150 && player.tickCount % (20 * period) == 0) StunManager.setStun(target, m >= 300 && m < 500 ? 40 : 20);
        if (m >= 500 && !(target instanceof Player)) {
            double chance = m < 700 ? .05 : m < 800 ? .35 : m < 1000 ? .5 : 1;
            if (player.getRandom().nextFloat() < chance) {
                for (var slot : EquipmentSlot.values()) {
                    var gear = target.getItemBySlot(slot);
                    if (!gear.isEmpty() && target.spawnAtLocation(gear.copy()) != null) target.setItemSlot(slot, ItemStack.EMPTY);
                }
            }
            var health = target.getAttribute(Attributes.MAX_HEALTH);
            if (m >= 1000 && health != null && health.getModifier(PRESSURE_HEALTH) == null) {
                health.addTransientModifier(new AttributeModifier(PRESSURE_HEALTH, "Pressure", -.01,
                        AttributeModifier.Operation.MULTIPLY_TOTAL));
            }
        }
        float damage = m < 200 ? 1 : m < 300 ? 2 : m < 500 ? 6 : m < 700 ? 8 : m < 800 ? 15 :
                m < 1000 ? 25 : Math.max(25, target.getMaxHealth() * .5f);
        Combat.strike(player, target, damage);
    }

    @SubscribeEvent
    public static void summon(InputCommandEvent event) {
        if (!event.getCurrent().contains(InputCommand.M_DOWN) || event.getOld().contains(InputCommand.M_DOWN)) return;
        ServerPlayer player = event.getEntity();
        var blade = SHARDSTORM.heldBy(player);
        if (blade.isEmpty() || player.getMainHandItem().is(SilverLighting.SHEATH.get())) return;
        var state = Blades.state(blade);
        var aim = state.getTargetEntity(player.level());
        var target = aim instanceof LivingEntity mob && Combat.target(player, mob) ? mob.getEyePosition()
                : player.getEyePosition().add(player.getLookAngle().scale(40));
        for (int side : new int[]{-1, 1}) {
            var sword = new EntityAbstractSummonedSword(SlashBlade.RegistryEvents.SummonedSword, player.level());
            var pos = player.getEyePosition().add(Vec3.directionFromRotation(0, player.getYRot() + 90).scale(side));
            var dir = target.subtract(pos);
            sword.setOwner(player);
            sword.setPos(pos);
            sword.setColor(state.getColorCode());
            sword.setDamage(3 + state.getMaxDamage() * .05f);
            sword.shoot(dir.x, dir.y, dir.z, 3, 0);
            sword.getPersistentData().putBoolean(SilverLighting.ID, true);
            player.level().addFreshEntity(sword);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void drive(SlashBladeEvent.DoSlashEvent event) {
        if (!(event.getUser() instanceof ServerPlayer player) || event.getBlade().is(SilverLighting.SHEATH.get())) return;
        var blade = SHARDSTORM.heldBy(player);
        if (blade.isEmpty()) return;
        var combo = event.getSlashBladeState().getComboSeq();
        if (ComboStateRegistry.COMBO_A1.getId().equals(combo) || ComboStateRegistry.COMBO_A2.getId().equals(combo)) return;
        var state = Blades.state(blade);
        int count = Math.min(6, 2 + state.getMaxDamage() / 100);
        double scale = .2 + state.getMaxDamage() * .02 / Combat.power(player);
        for (int i = 0; i < count; i++) {
            var offset = new Vec3(0, player.getRandom().nextGaussian() * .5, player.getRandom().nextGaussian() * .5);
            var drive = Drive.doSlash(player, event.getRoll() + 180f * i / count, 10, state.getColorCode(), offset,
                    false, scale, KnockBacks.cancel, 1.5f);
            drive.getPersistentData().putBoolean(SilverLighting.ID, true);
        }
    }
}

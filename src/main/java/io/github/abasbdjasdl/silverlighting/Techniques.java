package io.github.abasbdjasdl.silverlighting;

import mods.flammpfeil.slashblade.ability.StunManager;
import mods.flammpfeil.slashblade.ability.Untouchable;
import mods.flammpfeil.slashblade.entity.BladeStandEntity;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.entity.EntityDrive;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.registry.ComboStateRegistry;
import mods.flammpfeil.slashblade.registry.SlashBladeItems;
import mods.flammpfeil.slashblade.slasharts.Drive;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.IntPredicate;

import static io.github.abasbdjasdl.silverlighting.SilverLighting.id;

@Mod.EventBusSubscriber(modid = SilverLighting.ID)
public final class Techniques {
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, SilverLighting.ID);
    private static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, SilverLighting.ID);
    static final RegistryObject<EntityType<CrystalDrive>> CRYSTAL = ENTITIES.register("crystal_drive", () ->
            EntityType.Builder.of(CrystalDrive::new, MobCategory.MISC).sized(.5f, .5f)
                    .noSave().updateInterval(1).build(id("crystal_drive").toString()));
    static final RegistryObject<EntityType<HopeStand>> HOPE = ENTITIES.register("hope", () ->
            EntityType.Builder.of(HopeStand::new, MobCategory.MISC).sized(.8f, 2f)
                    .clientTrackingRange(10).build(id("hope").toString()));
    static final RegistryObject<EntityType<RainSword>> RAIN = ENTITIES.register("rain_sword", () ->
            EntityType.Builder.of(RainSword::new, MobCategory.MISC).sized(.35f, .35f)
                    .noSave().updateInterval(2).build(id("rain_sword").toString()));
    private static final RegistryObject<MobEffect> FLOAT = EFFECTS.register("leafswim",
            () -> new MobEffect(MobEffectCategory.BENEFICIAL, 0xefc381) {});
    private static final ResourceKey<DamageType> CRYSTAL_HIT = ResourceKey.create(Registries.DAMAGE_TYPE, id("crystal"));
    private static final String OWNER = "silverlighting:caster";

    private Techniques() {}

    static void register(IEventBus bus) {
        ENTITIES.register(bus);
        EFFECTS.register(bus);
    }

    static void crystalDrive(ServerPlayer player, int color) {
        var drive = new CrystalDrive(CRYSTAL.get(), player.level());
        drive.setOwner(player);
        drive.setPos(player.getEyePosition());
        drive.setColor(color);
        drive.setLifetime(200);
        drive.setRotationRoll(55);
        drive.setDamage(.25 * Combat.power(player));
        Vec3 look = player.getLookAngle();
        drive.shoot(look.x, look.y, look.z, 1.5f, 0);
        player.level().addFreshEntity(drive);
    }

    static final class CrystalDrive extends EntityDrive {
        CrystalDrive(EntityType<? extends CrystalDrive> type, Level level) {
            super(type, level);
        }

        @Override public void tick() {
            // The regular drive despawns on blocks and remembers victims permanently.
            baseTick();
            if (!level().isClientSide) {
                if (tickCount > getLifetime() || !(getOwner() instanceof ServerPlayer player) || !player.isAlive()) {
                    discard();
                    return;
                }
                var targets = Combat.targets(player, AABB.ofSize(position(), 3, 3, 3));
                double speed = targets.isEmpty() ? 1.5 : .075;
                setDeltaMovement(getDeltaMovement().normalize().scale(speed));
                if (!targets.isEmpty()) {
                    var damage = new DamageSource(level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                            .getHolderOrThrow(CRYSTAL_HIT), this, player);
                    for (var target : targets) {
                        StunManager.setStun(target, 20);
                        if (tickCount % 2 == 0) target.hurt(damage, (float) getDamage());
                        target.setDeltaMovement(Vec3.ZERO);
                    }
                }
            }
            setPos(position().add(getDeltaMovement()));
        }
    }

    static void hope(ServerPlayer player, ItemStack blade) {
        var stand = new HopeStand(HOPE.get(), player.level());
        var origin = player.position().add(0, .4, 0);
        stand.place(origin.add(player.getLookAngle().multiply(1, 0, 1)), player.getDirection());
        if (!player.level().noCollision(stand, stand.getBoundingBox())) stand.setPos(origin);
        if (!player.level().noCollision(stand, stand.getBoundingBox())) return;
        stand.setGlowingTag(true);
        stand.getPersistentData().putUUID(OWNER, player.getUUID());
        ItemStack displayed = Blades.sync(blade).copyWithCount(1);
        var state = Blades.state(displayed);
        state.setComboSeq(ComboStateRegistry.NONE.getId());
        state.setTargetEntityId(-1);
        state.setOnClick(false);
        stand.setItem(Blades.sync(displayed), false);
        if (player.level().addFreshEntity(stand)) {
            BladeVoices.say(player, blade, "charged");
            blade.shrink(1);
        }
    }

    /** One suspended blade with the stand's normal soul interactions, but no free stand item. */
    static final class HopeStand extends BladeStandEntity {
        HopeStand(EntityType<? extends HopeStand> type, Level level) {
            super(type, level);
            currentType = SlashBladeItems.BLADESTAND_V.get();
        }

        void place(Vec3 where, Direction facing) {
            setPos(where);
            setDirection(facing);
        }

        // HangingEntity normally snaps to a block face and destroys itself on movement.
        @Override public void setPos(double x, double y, double z) {
            setPosRaw(x, y, z);
            pos = BlockPos.containing(x, y, z);
            recalculateBoundingBox();
        }

        @Override protected void recalculateBoundingBox() {
            setBoundingBox(getDimensions(getPose()).makeBoundingBox(position()));
        }

        @Override public float getPickRadius() { return .2f; }
        @Override protected ItemStack getFrameItemStack() { return ItemStack.EMPTY; }

        @Override public void move(MoverType type, Vec3 motion) {
            Vec3 moved = Entity.collideBoundingBox(this, motion, getBoundingBox(), level(), java.util.List.of());
            setPos(position().add(moved));
            setOnGround(moved.y != motion.y && motion.y < 0);
            setDeltaMovement(moved.x == motion.x ? motion.x * .98 : 0,
                    moved.y == motion.y ? motion.y * .98 : 0, moved.z == motion.z ? motion.z * .98 : 0);
        }

        @Override public void push(double x, double y, double z) {
            setDeltaMovement(getDeltaMovement().add(x, y, z));
            hasImpulse = true;
        }

        @Override public void addAdditionalSaveData(CompoundTag tag) {
            super.addAdditionalSaveData(tag);
            tag.putDouble("HopeX", getX());
            tag.putDouble("HopeY", getY());
            tag.putDouble("HopeZ", getZ());
        }

        @Override public void readAdditionalSaveData(CompoundTag tag) {
            super.readAdditionalSaveData(tag);
            if (tag.contains("HopeY")) setPos(tag.getDouble("HopeX"), tag.getDouble("HopeY"), tag.getDouble("HopeZ"));
        }

        private boolean ownedBy(Player player) {
            return !isRemoved() && !getItem().isEmpty()
                    && (!getPersistentData().hasUUID(OWNER) || getPersistentData().getUUID(OWNER).equals(player.getUUID()));
        }

        @Override public boolean hurt(DamageSource source, float amount) {
            if (!(source.getDirectEntity() instanceof Player player) || !ownedBy(player)) return false;
            if (level().isClientSide) return true;
            var blade = getItem();
            if (!MinecraftForge.EVENT_BUS.post(new SlashBladeEvent.BladeStandAttackEvent(
                    blade, Blades.state(blade), this, source))) recover(player, InteractionHand.MAIN_HAND);
            return true;
        }

        @Override public InteractionResult interact(Player player, InteractionHand hand) {
            if (!ownedBy(player)) return InteractionResult.PASS;
            if (!level().isClientSide) recover(player, hand);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }

        private void recover(Player player, InteractionHand hand) {
            var stack = getItem().copy();
            stack.setEntityRepresentation(null);
            setItem(ItemStack.EMPTY, false);
            if (player.getItemInHand(hand).isEmpty()) player.setItemInHand(hand, stack);
            else player.getInventory().placeItemBackInInventory(stack);
            player.containerMenu.broadcastChanges();
            playSound(SoundEvents.ITEM_FRAME_REMOVE_ITEM, 1, 1);
            discard();
        }

        @Override public void tick() {
            super.tick();
            if (level().isClientSide || isRemoved()) return;
            if (getItem().isEmpty()) {
                discard();
                return;
            }
            if (!isNoGravity()) setDeltaMovement(getDeltaMovement().add(0, -.04, 0));
            move(MoverType.SELF, getDeltaMovement());
            if (tickCount % 5 != 0 || !getPersistentData().hasUUID(OWNER)) return;
            var owner = level().getPlayerByUUID(getPersistentData().getUUID(OWNER));
            if (!(owner instanceof ServerPlayer player) || !owner.isAlive()) return;
            var blade = getItem();
            var state = Blades.state(blade);
            if (state == null || !Blades.pay(state, 5)) return;
            rain(player, blade, position(), false);
            // Replacing the framed stack plays the placement sound on every volley.
            Blades.sync(blade);
        }
    }

    static void rain(ServerPlayer player, ItemStack blade, Vec3 center, boolean heal) {
        var state = Blades.state(blade);
        boolean alternate = blade.hasTag() && blade.getTag().getInt("RangeAttackType") != 0;
        float power = Math.max(1, state.getBaseAttackModifier() + state.getAttackAmplifier());
        float damage = power * (1.12f + .15f * blade.getEnchantmentLevel(Enchantments.POWER_ARROWS));
        int count = heal ? (alternate ? 4 : 5) : (alternate ? 16 : 21);
        int blades = !alternate ? 0 : !heal ? 2 : player.tickCount % 10 == 0 ? 1 : 0;
        for (int i = 0; i < count + blades; i++) {
            double angle = player.getRandom().nextDouble() * Math.PI * 2;
            double distance = Math.sqrt(player.getRandom().nextDouble()) * (i < count ? 8 : 6);
            Vec3 origin = center.add(Math.sin(angle) * distance, i < count ? 4 + i % 4 : 2, Math.cos(angle) * distance);
            var shot = new RainSword(RAIN.get(), player.level());
            shot.setPos(origin);
            shot.setOwner(player);
            shot.setColor(state.getColorCode());
            shot.setRoll((float) Math.toDegrees(angle));
            shot.setDamage(i < count ? damage : .2f * power);
            shot.getPersistentData().putBoolean(SilverLighting.ID, true);
            shot.healing = heal && i < count;
            if (i < count) shot.shoot(0, -1, 0, 1, 0);
            else shot.shoot(-Math.sin(angle), -.1, -Math.cos(angle), .6f, 0);
            player.level().addFreshEntity(shot);
        }
    }

    static final class RainSword extends EntityAbstractSummonedSword {
        private boolean healing;

        RainSword(EntityType<? extends RainSword> type, Level level) {
            super(type, level);
        }

        @Override public void tick() {
            if (!level().isClientSide) {
                if (tickCount > 35 || !(getOwner() instanceof ServerPlayer owner)) {
                    discard();
                    return;
                }
                if (healing && getBoundingBox().expandTowards(getDeltaMovement()).intersects(owner.getBoundingBox())) {
                    owner.heal(1);
                    discard();
                    return;
                }
            }
            super.tick();
        }
    }

    static void leafSwim(ServerPlayer player, ItemStack blade) {
        if (!Blades.pay(Blades.state(blade), 200)) return;
        for (var mob : Combat.targets(player, player.getBoundingBox().inflate(10, 6, 10))) {
            Combat.strike(player, mob, .5f * Combat.power(player));
            double theta = player.getRandom().nextDouble() * 2 * Math.PI;
            double force = .3 + 1.2 * player.getRandom().nextDouble();
            propel(mob, new Vec3(Math.sin(theta), Math.sqrt(2), Math.cos(theta)).scale(force));
        }
        player.addEffect(new MobEffectInstance(FLOAT.get(), 600, 0, false, false, false));
    }

    private static void propel(Entity entity, Vec3 velocity) {
        entity.setDeltaMovement(velocity);
        entity.hurtMarked = true;
    }

    // Short-lived actions use the casting player's server ticks. They are neither saved nor sent as entities.
    private static final Map<ServerPlayer, ArrayList<Action>> ACTIONS = new WeakHashMap<>();
    private record Action(int start, IntPredicate step) {}

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone event) { ACTIONS.remove(event.getOriginal()); }

    private static void start(ServerPlayer player, IntPredicate step) {
        ACTIONS.computeIfAbsent(player, key -> new ArrayList<>()).add(new Action(player.tickCount, step));
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { ACTIONS.remove(event.getEntity()); }

    @SubscribeEvent
    public static void changeLevel(PlayerEvent.PlayerChangedDimensionEvent event) { ACTIONS.remove(event.getEntity()); }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var player = event.player;
        if (player.hasEffect(FLOAT.get())) {
            if (player.isShiftKeyDown()) player.removeEffect(FLOAT.get());
            else if (!player.onGround()) {
                var motion = player.getDeltaMovement();
                // A gentle bob keeps the server and controlling client in sync without changing flight privileges.
                if (motion.y < 0) player.setDeltaMovement(motion.x, Math.sin(player.tickCount * Math.PI / 10) * .05, motion.z);
                player.fallDistance = 0;
                if (player.level().isClientSide) {
                    double angle = player.tickCount * .3;
                    player.level().addParticle(ParticleTypes.FALLING_SPORE_BLOSSOM, player.getX() + Math.cos(angle) * .65,
                            player.getY(), player.getZ() + Math.sin(angle) * .65, 0, -.06, 0);
                }
            }
        }
        if (!(player instanceof ServerPlayer server)) return;
        var actions = ACTIONS.get(server);
        if (actions == null) return;
        actions.removeIf(action -> !player.isAlive() || !action.step.test(player.tickCount - action.start + 1));
        if (actions.isEmpty()) ACTIONS.remove(server);
    }

    static void rush(ServerPlayer player, ItemStack blade, boolean just) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        var candidates = Combat.targets(player, new AABB(eye, eye.add(look.scale(12))).inflate(1.5));
        var target = candidates.stream().filter(e -> player.hasLineOfSight(e) && (e.getBoundingBox().inflate(1.5).contains(eye)
                || e.getBoundingBox().inflate(1.5).clip(eye, eye.add(look.scale(12))).isPresent()))
                .min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(player))).orElse(null);
        if (target == null) {
            Drive.doSlash(player, 90, 20, Vec3.ZERO, just, 1, 1);
            return;
        }
        var state = Blades.state(blade);
        float damage = 1 + state.getKillCount() * .0005f;
        if (!Blades.pay(state, 100)) blade.hurtAndBreak(just ? 1 : 10, player, ItemSlashBlade.getOnBroken(blade));
        Vec3 at = target.position();
        propel(player, at.subtract(player.position()).scale(.5));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 20, 0, true, false));
        Untouchable.setUntouchable(player, just ? 20 : 10);
        Combat.sound(player, SoundEvents.GENERIC_EXPLODE, .55f, 1.2f);
        start(player, tick -> {
            if (player.getMainHandItem() != blade || state.isBroken()) return false;
            for (var shot : player.level().getEntitiesOfClass(Projectile.class, player.getBoundingBox().inflate(1.5),
                    p -> p.getOwner() != player && !p.isNoGravity())) shot.discard();
            var mobs = Combat.targets(player, AABB.ofSize(at, 3, 3, 3));
            for (var mob : mobs) {
                Combat.strike(player, mob, damage);
                mob.setDeltaMovement(Vec3.ZERO);
            }
            player.serverLevel().sendParticles(ParticleTypes.CRIT, at.x, at.y + .8, at.z, 5, .5, .55, .5, .1);
            if (tick >= 20 || mobs.isEmpty()) {
                propel(player, look.scale(-.25).add(0, 1, 0));
                return false;
            }
            return true;
        });
    }

    static void vortex(ServerPlayer player) {
        Vec3 center = player.position().add(0, 1, 0);
        var area = AABB.ofSize(center, 16, 16, 16);
        start(player, tick -> {
            if (tick % 2 == 1) return true;
            var level = player.serverLevel();
            for (var entity : level.getEntities(player, area, e -> e instanceof ItemEntity
                    || e instanceof Projectile shot && shot.getOwner() != player
                    || e instanceof LivingEntity living && Combat.target(player, living))) {
                if (tick < 160) {
                    if (entity instanceof LivingEntity living) Combat.strike(player, living, .005f);
                    Vec3 diff = center.subtract(entity.position());
                    propel(entity, diff.normalize().scale(Math.min(1, diff.length() * .5)));
                } else propel(entity, new Vec3(0, 1.25, 0));
            }
            level.sendParticles(ParticleTypes.PORTAL, center.x, center.y, center.z, 12, 2, 1, 2, .14);
            if (tick == 160) Combat.sound(player, SoundEvents.GENERIC_EXPLODE, 1, 1);
            return tick < 160;
        });
    }

    static void shatter(ServerPlayer player, ItemStack blade) {
        var state = Blades.state(blade);
        int souls = state.getProudSoulCount();
        if (!Blades.pay(state, Math.max(10, souls / 500))) return;
        int reach = 2 + Math.min(5, souls / 20000);
        Vec3 start = player.position().add(0, 1, 0);
        Vec3 look = player.getLookAngle();
        var seen = new HashSet<BlockPos>();
        var hit = new HashSet<Integer>();
        start(player, tick -> {
            double distance = Math.min(tick * .5, reach);
            for (int angle = -30; angle <= 30; angle += 5) {
                Vec3 point = start.add(look.yRot((float) Math.toRadians(angle)).scale(distance));
                player.serverLevel().sendParticles(ParticleTypes.CRIT, point.x, point.y, point.z, 1, 0, 0, 0, 0);
                BlockPos pos = BlockPos.containing(point);
                for (int y = -1; y <= 1; y++) {
                    BlockPos block = pos.above(y);
                    if (seen.add(block)) breakBlock(player, block, false);
                }
                for (var target : Combat.targets(player, AABB.ofSize(point, 1, 2, 1))) {
                    if (hit.add(target.getId())) propel(target, look.scale(1.2));
                }
            }
            return distance < reach;
        });
    }

    static void breakBlock(ServerPlayer player, BlockPos pos, boolean hard) {
        var level = player.serverLevel();
        if (!player.mayBuild() || !level.hasChunkAt(pos) || !level.mayInteract(player, pos)
                || !level.getWorldBorder().isWithinBounds(pos)) return;
        var state = level.getBlockState(pos);
        float hardness = state.getDestroySpeed(level, pos);
        if (state.isAir() || state.hasBlockEntity() || state.liquid() || hardness < 0 || (hardness >= 2) != hard
                || !state.canEntityDestroy(level, pos, player)) return;
        if (ForgeHooks.onBlockBreakEvent(level, player.gameMode.getGameModeForPlayer(), player, pos) >= 0) {
            level.destroyBlock(pos, !player.isCreative(), player);
        }
    }
}

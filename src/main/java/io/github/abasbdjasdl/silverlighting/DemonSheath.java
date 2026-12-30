package io.github.abasbdjasdl.silverlighting;

import mods.flammpfeil.slashblade.ability.Guard;
import mods.flammpfeil.slashblade.ability.StunManager;
import mods.flammpfeil.slashblade.ability.Untouchable;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = SilverLighting.ID)
public final class DemonSheath implements IEnergyStorage, ICapabilityProvider {
    static final int CAPACITY = 1_000_000;
    static final String DEMON = "dokkaebisheath";
    private static final Map<ServerPlayer, Integer> SELECTED = new WeakHashMap<>();
    static final String WRAPPED = "silverlighting:wrapped";
    private final ItemStack blade;
    private final LazyOptional<IEnergyStorage> storage = LazyOptional.of(() -> this);

    private DemonSheath(ItemStack blade) {
        this.blade = blade;
    }

    @SubscribeEvent
    public static void attach(AttachCapabilitiesEvent<ItemStack> event) {
        // Blade capabilities are not yet initialized when this event fires.
        if (!(event.getObject().getItem() instanceof AnimaBlade)) return;
        var energy = new DemonSheath(event.getObject());
        event.addCapability(SilverLighting.id("energy"), energy);
        event.addListener(energy.storage::invalidate);
    }

    @Override public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        return cap == ForgeCapabilities.ENERGY && DEMON.equals(Blades.name(blade)) ? storage.cast() : LazyOptional.empty();
    }

    @Override public int receiveEnergy(int amount, boolean simulate) {
        int stored = getEnergyStored();
        int received = Math.max(0, Math.min(amount, CAPACITY - stored));
        if (received > 0 && !simulate) Blades.number(blade, "energy", stored + received);
        return received;
    }

    @Override public int extractEnergy(int amount, boolean simulate) {
        int stored = getEnergyStored();
        int extracted = Math.max(0, Math.min(amount, stored));
        if (extracted > 0 && !simulate) Blades.number(blade, "energy", stored - extracted);
        return extracted;
    }

    @Override public int getEnergyStored() { return Blades.number(blade, "energy"); }
    @Override public int getMaxEnergyStored() { return CAPACITY; }
    @Override public boolean canExtract() { return true; }
    @Override public boolean canReceive() { return true; }

    static void swallow(ServerPlayer user, ItemStack blade) {
        ItemStack off = user.getOffhandItem();
        if (!DEMON.equals(Blades.name(blade)) || off.getItem() instanceof ItemSlashBlade
                || !off.isDamageableItem() || off.getDamageValue() >= off.getMaxDamage()) return;
        var state = Blades.state(blade);
        blade.getOrCreateTag().put(WRAPPED, off.copyWithCount(1).save(new CompoundTag()));
        state.setMaxDamage(off.getMaxDamage());
        state.setDamage(off.getDamageValue());
        state.setBroken(false);
        off.shrink(1);
        Combat.sound(user, SoundEvents.ARMOR_EQUIP_CHAIN, 1, .8f);
        Blades.sync(blade);
    }

    static void release(ItemStack blade) {
        blade.removeTagKey(WRAPPED);
        var state = Blades.state(blade);
        state.setMaxDamage(40);
        state.setDamage(0);
        state.setBroken(false);
        Blades.sync(blade);
    }

    @SubscribeEvent
    public static void charge(SlashBladeEvent.UpdateEvent event) {
        if (!event.getLevel().isClientSide && DEMON.equals(Blades.name(event.getBlade()))) {
            event.getBlade().getCapability(ForgeCapabilities.ENERGY).ifPresent(s -> s.receiveEnergy(250, false));
        }
    }

    @SubscribeEvent
    public static void switchBlade(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        var inventory = player.getInventory();
        int slot = inventory.selected;
        Integer previous = SELECTED.put(player, slot);
        if (previous == null || slot == previous) return;
        var held = player.getMainHandItem();
        if (Blades.state(held) == null || held.is(SilverLighting.SHEATH.get())) return;

        for (int i = 0; i < 9; i++) {
            ItemStack candidate = inventory.getItem(i);
            if (!DEMON.equals(Blades.name(candidate)) || Blades.number(candidate, "energy") < CAPACITY) continue;
            var targets = Combat.targets(player, player.getBoundingBox().inflate(24));
            if (targets.isEmpty()) break;
            Blades.number(candidate, "energy", 0);
            float attack = Combat.power(player);
            for (LivingEntity target : targets) {
                StunManager.setStun(target, 80);
                target.setDeltaMovement(Vec3.ZERO);
                // Resharped's KillCounter credits the wielder's current blade once, on a real death.
                Combat.strike(player, target, target.getMaxHealth() * .25f + attack);
            }
            Combat.sound(player, SoundEvents.TOTEM_USE, .5f, 1.8f);
            break;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void guard(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0) return;
        var held = Blades.state(player.getMainHandItem());
        var source = event.getSource();
        if (held == null || held.isBroken() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || source.is(DamageTypeTags.BYPASSES_SHIELD)
                || !(source.getDirectEntity() instanceof LivingEntity || source.getDirectEntity() instanceof Projectile)
                || !Guard.getInstance().isInsideGuardableRange(source, player)) return;
        ItemStack anima = ItemStack.EMPTY;
        ItemStack demon = ItemStack.EMPTY;
        for (int i = 0; i < 9; i++) {
            var blade = player.getInventory().getItem(i);
            switch (Blades.name(blade)) {
                case "animasheath" -> {
                    if (anima.isEmpty() && Blades.state(blade).getRefine() > 0) anima = blade;
                }
                case DEMON -> {
                    if (demon.isEmpty() && blade.hasTag() && blade.getTag().contains(WRAPPED)) demon = blade;
                }
            }
        }
        if (anima.isEmpty()) return;
        if (!demon.isEmpty()) {
            var state = Blades.state(demon);
            int cost = Math.max(40, (int) (state.getMaxDamage() * .4f));
            if (state.getDamage() + cost >= state.getMaxDamage()) release(demon);
            else {
                state.setDamage(state.getDamage() + cost);
                Blades.sync(demon);
            }
        } else {
            var state = Blades.state(anima);
            int refine = state.getRefine();
            if (player.getRandom().nextDouble() >= .75 * Math.exp(1 - Math.sqrt(refine))) return;
            state.setRefine(refine - 1);
            Blades.sync(anima);
        }
        event.setCanceled(true);
        Untouchable.setUntouchable(player, 10);
        Combat.sound(player, SoundEvents.SHIELD_BLOCK, .8f, 1.2f);
    }
}

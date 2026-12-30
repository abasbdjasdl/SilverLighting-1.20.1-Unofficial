package io.github.abasbdjasdl.silverlighting;

import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerWakeUpEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;

import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = SilverLighting.ID)
public final class BladeVoices {
    private static final String SAVED = "silverlighting:unswerving";
    private static final Map<ItemStack, Boolean> WORN = new WeakHashMap<>();

    private BladeVoices() {}

    record Line(String key, Component blade) {}

    static void registerNetwork() {
        SilverLighting.NETWORK.messageBuilder(Line.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((line, buf) -> {
                    buf.writeUtf(line.key);
                    buf.writeComponent(line.blade);
                }).decoder(buf -> new Line(buf.readUtf(512), buf.readComponent()))
                .consumerMainThread((line, context) -> ClientEvents.speak(line)).add();
    }

    static void say(ServerPlayer player, ItemStack blade, String action) {
        if (!Settings.VOICES.get() || Blades.state(blade) == null
                || player instanceof net.minecraftforge.common.util.FakePlayer) return;
        if (blade.hasTag() && blade.getTag().hasUUID("Owner") && !blade.getTag().getUUID("Owner").equals(player.getUUID())) {
            action = "notowner";
        }
        var key = blade.getDescriptionId();
        if (!key.startsWith("item.")) return;
        String prefix = "silverlighting.voice." + action + "." + key.substring(5) + ".";
        SilverLighting.NETWORK.send(PacketDistributor.PLAYER.with(() -> player), new Line(prefix, blade.getHoverName()));
    }

    static void tick(ServerPlayer player, SlashBladeEvent.UpdateEvent event, boolean held) {
        if (!Settings.VOICES.get()) return;
        var blade = event.getBlade();
        var state = event.getSlashBladeState();
        if (!held) {
            if (event.getItemSlot() < 9 && player.getRandom().nextFloat() < .0001f) say(player, blade, "idle");
            return;
        }
        if (player.getUseItem() == blade && player.getTicksUsingItem() == state.getFullChargeTicks(player)
                && player.getRandom().nextBoolean()) say(player, blade, "charged");
        if (state.getMaxDamage() <= 0 || state.isBroken()) return;
        boolean damaged = state.getDamage() > state.getMaxDamage() / 2;
        Boolean wasWorn = WORN.put(blade, damaged);
        if (damaged && (Boolean.FALSE.equals(wasWorn) || player.getRandom().nextFloat() < .0001f)) {
            say(player, blade, "lowdamage");
        }
    }

    @SubscribeEvent
    public static void wake(PlayerWakeUpEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            say(player, player.getMainHandItem(), event.updateLevel() ? "badnight" : "goodnight");
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !Settings.UNSWERVING.get()) return;
        var blades = new ListTag();
        event.getDrops().removeIf(drop -> {
            if (!drop.getItem().is(SilverLighting.BLADE.get())) return false;
            blades.add(Blades.sync(drop.getItem()).save(new CompoundTag()));
            return true;
        });
        if (!blades.isEmpty()) player.getPersistentData().put(SAVED, blades);
    }

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone event) {
        if (!event.isWasDeath()) return;
        var original = event.getOriginal().getPersistentData();
        if (original.contains(SAVED)) event.getEntity().getPersistentData().put(SAVED, original.get(SAVED).copy());
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var tag = player.getPersistentData();
        var blades = tag.getList(SAVED, Tag.TAG_COMPOUND);
        tag.remove(SAVED);
        for (int i = 0; i < blades.size(); i++) {
            double angle = Math.PI * 2 * i / blades.size();
            var drop = new ItemEntity(player.level(), player.getX() + Math.sin(angle), player.getY() + .4,
                    player.getZ() + Math.cos(angle), ItemStack.of(blades.getCompound(i)));
            drop.setTarget(player.getUUID());
            drop.setGlowingTag(true);
            if (!player.level().addFreshEntity(drop)) player.getInventory().placeItemBackInInventory(drop.getItem());
        }
    }
}

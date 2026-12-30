package io.github.abasbdjasdl.silverlighting;

import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.event.BladeMotionEvent;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import mods.flammpfeil.slashblade.item.ItemSlashBladeDetune;
import mods.flammpfeil.slashblade.item.ItemTierSlashBlade;
import mods.flammpfeil.slashblade.registry.ComboStateRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

@Mod.EventBusSubscriber(modid = SilverLighting.ID)
public final class EmptySheath extends ItemSlashBladeDetune {
    EmptySheath() {
        super(new ItemTierSlashBlade(40, 2), 2, 0, new Properties());
        setModel(SilverLighting.id("model/sheath.obj"));
        setTexture(SilverLighting.id("model/sheath.png"));
    }

    @Override
    public <T extends LivingEntity> int damageItem(ItemStack stack, int amount, T user, java.util.function.Consumer<T> onBreak) {
        return Blades.number(stack, "fragile") == 0 ? 0 : super.damageItem(stack, amount, user, onBreak);
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int timeLeft) {
        // No blade to charge.
    }

    @Override
    public void appendSlashArt(ItemStack stack, List<Component> lines, ISlashBladeState state) {
        // Naming an enchanted sheath must not advertise the default Judgement Cut.
    }

    private static boolean canHit(ResourceLocation combo) {
        return ComboStateRegistry.COMBO_A1.getId().equals(combo) || ComboStateRegistry.COMBO_A2.getId().equals(combo);
    }

    @SubscribeEvent
    public static void onSuperArt(BladeMotionEvent event) {
        // A named, enchanted sheath can meet Resharped's 1,000-kill SSA check without charging.
        if (ComboStateRegistry.JUDGEMENT_CUT_END.getId().equals(event.getCombo())
                && event.getEntity().getMainHandItem().is(SilverLighting.SHEATH.get())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onSlash(SlashBladeEvent.DoSlashEvent event) {
        if (event.getBlade().is(SilverLighting.SHEATH.get()) && !canHit(event.getSlashBladeState().getComboSeq())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onMelee(LivingAttackEvent event) {
        // Aerial cleave and other direct area hits do not create a slash entity.
        if (event.getSource().getDirectEntity() instanceof LivingEntity user
                && user.getMainHandItem().is(SilverLighting.SHEATH.get())
                && !canHit(Blades.state(user.getMainHandItem()).getComboSeq())) {
            event.setCanceled(true);
        }
    }
}

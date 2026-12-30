package io.github.abasbdjasdl.silverlighting.mixin;

import io.github.abasbdjasdl.silverlighting.Forging;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Consumer;

@Mixin(value = ItemSlashBlade.class, remap = false)
abstract class BladeBreakMixin {
    // BreakEvent itself fires on repeated hits with a broken blade and has no wielder.
    // This callback runs only on the actual state change, after vetoes and before drops.
    @Inject(method = "damageItem", at = @At(value = "INVOKE",
            target = "Ljava/util/function/Consumer;accept(Ljava/lang/Object;)V"), cancellable = true)
    private <T extends LivingEntity> void silverlighting$onBreak(ItemStack blade, int amount, T user,
                                                                 Consumer<T> callback, CallbackInfoReturnable<Integer> result) {
        if (Forging.onBreak(blade, user)) result.setReturnValue(0);
    }
}

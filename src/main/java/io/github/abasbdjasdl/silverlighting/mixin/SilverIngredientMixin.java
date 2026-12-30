package io.github.abasbdjasdl.silverlighting.mixin;

import com.google.gson.JsonObject;
import io.github.abasbdjasdl.silverlighting.SheathIngredient;
import net.minecraft.world.item.crafting.RecipeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = RecipeManager.class, remap = false)
abstract class SilverIngredientMixin {
    // Forge's context-aware loader. Both crafting and smithing then use the stock
    // serializers, including their normal recipe synchronization to clients.
    @ModifyVariable(method = "fromJson(Lnet/minecraft/resources/ResourceLocation;Lcom/google/gson/JsonObject;"
            + "Lnet/minecraftforge/common/crafting/conditions/ICondition$IContext;)"
            + "Lnet/minecraft/world/item/crafting/Recipe;", at = @At("HEAD"), argsOnly = true)
    private static JsonObject silverlighting$allowSheath(JsonObject recipe) {
        return SheathIngredient.expand(recipe);
    }
}

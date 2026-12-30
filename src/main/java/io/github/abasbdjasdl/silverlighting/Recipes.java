package io.github.abasbdjasdl.silverlighting;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import mods.flammpfeil.slashblade.recipe.SlashBladeShapedRecipe;
import mods.flammpfeil.slashblade.recipe.SlashBladeShapedRecipeSerializer;
import mods.flammpfeil.slashblade.registry.SlashArtsRegistry;
import mods.flammpfeil.slashblade.registry.SlashBladeItems;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.crafting.AbstractIngredient;
import net.minecraftforge.common.crafting.IIngredientSerializer;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;

final class Recipes {
    static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, SilverLighting.ID);
    private static final RegistryObject<RecipeSerializer<?>> REPLACE = SERIALIZERS.register("replace_sheath",
            () -> new SlashBladeShapedRecipeSerializer<>(RecipeSerializer.SHAPED_RECIPE, ReplaceSheath::new));
    private static final RegistryObject<RecipeSerializer<?>> HEART = SERIALIZERS.register("forgerheart",
            () -> new SlashBladeShapedRecipeSerializer<>(RecipeSerializer.SHAPED_RECIPE, Heart::new));

    private Recipes() {}

    static final class ReplaceSheath extends SlashBladeShapedRecipe {
        ReplaceSheath(ShapedRecipe shaped, ResourceLocation output) {
            super(shaped, output);
        }

        @Override public NonNullList<ItemStack> getRemainingItems(CraftingContainer grid) {
            var rest = super.getRemainingItems(grid);
            // The central rodai gives up its own sheath. Training moves to the new blade only.
            rest.set(4, Blades.sync(new ItemStack(SilverLighting.SHEATH.get())));
            return rest;
        }

        @Override public RecipeSerializer<?> getSerializer() {
            return REPLACE.get();
        }
    }

    static final class Heart extends ShapedRecipe {
        Heart(ShapedRecipe shape, ResourceLocation ignored) {
            super(shape.getId(), shape.getGroup(), shape.category(), shape.getWidth(), shape.getHeight(),
                    shape.getIngredients(), shape.getResultItem(RegistryAccess.EMPTY));
        }

        @Override public boolean matches(CraftingContainer grid, Level level) {
            if (!super.matches(grid, level)) return false;
            Set<ResourceLocation> unique = new HashSet<>();
            for (ItemStack stack : grid.getItems()) {
                if (!stack.is(SlashBladeItems.PROUDSOUL_SPHERE.get())) continue;
                if (!stack.hasTag()) return false;
                ResourceLocation sa = ResourceLocation.tryParse(stack.getTag().getString("SpecialAttackType"));
                if (sa == null || sa.equals(SlashArtsRegistry.NONE.getId())
                        || !SlashArtsRegistry.REGISTRY.get().containsKey(sa) || !unique.add(sa)) return false;
            }
            return unique.size() == 8;
        }

        @Override public RecipeSerializer<?> getSerializer() {
            return HEART.get();
        }
    }

    /** The source requests level I or above, not an exact match on an NBT list. */
    static final class EnchantedIngot extends AbstractIngredient {
        private final Enchantment enchantment;

        EnchantedIngot(Enchantment enchantment) {
            super(Stream.of(new ItemValue(sample(enchantment))));
            this.enchantment = enchantment;
        }

        private static ItemStack sample(Enchantment enchantment) {
            ItemStack ingot = new ItemStack(SlashBladeItems.PROUDSOUL_INGOT.get());
            ingot.enchant(enchantment, 1);
            return ingot;
        }

        @Override public boolean test(ItemStack stack) {
            return stack != null && stack.is(SlashBladeItems.PROUDSOUL_INGOT.get()) && stack.getEnchantmentLevel(enchantment) >= 1;
        }

        @Override public boolean isSimple() {
            return false;
        }

        @Override public JsonElement toJson() {
            JsonObject json = new JsonObject();
            json.addProperty("type", "silverlighting:enchanted_ingot");
            json.addProperty("enchantment", ForgeRegistries.ENCHANTMENTS.getKey(enchantment).toString());
            return json;
        }

        @Override public IIngredientSerializer<EnchantedIngot> getSerializer() {
            return CODEC;
        }

        static final IIngredientSerializer<EnchantedIngot> CODEC = new IIngredientSerializer<>() {
            @Override public EnchantedIngot parse(FriendlyByteBuf buf) {
                return new EnchantedIngot(buf.readRegistryIdUnsafe(ForgeRegistries.ENCHANTMENTS));
            }

            @Override public EnchantedIngot parse(JsonObject json) {
                var key = new ResourceLocation(json.get("enchantment").getAsString());
                var enchantment = ForgeRegistries.ENCHANTMENTS.getValue(key);
                if (enchantment == null) throw new JsonSyntaxException("Unknown enchantment " + key);
                return new EnchantedIngot(enchantment);
            }

            @Override public void write(FriendlyByteBuf buf, EnchantedIngot value) {
                buf.writeRegistryIdUnsafe(ForgeRegistries.ENCHANTMENTS, value.enchantment);
            }
        };
    }
}

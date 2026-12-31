package io.github.abasbdjasdl.silverlightingqa;

import io.github.abasbdjasdl.silverlighting.SilverLighting;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.runtime.IJeiRuntime;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.registry.slashblade.SlashBladeDefinition;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

import java.util.List;

@JeiPlugin
public final class JeiChecks implements IModPlugin {
    private static IJeiRuntime runtime;

    @Override public ResourceLocation getPluginUid() {
        return new ResourceLocation("silverlighting_qa", "items");
    }

    @Override public void onRuntimeAvailable(IJeiRuntime jei) { runtime = jei; }
    @Override public void onRuntimeUnavailable() { runtime = null; }

    static void inspect(Minecraft mc) {
        var filter = runtime.getIngredientFilter();
        var name = ModList.get().getModContainerById(SilverLighting.ID).orElseThrow().getModInfo().getDisplayName();
        var tab = BuiltInRegistries.CREATIVE_MODE_TAB.get(SilverLighting.id("main"));
        var jeiName = runtime.getJeiHelpers().getModIdHelper().getModNameForModId(SilverLighting.ID);
        System.out.println("[SL-JEI] mod=" + name + " tab=" + tab.getDisplayName().getString() + " jei=" + jeiName);
        if (!"未尽之事".equals(name) || !name.equals(jeiName) || !name.equals(tab.getDisplayName().getString())) {
            throw new AssertionError("Inconsistent mod names");
        }
        filter.setFilterText("@" + name);
        var items = filter.getFilteredIngredients(VanillaTypes.ITEM_STACK);
        var blades = items.stream().filter(s -> s.is(SilverLighting.BLADE.get())).toList();
        System.out.println("[SL-JEI] blades=" + blades.size() + " " +
                blades.stream().map(ItemStack::getDescriptionId).toList());
        var registry = mc.level.registryAccess().registryOrThrow(SlashBladeDefinition.REGISTRY_KEY);
        var expected = registry.keySet().stream().filter(k -> SilverLighting.ID.equals(k.getNamespace()))
                .map(k -> registry.get(k).getBlade().getDescriptionId()).sorted().toList();
        if (expected.size() != 14 || !expected.equals(blades.stream().map(ItemStack::getDescriptionId).sorted().toList())) {
            throw new AssertionError("Missing or duplicate JEI blades");
        }
        for (var item : List.of(SilverLighting.SHEATH, SilverLighting.SHARD, SilverLighting.HEART, SilverLighting.ANTI)) {
            if (items.stream().filter(s -> s.is(item.get())).count() != 1) throw new AssertionError(item.getId());
        }
        var helper = runtime.getIngredientManager().getIngredientHelper(VanillaTypes.ITEM_STACK);
        var blade = mc.player.getMainHandItem();
        var copy = blade.copy().setHoverName(Component.literal("QA"));
        copy.getCapability(ItemSlashBlade.BLADESTATE).orElseThrow(AssertionError::new).setKillCount(500);
        copy.getOrCreateTagElement("silverlighting").putInt("boost", 1);
        for (var context : UidContext.values()) {
            if (!helper.getUniqueId(blade, context).equals(helper.getUniqueId(copy, context))) {
                throw new AssertionError("Training data changed JEI identity");
            }
        }
        System.out.println("[SL-JEI] PASS 14 distinct blades, sheath, 3 materials and stable identity");
    }
}

package io.github.abasbdjasdl.silverlighting;

import mods.flammpfeil.slashblade.init.DefaultResources;
import mods.flammpfeil.slashblade.registry.ComboStateRegistry;
import mods.flammpfeil.slashblade.registry.SlashBladeItems;
import mods.flammpfeil.slashblade.registry.combo.ComboState;
import mods.flammpfeil.slashblade.registry.specialeffects.SpecialEffect;
import mods.flammpfeil.slashblade.slasharts.SlashArts;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.common.crafting.CraftingHelper;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(SilverLighting.ID)
public final class SilverLighting {
    public static final String ID = "silverlighting";

    public static ResourceLocation id(String path) {
        return new ResourceLocation(ID, path);
    }

    static final SimpleChannel NETWORK = NetworkRegistry.newSimpleChannel(id("main"), () -> "1", "1"::equals, "1"::equals);

    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    private static final DeferredRegister<SlashArts> ARTS = DeferredRegister.create(SlashArts.REGISTRY_KEY, ID);
    private static final DeferredRegister<ComboState> COMBOS = DeferredRegister.create(ComboState.REGISTRY_KEY, ID);
    private static final DeferredRegister<SpecialEffect> EFFECTS = DeferredRegister.create(SpecialEffect.REGISTRY_KEY, ID);

    public static final RegistryObject<Item> SHEATH = ITEMS.register("sheath", EmptySheath::new);
    public static final RegistryObject<Item> BLADE = ITEMS.register("animasheath", AnimaBlade::new);
    public static final RegistryObject<Item> SHARD = ITEMS.register("brokenbamboo", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> HEART = ITEMS.register("forgerheart", () -> new FoilMaterial(Rarity.EPIC));
    public static final RegistryObject<Item> ANTI = ITEMS.register("anticrystal", () -> new FoilMaterial(Rarity.RARE));

    private static final class FoilMaterial extends Item {
        FoilMaterial(Rarity rarity) {
            super(new Properties().rarity(rarity));
        }

        @Override public boolean isFoil(ItemStack stack) {
            return true;
        }
    }

    private static RegistryObject<ComboState> action(BladeArt art, String suffix, SlashArts.ArtsType type) {
        return COMBOS.register(art.path + suffix, () -> ComboState.Builder.newInstance()
                .startAndEnd(art.startFrame, art.endFrame).motionLoc(DefaultResources.ExMotionLocation)
                .priority(10).timeout(300).next(user -> ComboStateRegistry.NONE.getId())
                .nextOfTimeout(user -> ComboStateRegistry.NONE.getId()).clickAction(user -> art.cast(user, type)).build());
    }

    public SilverLighting() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        for (BladeArt art : BladeArt.values()) {
            var normal = action(art, "", SlashArts.ArtsType.Success);
            var just = art.hasJust() ? action(art, "_just", SlashArts.ArtsType.Jackpot) : normal;
            var special = art.hasSuper() ? action(art, "_super", SlashArts.ArtsType.Super) : normal;
            ARTS.register(art.path, () -> new SlashArts(user -> normal.getId())
                    .setComboStateJust(user -> just.getId()).setComboStateSuper(user -> special.getId()).setProudSoulCost(0));
        }
        for (BladeEffect effect : BladeEffect.values()) {
            boolean free = effect != BladeEffect.SPELL_WEAK;
            EFFECTS.register(effect.path, () -> new SpecialEffect(effect.level, free, free));
        }

        // Resharped adds named blades to this tab from its synchronized data registry.
        TABS.register("main", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.silverlighting"))
                .icon(() -> new ItemStack(HEART.get())).displayItems((parameters, out) -> {
                    out.accept(SHEATH.get());
                    out.accept(SHARD.get());
                    out.accept(HEART.get());
                    out.accept(ANTI.get());
                    ItemStack book = new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("patchouli:guide_book")));
                    book.getOrCreateTag().putString("patchouli:book", "silverlighting:forge_diary");
                    out.accept(book);
                    for (BladeArt art : BladeArt.values()) {
                        ItemStack orb = new ItemStack(SlashBladeItems.PROUDSOUL_SPHERE.get());
                        orb.getOrCreateTag().putString("SpecialAttackType", id(art.path).toString());
                        out.accept(orb);
                    }
                    for (BladeEffect effect : BladeEffect.values()) out.accept(Blades.crystal(effect.id()));
                }).build());

        ITEMS.register(bus);
        TABS.register(bus);
        COMBOS.register(bus);
        ARTS.register(bus);
        EFFECTS.register(bus);
        Recipes.SERIALIZERS.register(bus);
        bus.addListener((net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent event) ->
                event.enqueueWork(() -> CraftingHelper.register(id("enchanted_ingot"), Recipes.EnchantedIngot.CODEC)));
        Settings.register();
        Boost.registerNetwork();
        BladeVoices.registerNetwork();
        Techniques.register(bus);
    }
}

package io.github.abasbdjasdl.silverlightingqa;

import com.mojang.authlib.GameProfile;
import io.github.abasbdjasdl.silverlighting.SilverLighting;
import io.netty.buffer.Unpooled;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.entity.BladeStandEntity;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import mods.flammpfeil.slashblade.event.bladestand.CopySpecialAttackFromBladeEvent;
import mods.flammpfeil.slashblade.event.bladestand.CopySpecialEffectFromBladeEvent;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.recipe.SlashBladeSmithingRecipe;
import mods.flammpfeil.slashblade.registry.SlashBladeItems;
import mods.flammpfeil.slashblade.registry.slashblade.SlashBladeDefinition;
import mods.flammpfeil.slashblade.util.AttackManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.UUID;

import static io.github.abasbdjasdl.silverlighting.SilverLighting.id;

@Mod("silverlighting_qa")
public final class PortChecks {
    private ServerLevel level;
    private FakePlayer player;
    private int assertions;
    private int failures;
    private ItemStack copiedArt = ItemStack.EMPTY;
    private ItemStack copiedEffect = ItemStack.EMPTY;

    public PortChecks() {
        if (Boolean.getBoolean("silverlighting.qa.client")) {
            MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) -> {
                if (!(e.getEntity() instanceof net.minecraft.server.level.ServerPlayer user)
                        || !user.getGameProfile().getName().equals("SilverLightingQA")) return;
                var registry = user.level().registryAccess().registryOrThrow(SlashBladeDefinition.REGISTRY_KEY);
                var inventory = user.getInventory();
                inventory.selected = 0;
                inventory.setItem(0, registry.get(id("puresilver")).getBlade());
                inventory.setItem(1, new ItemStack(SilverLighting.SHEATH.get()));
                inventory.setItem(2, ItemStack.EMPTY);
                var demo = registry.get(id("puresilver")).getBlade();
                state(demo).setProudSoulCount(200);
                inventory.setItem(3, demo);
                inventory.setItem(4, registry.get(id("animasheath_gleam")).getBlade());
                inventory.setItem(5, registry.get(id("animasheath_drape")).getBlade());
                inventory.setItem(6, registry.get(id("animasheath_edge")).getBlade());
                inventory.setItem(7, registry.get(id("animasheath_spite")).getBlade());
                inventory.setItem(8, registry.get(id("animasheath_phos")).getBlade());
                user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                user.inventoryMenu.broadcastChanges();
                user.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(0));
            });
            MinecraftForge.EVENT_BUS.addListener((TickEvent.PlayerTickEvent e) -> {
                if (e.phase != TickEvent.Phase.END || !(e.player instanceof net.minecraft.server.level.ServerPlayer user)
                        || !user.getGameProfile().getName().equals("SilverLightingQA")) return;
                // Let the world finish loading the previous test run's entities first.
                if (user.tickCount == 40) {
                    user.level().getEntitiesOfClass(BladeStandEntity.class, user.getBoundingBox().inflate(12),
                            stand -> id("hope").equals(net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(stand.getType()))
                                    && stand.getPersistentData().hasUUID("silverlighting:caster")
                                    && user.getUUID().equals(stand.getPersistentData().getUUID("silverlighting:caster")))
                            .forEach(Entity::discard);
                }
                var demo = user.getMainHandItem();
                if (user.getInventory().selected == 3 && demo.getDescriptionId().equals("item.silverlighting.puresilver")) {
                    demo.releaseUsing(user.level(), user, demo.getUseDuration() - 40);
                    var stands = user.level().getEntitiesOfClass(BladeStandEntity.class, user.getBoundingBox().inflate(4));
                    for (var stand : stands) if (stand.getType() == net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getValue(id("hope"))) {
                        stand.setPos(user.position().add(user.getLookAngle().multiply(3, 0, 3)).add(0, .4, 0));
                    }
                }
            });
        }
        if (Boolean.getBoolean("silverlighting.qa")) {
            MinecraftForge.EVENT_BUS.addListener(this::run);
            MinecraftForge.EVENT_BUS.addListener((CopySpecialAttackFromBladeEvent e) -> {
                copiedArt = e.getOrb().copy();
                System.out.println("[SL-QA] copied SA " + copiedArt.getTag() + " dropped " + e.getItemEntity());
            });
            MinecraftForge.EVENT_BUS.addListener((CopySpecialEffectFromBladeEvent e) -> copiedEffect = e.getOrb().copy());
        }
    }

    private void run(ServerStartedEvent event) {
        level = event.getServer().overworld();
        player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SilverQA"));
        player.moveTo(8.5, 64, 8.5, 0, 0);
        level.addNewPlayer(player);
        try {
            check("definitions", this::definitions);
            check("break and repair", this::breaking);
            check("crafting", this::crafting);
            check("silver recipes", this::silverRecipes);
            if (ModList.get().isLoaded("slashblade_addon")) check("SJAP", this::sjap);
            if (ModList.get().isLoaded("last_smith")) check("Last Smith", this::smith);
            check("combos", this::combos);
            check("blade hits", this::hits);
            check("anvil and energy", this::anvil);
            check("sleep", this::sleep);
            check("blade stand", this::stand);
            check("guard and iai", this::guardAndIai);
            check("slash arts", this::arts);
            check("art transitions", this::transitions);
            check("enchantments", this::spells);
            check("death and respawn", this::respawn);
        } finally {
            level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
        }
        System.out.println("[SL-QA] assertions=" + assertions + " failures=" + failures);
        if (failures > 0) event.getServer().halt(false);
    }

    private void check(String label, Runnable test) {
        player.getInventory().clearContent();
        try {
            test.run();
            System.out.println("[SL-QA] PASS " + label);
        } catch (Throwable e) {
            failures++;
            System.err.println("[SL-QA] FAIL " + label + " " + e);
            e.printStackTrace();
        }
    }

    private void verify(boolean result, String message) {
        assertions++;
        if (!result) throw new AssertionError(message);
    }

    private ItemStack hold(ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return stack;
    }

    private static ISlashBladeState state(ItemStack stack) {
        return stack.getCapability(ItemSlashBlade.BLADESTATE).orElseThrow(() -> new AssertionError("not a blade: " + stack));
    }

    private ItemStack blade(String key) {
        return level.registryAccess().registryOrThrow(SlashBladeDefinition.REGISTRY_KEY).get(id(key)).getBlade();
    }

    private void definitions() {
        var all = level.registryAccess().registryOrThrow(SlashBladeDefinition.REGISTRY_KEY);
        var ids = all.keySet().stream().filter(key -> key.getNamespace().equals("silverlighting")).toList();
        verify(ids.size() == 14, "definitions " + ids);
        for (var key : ids) {
            var item = hold(blade(key.getPath()));
            item.inventoryTick(level, player, 0, true);
            verify(item.is(SilverLighting.BLADE.get()), "wrong item " + key);
            verify(state(item).getTranslationKey().equals(key.toLanguageKey("item")), "wrong key " + key);
            verify(state(item).getMaxDamage() > 0 && state(item).getModel().isPresent(), "missing model or durability " + key);
            verify(state(item).getSlashArtsKey().getNamespace().equals("silverlighting"), "missing art " + key);
            var saved = ItemStack.of(item.save(new CompoundTag()));
            verify(saved.getDescriptionId().equals(item.getDescriptionId()), "save " + key);
        }
        var bare = hold(new ItemStack(SilverLighting.BLADE.get()));
        bare.inventoryTick(level, player, 0, true);
        verify(state(bare).isSealed() && !bare.isDamageableItem(), "bare spirit sheath");
        verify(state(blade("animasheath")).isSealed(), "seal");
        verify(!state(blade("puresilver")).isSealed(), "wrong seal");
    }

    private ItemStack silver(int kill) {
        var silver = recipe("slashblade:slashblade_silverbamboo");
        var sword = silver.assemble(grid(silver), level.registryAccess()).copy();
        verify(sword.is(SlashBladeItems.SLASHBLADE_SILVERBAMBOO.get()), "silver craft");
        state(sword).setKillCount(kill);
        state(sword).setRefine(8);
        state(sword).setProudSoulCount(1234);
        return sword;
    }

    private void fracture(ItemStack stack) {
        stack.setDamageValue(stack.getMaxDamage() - 1);
        stack.hurtAndBreak(1, player, ItemSlashBlade.getOnBroken(stack));
    }

    private void breaking() {
        ItemStack first = hold(silver(99));
        fracture(first);
        verify(player.getMainHandItem() == first && state(first).isBroken(), "99 kill should stay broken " + first.getShareTag());
        state(first).setKillCount(100);
        first.inventoryTick(level, player, 0, true);
        fracture(first);
        verify(player.getMainHandItem() == first && state(first).isBroken(), "already broken at 100");
        first.setDamageValue(0);
        verify(!state(first).isBroken(), "repair failed");
        fracture(first);
        verify(player.getMainHandItem().is(SilverLighting.SHEATH.get()), "repair then break");
        ItemStack second = hold(silver(100));
        second.enchant(Enchantments.SHARPNESS, 3);
        fracture(second);
        var result = player.getMainHandItem();
        verify(result.is(SilverLighting.SHEATH.get()), "100 kill first break");
        var saved = ItemStack.of(result.save(new CompoundTag()));
        verify(state(saved).getKillCount() == 100 && state(saved).getRefine() == 8
                && state(saved).getProudSoulCount() == 1234 && saved.getEnchantmentLevel(Enchantments.SHARPNESS) == 3,
                "lost training " + saved.getTag());
        var off = silver(1400);
        player.setItemInHand(InteractionHand.OFF_HAND, off);
        fracture(off);
        verify(player.getOffhandItem().is(SilverLighting.SHEATH.get()) && player.getMainHandItem() == result, "off hand break");
        fracture(hold(blade("silverlighting")));
        verify(player.getMainHandItem().getDescriptionId().equals("item.silverlighting.animasheath"), "return to spirit");
        player.experienceLevel = 15;
        var pure = hold(blade("puresilver"));
        state(pure).setProudSoulCount(2);
        state(pure).setOnClick(true);
        pure.getItem().damageItem(pure, 120, player, ItemSlashBlade.getOnBroken(pure));
        verify(!state(pure).isBroken() && state(pure).getProudSoulCount() == 0
                && pure.getDamageValue() == 119, "soul forge");
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private Recipe<?> network(Recipe<?> original) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            RecipeSerializer codec = original.getSerializer();
            codec.toNetwork(buf, original);
            var result = codec.fromNetwork(original.getId(), buf);
            verify(result != null && !buf.isReadable(), "recipe packet " + original.getId());
            return result;
        } finally { buf.release(); }
    }

    private CraftingRecipe recipe(String key) {
        return (CraftingRecipe) level.getRecipeManager().byKey(new ResourceLocation(key)).orElseThrow();
    }

    private TransientCraftingContainer grid(CraftingRecipe recipe) {
        var grid = new TransientCraftingContainer(player.inventoryMenu, 3, 3);
        var ingredients = recipe.getIngredients();
        for (int i = 0; i < ingredients.size(); i++) {
            var ing = ingredients.get(i);
            if (ing.isEmpty()) continue;
            verify(ing.getItems().length > 0, recipe.getId() + " has empty ingredient " + ing.toJson());
            grid.setItem(i, ing.getItems()[0].copy());
        }
        return grid;
    }

    private void crafting() {
        var all = level.getRecipeManager().getRecipes().stream().filter(r -> r.getId().getNamespace().equals("silverlighting")).toList();
        verify(all.size() == 15, "recipe count " + all.size());
        for (var raw : all) {
            var recipe = (CraftingRecipe) raw;
            var key = recipe.getId().getPath();
            var grid = grid(recipe);
            if (key.equals("forgerheart")) {
                verify(!recipe.matches(grid, level), "blank souls");
                var names = List.of("dress", "hope", "dedication", "spell", "despell", "leafswim", "recrystal", "noutou");
                int n = 0;
                for (var stack : grid.getItems()) if (!stack.is(Items.NETHER_STAR)) {
                    stack.getOrCreateTag().putString("SpecialAttackType", id(names.get(n++)).toString());
                }
                var copy = grid.getItem(8);
                grid.setItem(8, grid.getItem(0).copy());
                verify(!recipe.matches(grid, level), "duplicate SA");
                grid.setItem(8, copy);
            }
            verify(recipe.matches(grid, level), "recipe rejects its example " + key);
            verify(((CraftingRecipe) network(recipe)).matches(grid, level), "network mismatch " + key);
            var result = recipe.assemble(grid, level.registryAccess());
            if (key.equals("forgerheart")) verify(result.is(SilverLighting.HEART.get()), "heart");
            else if (key.equals("forge_diary")) {
                verify("silverlighting:forge_diary".equals(result.getOrCreateTag().getString("patchouli:book")), "book");
            } else {
                String name = key.equals("silverlighting_restore") ? "silverlighting" : key;
                verify(result.getDescriptionId().equals("item.silverlighting." + name), "incorrect result " + name);
            }
            if (recipe.getSerializer() == net.minecraftforge.registries.ForgeRegistries.RECIPE_SERIALIZERS.getValue(id("replace_sheath"))) {
                var rest = recipe.getRemainingItems(grid);
                verify(rest.get(4).is(SilverLighting.SHEATH.get()) && rest.stream().filter(i -> !i.isEmpty()).count() == 1
                        && state(rest.get(4)).getKillCount() == 0, "rodai return " + key);
                state(grid.getItem(6)).setKillCount(199);
                verify(!recipe.matches(grid, level), "spirit requirement " + key);
            }
        }
    }

    private ItemStack sheath(int kills, int souls, int refine, int sharpness) {
        var sheath = new ItemStack(SilverLighting.SHEATH.get());
        state(sheath).setKillCount(kills);
        state(sheath).setProudSoulCount(souls);
        state(sheath).setRefine(refine);
        if (sharpness != 0) sheath.enchant(Enchantments.SHARPNESS, sharpness);
        return sheath;
    }

    private void silverRecipes() {
        for (String material : List.of("wooden", "stone", "iron", "golden", "diamond", "netherite")) {
            var recipe = recipe("slashblade:rodai_" + material);
            var grid = grid(recipe);
            grid.setItem(4, silver(100));
            verify(!recipe.matches(grid, level), "intact silver " + material);
            state(grid.getItem(4)).setBroken(true);
            verify(recipe.matches(grid, level), "original broken silver " + material);
            grid.setItem(4, sheath(99, 10000, 10, 5));
            verify(!recipe.matches(grid, level), "99 accepted for " + material);
            grid.setItem(4, sheath(100, 0, 0, 0));
            verify(recipe.matches(grid, level), "sheath " + material);
            verify(((CraftingRecipe) network(recipe)).matches(grid, level), "network sheath " + material);
            verify(state(recipe.assemble(grid, level.registryAccess())).getKillCount() == 100, "training " + material);
        }
        var bamboo = recipe("slashblade:slashblade_silverbamboo");
        var grid = grid(bamboo);
        verify(bamboo.matches(grid, level), "silver recipe must take bamboo");
        grid.setItem(4, sheath(2000, 10000, 40, 5));
        verify(!bamboo.matches(grid, level), "unrelated recipe broadened");
        var ruby = level.getRecipeManager().byKey(new ResourceLocation("slashblade:ruby")).orElseThrow();
        if (ruby instanceof CraftingRecipe crafting) {
            var rubyGrid = grid(crafting);
            rubyGrid.setItem(4, sheath(0, 0, 0, 0));
            verify(crafting.matches(rubyGrid, level), "ruby requires a broken blade without extra kills");
        }
    }

    private void sjap() {
        var recipe = recipe("slashblade_addon:kirisaya");
        var grid = grid(recipe);
        for (var bad : List.of(sheath(999, 10000, 1, 3), sheath(1000, 9999, 1, 3),
                sheath(1000, 10000, 0, 3), sheath(1000, 10000, 1, 2))) {
            grid.setItem(4, bad);
            verify(!recipe.matches(grid, level), "SJAP missing condition " + bad.getShareTag());
        }
        grid.setItem(4, sheath(1000, 10000, 1, 3));
        verify(recipe.matches(grid, level), "SJAP exact minima");
        verify(((CraftingRecipe) network(recipe)).matches(grid, level), "SJAP packet");
        verify(state(recipe.assemble(grid, level.registryAccess())).getKillCount() == 1000, "SJAP transfer");
    }

    private void smith() {
        for (String path : List.of("nagasada", "silverbamboo_top", "slashblade_from_bamboolight")) {
            var recipe = (SlashBladeSmithingRecipe) level.getRecipeManager().byKey(new ResourceLocation("last_smith", path)).orElseThrow();
            var grid = new SimpleContainer(recipe.getTemplate().getItems()[0].copy(), sheath(127, 25, 1, 0),
                    recipe.getAddition().getItems()[0].copy());
            verify(recipe.matches(grid, level), "smith " + path);
            verify(((SlashBladeSmithingRecipe) network(recipe)).matches(grid, level), "smith packet " + path);
            verify(state(recipe.assemble(grid, level.registryAccess())).getKillCount() == 127, "smith transfer");
        }
    }

    private void combos() {
        var stack = hold(sheath(100, 50, 1, 3));
        var target = new Zombie(EntityType.ZOMBIE, level);
        target.moveTo(8.5, 64, 10, 0, 0);
        target.setNoAi(true);
        level.addFreshEntity(target);
        try {
            for (String path : List.of("combo_a1", "combo_a2", "combo_a3", "combo_a4", "combo_b1", "combo_c", "aerial_rave_a1", "none")) {
                boolean canHit = path.equals("combo_a1") || path.equals("combo_a2");
                state(stack).setComboSeq(new ResourceLocation("slashblade", path));
                state(stack).setLastActionTime(level.getGameTime());
                var slash = AttackManager.doSlash(player, -10, true, false, .44);
                verify((slash != null) == canHit, "slash " + path);
                float health = target.getHealth();
                if (slash != null) {
                    slash.tickCount = 2;
                    slash.tick();
                    slash.discard();
                    verify(target.getHealth() < health, "delayed strike " + path);
                }
                health = target.getHealth();
                AttackManager.doMeleeAttack(player, target, true, true);
                verify((target.getHealth() < health) == canHit, "direct " + path);
                target.setHealth(target.getMaxHealth());
            }
            var trained = hold(sheath(1000, 10000, 2, 5));
            trained.setHoverName(net.minecraft.network.chat.Component.literal("Silver"));
            player.setOnGround(true);
            mods.flammpfeil.slashblade.ability.SuperSlashArts.releaseSSA(player);
            verify(!state(trained).getComboSeq().equals(new ResourceLocation("slashblade:judgement_cut_end")),
                    "named enchanted sheath used super art");
            hold(silver(10));
            var slash = AttackManager.doSlash(player, 0);
            verify(slash != null, "ordinary blade");
            slash.discard();
        } finally { target.discard(); }
    }

    private void hits() {
        var blade = hold(blade("animasheath_phos"));
        var state = state(blade);
        for (int levelRequired : List.of(49, 50)) {
            player.experienceLevel = levelRequired;
            var target = new Zombie(EntityType.ZOMBIE, level);
            target.setNoAi(true);
            target.moveTo(8.5, 64, 10, 0, 0);
            target.setHealth(.005f);
            level.addFreshEntity(target);
            int kills = state.getKillCount();
            int max = state.getMaxDamage();
            try {
                state.setComboSeq(new ResourceLocation("slashblade:combo_a1"));
                state.setLastActionTime(level.getGameTime());
                var slash = AttackManager.doSlash(player, -10, true, false, .44);
                slash.tickCount = 2;
                slash.tick();
                slash.discard();
                verify(!target.isAlive(), "no kill by slash");
                verify(state.getKillCount() == kills + 1, "multiple kill credit");
                verify(state.getMaxDamage() == max + (levelRequired == 50 ? 1 : 0),
                        "Pseudo Form on real slash, got " + state.getMaxDamage());
            } finally { target.discard(); }
        }
        var foreign = hold(silver(20));
        foreign.setDamageValue(foreign.getMaxDamage() - 2);
        foreign.inventoryTick(level, player, 0, true);
        verify(foreign.getTagElement("silverlighting") == null, "ambient voice data on unrelated blade");
    }

    private ItemStack anvil(ItemStack blade, ItemStack material, int cost) {
        var event = new AnvilUpdateEvent(blade, material, null, 0, player);
        MinecraftForge.EVENT_BUS.post(event);
        verify(!event.isCanceled() && event.getCost() == cost, "anvil " + material + " got " + event.getCost());
        return event.getOutput();
    }

    private void anvil() {
        var shard = new ItemStack(SilverLighting.SHARD.get());
        var free = anvil(blade("animasheath"), shard, 30);
        verify(!state(free).isSealed() && state(free).getRefine() == 1, "unseal");
        var more = anvil(free, shard, 2);
        verify(state(more).getRefine() == 2, "refine");
        var rich = anvil(more, new ItemStack(SilverLighting.HEART.get()), 1);
        verify(state(rich).getKillCount() == 100 && state(rich).getRefine() == 7 && state(rich).getProudSoulCount() == 8000, "heart gains");
        var anti = new ItemStack(SilverLighting.ANTI.get());
        state(free).setKillCount(999);
        verify(anvil(free, anti, 0).isEmpty(), "early demon");
        state(free).setKillCount(1000);
        var demon = anvil(free, anti, 30);
        verify(demon.getDescriptionId().endsWith("dokkaebisheath"), "demon");
        var energy = demon.getCapability(ForgeCapabilities.ENERGY).orElseThrow(AssertionError::new);
        verify(!free.getCapability(ForgeCapabilities.ENERGY).isPresent(), "non-demon energy");
        verify(energy.receiveEnergy(2000000, true) == 1000000 && energy.getEnergyStored() == 0, "simulate energy");
        demon.inventoryTick(level, player, 1, false);
        verify(energy.getEnergyStored() == 250, "passive energy");
        energy.receiveEnergy(5000, false);
        var restored = ItemStack.of(demon.save(new CompoundTag()));
        verify(restored.getCapability(ForgeCapabilities.ENERGY).orElseThrow(AssertionError::new).getEnergyStored() == 5250, "energy save");
    }

    private void endTick() {
        MinecraftForge.EVENT_BUS.post(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player));
    }

    private void sleep() {
        player.experienceLevel = 100;
        var raw = hold(sheath(100, 0, 0, 0));
        var forge = new AnvilUpdateEvent(raw, new ItemStack(SlashBladeItems.PROUDSOUL_INGOT.get(), 2), null, 0, player);
        MinecraftForge.EVENT_BUS.post(forge);
        var refined = hold(forge.getOutput());
        verify(!refined.isEmpty() && state(refined).getRefine() == 2, "native sheath refine");
        endTick();
        int count = player.getInventory().countItem(SilverLighting.SHARD.get());
        verify(count == 0, "awake reward");
        var origin = player.position();
        try {
            for (int i = 1; i <= 3; i++) {
                player.startSleeping(player.blockPosition());
                endTick();
                endTick();
                verify(player.getInventory().countItem(SilverLighting.SHARD.get()) == Math.min(i, 2), "sleep reward " + i);
                verify(state(refined).getRefine() == Math.max(2 - i, 0), "sleep payment " + i);
                player.stopSleeping();
                endTick();
            }
            var spirit = hold(blade("animasheath"));
            state(spirit).setRefine(1);
            player.startSleeping(player.blockPosition());
            endTick();
            verify(player.getInventory().countItem(SilverLighting.SHARD.get()) == 3 && state(spirit).getRefine() == 0,
                    "spirit sleep");
        } finally {
            if (player.isSleeping()) player.stopSleeping();
            player.moveTo(origin.x, origin.y, origin.z, 0, 0);
            endTick();
        }
    }

    private void stand() {
        var stand = BladeStandEntity.createInstanceFromPos(level, player.blockPosition().south(),
                net.minecraft.core.Direction.NORTH, SlashBladeItems.BLADESTAND_V.get());
        level.addFreshEntity(stand);
        var source = player.damageSources().playerAttack(player);
        try {
            var sphere = hold(new ItemStack(SlashBladeItems.PROUDSOUL_INGOT.get()));
            sphere.enchant(Enchantments.SHARPNESS, 1);
            var silver = blade("silverlighting");
            net.minecraft.world.item.enchantment.EnchantmentHelper.setEnchantments(
                    java.util.Map.of(Enchantments.SHARPNESS, 5), silver);
            stand.setItem(silver, false);
            verify(stand.hurt(source, 1) && sphere.isEmpty(), "copy dedication");
            var orbs = level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(4),
                    e -> e.getItem().is(SlashBladeItems.PROUDSOUL_SPHERE.get()) && e.getItem().hasTag()
                    && id("dedication").toString().equals(e.getItem().getTag().getString("SpecialAttackType")));
            verify(copiedArt.is(SlashBladeItems.PROUDSOUL_SPHERE.get()) &&
                    id("dedication").toString().equals(copiedArt.getOrCreateTag().getString("SpecialAttackType")),
                    "usable dedication sphere " + copiedArt + copiedArt.getTag());
            orbs.forEach(Entity::discard);

            var sick = blade("animasheath_gold");
            state(sick).addSpecialEffect(id("spell_weak"));
            stand.setItem(sick, false);
            var off = new ItemStack(Items.BOOK);
            off.enchant(Enchantments.SHARPNESS, 5);
            player.setItemInHand(InteractionHand.OFF_HAND, off);
            var crystal = hold(new ItemStack(SlashBladeItems.PROUDSOUL_CRYSTAL.get()));
            player.experienceLevel = 29;
            var invalid = new SlashBladeEvent.BladeStandAttackEvent(stand.getItem(), state(stand.getItem()), stand, source);
            MinecraftForge.EVENT_BUS.post(invalid);
            verify(!off.isEmpty() && !crystal.isEmpty() && state(stand.getItem()).hasSpecialEffect(id("spell_weak")),
                    "weakness copied under 30");
            player.experienceLevel = 30;
            stand.hurt(source, 1);
            verify(off.isEmpty() && crystal.isEmpty() && player.experienceLevel == 0
                    && !state(stand.getItem()).hasSpecialEffect(id("spell_weak")), "cure costs");
            verify(stand.getItem().getOrCreateTagElement("silverlighting").getInt("gift") == 10, "cure gift");

            var drops = level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(4),
                    e -> e.getItem().is(SlashBladeItems.PROUDSOUL_CRYSTAL.get()) && e.getItem().hasTag()
                    && id("spell_weak").toString().equals(e.getItem().getTag().getString("SpecialEffectType")));
            verify(copiedEffect.is(SlashBladeItems.PROUDSOUL_CRYSTAL.get()) &&
                    id("spell_weak").toString().equals(copiedEffect.getOrCreateTag().getString("SpecialEffectType")),
                    "usable Spellblight crystal");
            var anti = hold(anvil(copiedEffect, new ItemStack(SilverLighting.HEART.get()), 1));
            drops.forEach(Entity::discard);
            verify(anti.is(SilverLighting.ANTI.get()), "inverse soul");
            var spirit = blade("animasheath");
            state(spirit).setKillCount(99);
            state(spirit).setProudSoulCount(8000);
            state(spirit).setRefine(5);
            state(spirit).addSpecialEffect(id("blooded"));
            stand.setItem(spirit, false);
            stand.hurt(source, 1);
            verify(!anti.isEmpty() && state(stand.getItem()).getProudSoulCount() == 8000
                    && state(stand.getItem()).getRefine() == 5, "partial inverse payment");
            state(stand.getItem()).setKillCount(100);
            stand.hurt(source, 1);
            var fragile = stand.getItem().copy();
            var state = state(fragile);
            verify(anti.isEmpty() && state.isSealed() && state.getSpecialEffects().isEmpty() && fragile.isDamageableItem(),
                    "extract and seal " + fragile.getTag());
            verify(state.getProudSoulCount() == 0 && state.getKillCount() == 0 && state.getRefine() == 0, "inverse cost");
            var restored = anvil(fragile, new ItemStack(SilverLighting.SHARD.get()), 30);
            verify(!restored.isDamageableItem() && !state(restored).isSealed(), "restore original unbreakable");
            hold(fragile);
            fracture(fragile);
            verify(fragile.isEmpty(), "fragile blade must disappear");
        } finally {
            stand.discard();
        }
    }

    private void guardAndIai() {
        var demon = blade("dokkaebisheath");
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.IRON_PICKAXE));
        cast(demon);
        player.getInventory().setItem(1, demon);
        var spirit = blade("animasheath");
        state(spirit).setRefine(1);
        player.getInventory().setItem(2, spirit);
        player.getInventory().selected = 0;
        hold(silver(0));
        var zombie = new Zombie(EntityType.ZOMBIE, level);
        zombie.moveTo(8.5, 64, 6, 0, 0);
        zombie.setNoAi(true);
        level.addFreshEntity(zombie);
        try {
            var source = player.damageSources().mobAttack(zombie);
            MinecraftForge.EVENT_BUS.post(new LivingAttackEvent(player, source, 5));
            verify(demon.getDamageValue() == 0, "back guard");
            zombie.moveTo(8.5, 64, 10, 0, 0);
            verify(MinecraftForge.EVENT_BUS.post(new LivingAttackEvent(player, source, 5)), "front guard");
            verify(demon.getDamageValue() == 100 && state(spirit).getRefine() == 1, "guard cost");
            var energy = demon.getCapability(ForgeCapabilities.ENERGY).orElseThrow(AssertionError::new);
            energy.receiveEnergy(1000000, false);
            endTick();
            verify(energy.getEnergyStored() == 1000000, "iai before switch");
            player.getInventory().selected = 3;
            hold(sheath(100, 0, 0, 0));
            endTick();
            verify(energy.getEnergyStored() == 1000000, "iai with empty sheath");
            player.getInventory().selected = 0;
            endTick();
            verify(energy.getEnergyStored() == 0 && zombie.getHealth() < zombie.getMaxHealth(), "iai strike");
            var health = zombie.getHealth();
            endTick();
            verify(zombie.getHealth() == health, "duplicate iai");
        } finally {
            zombie.discard();
            player.getInventory().selected = 0;
        }
    }

    private void cast(ItemStack stack) {
        hold(stack);
        stack.releaseUsing(level, player, stack.getUseDuration() - 40);
    }

    private void respawn() {
        var carried = blade("animasheath_edge");
        state(carried).setKillCount(1777);
        var drops = new java.util.ArrayList<ItemEntity>();
        drops.add(new ItemEntity(level, 0, 64, 0, carried));
        drops.add(new ItemEntity(level, 0, 64, 0, new ItemStack(Items.BOOK)));
        var ordinary = silver(123);
        drops.add(new ItemEntity(level, 0, 64, 0, ordinary));
        MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.entity.living.LivingDropsEvent(
                player, player.damageSources().generic(), drops, 0, false));
        verify(drops.size() == 2 && drops.get(1).getItem() == ordinary, "unrelated death drops changed");
        var next = new FakePlayer(level, player.getGameProfile());
        next.moveTo(9, 64, 9, 0, 0);
        var clone = new net.minecraftforge.event.entity.player.PlayerEvent.Clone(next, player, true);
        io.github.abasbdjasdl.silverlighting.BladeVoices.clone(clone);
        var respawn = new net.minecraftforge.event.entity.player.PlayerEvent.PlayerRespawnEvent(next, false);
        io.github.abasbdjasdl.silverlighting.BladeVoices.respawn(respawn);
        io.github.abasbdjasdl.silverlighting.BladeVoices.respawn(respawn);
        var returned = level.getEntitiesOfClass(ItemEntity.class, next.getBoundingBox().inflate(2),
                drop -> drop.getItem().getDescriptionId().equals(carried.getDescriptionId()));
        try {
            verify(returned.size() == 1 && state(returned.get(0).getItem()).getKillCount() == 1777,
                    "lost or duplicated blade on respawn");
        } finally { returned.forEach(Entity::discard); }
    }

    private void transitions() {
        var dress = blade("animasheath");
        var original = state(dress).getModel();
        var sample = blade("animasheath_drape");
        player.setItemInHand(InteractionHand.OFF_HAND, sample);
        cast(dress);
        verify(state(dress).getModel().equals(state(sample).getModel()), "disguise with offhand");
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        cast(dress);
        verify(state(dress).getModel().equals(original), "disguise reset");

        cast(blade("silverlighting"));
        verify(player.getMainHandItem().getDescriptionId().equals("item.silverlighting.animasheath"),
                "Dedication must sacrifice the bamboo blade");

        var pure = hold(blade("puresilver"));
        var state = state(pure);
        state.setKillCount(1000);
        state.setProudSoulCount(300);
        pure.setHoverName(net.minecraft.network.chat.Component.literal("Hope"));
        player.setOnGround(true);
        mods.flammpfeil.slashblade.ability.SuperSlashArts.releaseSSA(player);
        verify(id("dedication").equals(state.getSlashArtsKey()), "Hope to Dedication");
        state.setComboSeq(new ResourceLocation("slashblade:none"));
        state.setDamage(30);
        cast(pure);
        verify(!state.isBroken() && state.getDamage() == 119 && state.getProudSoulCount() == 240,
                "Dedication last durability and souls");
        state.setComboSeq(new ResourceLocation("slashblade:none"));
        state.setDamage(0);
        mods.flammpfeil.slashblade.ability.SuperSlashArts.releaseSSA(player);
        verify(id("hope").equals(state.getSlashArtsKey()), "Dedication to Hope");

        var phos = blade("animasheath_phos");
        state(phos).setMaxDamage(16);
        cast(phos);
        verify(state(phos).getMaxDamage() == 16, "Recrystallize granted indestructibility");
        var spite = blade("animasheath_spite");
        state(spite).setProudSoulCount(10);
        cast(spite);
        verify(state(spite).getProudSoulCount() == 0, "Shatter cost");
        var edge = blade("animasheath_edge");
        cast(edge);
        verify(id("murderous").equals(state(edge).getComboSeq()) && !player.isSpectator(), "Killing Intent");
    }

    private void spells() {
        var gleam = blade("animasheath_gleam");
        var state = state(gleam);
        state.setProudSoulCount(300);
        player.experienceLevel = 3;
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.IRON_CHESTPLATE));
        player.setShiftKeyDown(true);
        try {
            cast(gleam);
            verify(state.getProudSoulCount() == 0 && player.experienceLevel == 0, "gift price");
            verify(!gleam.isEnchanted() && player.getOffhandItem().getEnchantmentLevel(Enchantments.THORNS) == 1,
                    "gift transfer");
            verify(gleam.getOrCreateTagElement("silverlighting").getInt("gift") == 2, "gift count");
        } finally { player.setShiftKeyDown(false); }
        state.setComboSeq(new ResourceLocation("slashblade:none"));
        state.setProudSoulCount(50);
        player.experienceLevel = 50;
        cast(gleam);
        verify(gleam.isEnchanted() && state.getProudSoulCount() == 0 && player.experienceLevel < 50,
                "recover after giving last enchantment");
        state.setComboSeq(new ResourceLocation("slashblade:none"));
        state.setSlashArtsKey(id("despell"));
        state.setProudSoulCount(199);
        cast(gleam);
        verify(gleam.isEnchanted() && state.getProudSoulCount() == 199, "partial dispel payment");
        state.setComboSeq(new ResourceLocation("slashblade:none"));
        state.setProudSoulCount(200);
        cast(gleam);
        verify(!gleam.isEnchanted() && state.getProudSoulCount() == 0, "dispel");
    }

    private void arts() {
        var demon = blade("dokkaebisheath");
        var tool = new ItemStack(Items.IRON_PICKAXE);
        tool.setDamageValue(45);
        player.setItemInHand(InteractionHand.OFF_HAND, tool);
        cast(demon);
        verify(tool.isEmpty() && demon.getMaxDamage() == 250 && demon.getDamageValue() == 45, "demon swallow");
        var leaf = blade("animasheath_drape");
        state(leaf).setProudSoulCount(200);
        cast(leaf);
        verify(state(leaf).getProudSoulCount() == 0, "leaf charge");
        var phos = blade("animasheath_phos");
        cast(phos);
        verify(phos.getMaxDamage() == 74 && player.getAbsorptionAmount() >= 4, "crystal drive");
        var pure = blade("puresilver");
        state(pure).setProudSoulCount(50);
        cast(pure);
        verify(pure.isEmpty(), "hope did not place");
        var stands = level.getEntitiesOfClass(BladeStandEntity.class, player.getBoundingBox().inflate(3));
        verify(stands.size() == 1, "hope count");
        var stand = stands.get(0);
        verify(stand.getBoundingBox().getYsize() > 1.9 && Math.abs(stand.getX() - player.getX()) < .001,
                "hope pose");
        var saved = stand.saveWithoutId(new CompoundTag());
        var restored = (BladeStandEntity) stand.getType().create(level);
        restored.load(saved);
        verify(stand.position().distanceTo(restored.position()) < .001
                && state(restored.getItem()).getProudSoulCount() == 50, "hope save and load");
        var other = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SilverOther"));
        stand.interact(other, InteractionHand.MAIN_HAND);
        verify(!stand.isRemoved() && other.getMainHandItem().isEmpty(), "hope ownership");
        var displayed = stand.getItem();
        stand.tickCount = 5;
        stand.tick();
        verify(stand.getItem() == displayed, "hope replaced the framed blade during rain");
        verify(state(stand.getItem()).getProudSoulCount() == 45, "hope cost");
        restored.load(stand.saveWithoutId(new CompoundTag()));
        verify(state(restored.getItem()).getProudSoulCount() == 45, "hope saved cost");
        stand.interact(player, InteractionHand.MAIN_HAND);
        verify(player.getMainHandItem().getDescriptionId().equals("item.silverlighting.puresilver")
                && !player.getMainHandItem().isFramed(), "hope returned to hand");
        verify(state(player.getMainHandItem()).getProudSoulCount() == 45, "hope returned cost");
        stand.interact(player, InteractionHand.MAIN_HAND);
        verify(stand.isRemoved() && player.getInventory().countItem(SilverLighting.BLADE.get()) == 1, "hope duplicate");
    }
}

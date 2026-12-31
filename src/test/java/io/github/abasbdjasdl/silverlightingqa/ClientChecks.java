package io.github.abasbdjasdl.silverlightingqa;

import io.github.abasbdjasdl.silverlighting.SilverLighting;
import mods.flammpfeil.slashblade.client.renderer.CarryType;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.registry.slashblade.SlashBladeDefinition;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.ModList;
import vazkii.patchouli.api.PatchouliAPI;
import vazkii.patchouli.client.book.gui.GuiBookEntry;
import vazkii.patchouli.common.book.BookRegistry;

import java.util.ArrayList;
import java.util.List;

import static io.github.abasbdjasdl.silverlighting.SilverLighting.id;

@Mod.EventBusSubscriber(modid = "silverlighting_qa", value = Dist.CLIENT)
public final class ClientChecks {
    private static final ResourceLocation BOOK = id("forge_diary");
    private static final List<ItemStack> STACKS = new ArrayList<>();
    private static final List<Runnable> PAGES = new ArrayList<>();
    private static Class<?> lastScreen;
    private static int frame;
    private static int page;
    private static boolean finished;
    private static boolean hidden;
    private static final int[] SLOTS = {-1, 0, 4, 5, 6, 7, 8};
    private static int keyStep;
    private static int jeiFrame;
    private static long nextInput;

    private static void swapHands(Minecraft mc) {
        mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(
                net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,
                net.minecraft.core.BlockPos.ZERO, net.minecraft.core.Direction.DOWN));
    }

    private static ItemStack held(Minecraft mc) {
        return SLOTS[keyStep / 4] < 0 ? mc.player.getOffhandItem() : mc.player.getMainHandItem();
    }

    private static void pressBoost(Minecraft mc) {
        var mapping = java.util.Arrays.stream(mc.options.keyMappings)
                .filter(k -> k.getName().equals("key.silverlighting.specialboost")).findFirst().orElseThrow();
        System.out.println("[SL-CLIENT] press " + mapping.getKey() + " on " + held(mc).getDescriptionId()
                + (SLOTS[keyStep / 4] < 0 ? " offhand" : ""));
        KeyMapping.click(mapping.getKey());
    }

    private static void checkBoost(Minecraft mc, int expect) {
        var blade = held(mc);
        var tag = blade.getTagElement("silverlighting");
        int boost = tag == null ? 0 : tag.getInt("boost");
        System.out.println("[SL-CLIENT] boost=" + boost + " expected=" + expect);
        if (boost != expect) throw new AssertionError("failed to sync " + blade.getDescriptionId());
        String id = switch (SLOTS[keyStep / 4]) {
            case -1, 0 -> "pureclear";
            case 4 -> "spelling";
            case 5 -> "sound";
            case 6 -> "pressure";
            case 7 -> "break";
            case 8 -> "shardstorm";
            default -> throw new AssertionError("unexpected slot");
        };
        String expected = Component.translatable("boost.silverlighting." + id).getString() + " "
                + Component.translatable(expect == 1 ? "options.on" : "options.off").getString();
        var lines = blade.getTooltipLines(mc.player, net.minecraft.world.item.TooltipFlag.Default.NORMAL);
        if (lines.stream().noneMatch(line -> expected.equals(line.getString()))) {
            throw new AssertionError("missing unprefixed boost " + expected + " in " + lines);
        }
        System.out.println("[SL-CLIENT] label " + expected);
        if (expect == 1 && blade.getDescriptionId().endsWith("_phos") && blade.getMaxDamage() != 72) {
            throw new AssertionError("Shardstorm cost");
        }
    }

    // Delay between requests by server ticks, independent of the GPU or foreground window.
    private static boolean checkKeys(Minecraft mc) {
        long now = mc.level.getGameTime();
        if (now < nextInput) return false;
        if (keyStep >= SLOTS.length * 4) return true;
        int slot = SLOTS[keyStep / 4];
        switch (keyStep % 4) {
            case 0 -> {
                if (slot < 0) swapHands(mc);
                else mc.player.getInventory().selected = slot;
            }
            case 1 -> {
                if (slot < 0) mc.options.keyShift.setDown(true);
                pressBoost(mc);
            }
            case 2 -> {
                checkBoost(mc, 1);
                pressBoost(mc);
            }
            case 3 -> {
                checkBoost(mc, 0);
                if (slot < 0) {
                    mc.options.keyShift.setDown(false);
                    swapHands(mc);
                }
            }
        }
        keyStep++;
        nextInput = now + 9;
        return false;
    }

    private static void checkIcons(ItemStack stack, WavefrontObject model) {
        boolean empty = stack.is(SilverLighting.SHEATH.get());
        var parts = empty || !stack.isDamageableItem() ? List.of("item_blade")
                : List.of("item_blade", "item_damaged", "item_bladens");
        for (String part : parts) {
            String label = stack.getDescriptionId() + "/" + part;
            var group = model.groupObjects.stream().filter(g -> part.equals(g.name)).findFirst()
                    .orElseThrow(() -> new AssertionError("Missing icon " + label));
            int corners = 0;
            boolean foreground = false;
            boolean curved = false;
            for (var face : group.faces) for (var v : face.vertices) {
                // Resharped draws a fixed durability diamond behind the foreground mesh.
                if (!empty && v.z <= 4.01f) {
                    if (Math.abs(v.x - 70.71f) < .01f && Math.abs(v.y) < .01f) corners |= 1;
                    if (Math.abs(v.x + 70.71f) < .01f && Math.abs(v.y) < .01f) corners |= 2;
                    if (Math.abs(v.y - 70.71f) < .01f && Math.abs(v.x) < .01f) corners |= 4;
                    if (Math.abs(v.y + 70.71f) < .01f && Math.abs(v.x) < .01f) corners |= 8;
                    continue;
                }
                if (v.z <= 5.1f || Math.max(Math.abs(v.x), Math.abs(v.y)) > 68) {
                    throw new AssertionError("Icon intersects the rim or adjacent slot " + label);
                }
                foreground = true;
                // The empty sheath bows toward the bottom right, away from the upper left grip.
                if (Math.abs(v.x + v.y) < 20 && v.x - v.y > 24) curved = true;
            }
            if (!foreground || (empty ? !curved : corners != 15)) throw new AssertionError("Misaligned icon " + label);
        }
    }

    private ClientChecks() {}

    private static void capture(Minecraft client, String name) {
        Screenshot.grab(client.gameDirectory, name + ".png", client.getMainRenderTarget(), component -> {});
    }

    @SubscribeEvent
    public static void inspect(TickEvent.RenderTickEvent event) {
        if (!Boolean.getBoolean("silverlighting.qa.client") || event.phase != TickEvent.Phase.END || finished) return;
        var mc = Minecraft.getInstance();
        if (Boolean.getBoolean("silverlighting.qa.hidden") && !hidden) {
            org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());
            hidden = true;
        }
        if (mc.getOverlay() != null) return;
        if (mc.level == null || mc.player == null) {
            if (mc.screen != null && lastScreen != mc.screen.getClass()) {
                lastScreen = mc.screen.getClass();
                System.out.println("[SL-CLIENT] connecting " + lastScreen.getSimpleName() + " " + mc.screen.getTitle().getString());
                if (mc.screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen) {
                    capture(mc, "disconnected");
                    System.err.println("[SL-CLIENT] FAIL disconnected");
                    finished = true;
                    mc.stop();
                }
            }
            return;
        }
        if (frame == 0 && keyStep == 0 && jeiFrame == 0) {
            if (mc.screen != null) return;
            mc.player.getInventory().selected = 0;
            if (!mc.player.getMainHandItem().getDescriptionId().equals("item.silverlighting.puresilver")) return;
        }
        mc.getToasts().clear();
        if (frame < 195) mc.gui.getChat().clearMessages(false);
        try {
            if (jeiFrame < 12 && ModList.get().isLoaded("jei")) {
                if (++jeiFrame == 1) {
                    mc.setScreen(new InventoryScreen(mc.player));
                    JeiChecks.inspect(mc);
                }
                if (jeiFrame == 12) {
                    capture(mc, "jei");
                    mc.setScreen(null);
                    nextInput = mc.level.getGameTime() + 15;
                }
                return;
            }
            if (!checkKeys(mc)) return;
            frame++;
            switch (frame) {
                case 1 -> mc.player.getInventory().selected = 0;
                case 29 -> mc.options.fov().set(45);
                case 30 -> {
                    var registry = mc.level.registryAccess().registryOrThrow(SlashBladeDefinition.REGISTRY_KEY);
                    STACKS.add(new ItemStack(SilverLighting.SHEATH.get()));
                    registry.keySet().stream().filter(k -> k.getNamespace().equals("silverlighting")).sorted()
                            .forEach(k -> STACKS.add(registry.get(k).getBlade()));
                    if (STACKS.size() != 15) throw new AssertionError("blade count " + STACKS.size());
                    for (var stack : STACKS) {
                        var state = stack.getCapability(ItemSlashBlade.BLADESTATE).orElseThrow(AssertionError::new);
                        var model = new WavefrontObject(state.getModel().orElseThrow());
                        if (model.groupObjects.stream().noneMatch(g -> "blade".equals(g.name) && !g.faces.isEmpty())
                                || mc.getResourceManager().getResource(state.getTexture().orElseThrow()).isEmpty()) {
                            throw new AssertionError("Missing blade mesh or texture " + stack.getDescriptionId());
                        }
                        checkIcons(stack, model);
                        System.out.println("[SL-CLIENT] blade " + stack.getHoverName().getString() + " " + model.groupObjects.size());
                    }
                    STACKS.add(new ItemStack(SilverLighting.SHARD.get()));
                    STACKS.add(new ItemStack(SilverLighting.HEART.get()));
                    STACKS.add(new ItemStack(SilverLighting.ANTI.get()));
                    STACKS.add(PatchouliAPI.get().getBookStack(BOOK));
                    for (var stack : STACKS) {
                        var lines = stack.getTooltipLines(mc.player, net.minecraft.world.item.TooltipFlag.Default.NORMAL);
                        if ((stack.is(SilverLighting.SHARD.get()) || stack.is(SilverLighting.HEART.get()))
                                && lines.size() > 1) throw new AssertionError("unexpected material tooltip " + lines);
                        if (lines.stream().anyMatch(c -> c.getString().contains("增幅 · ") || c.getString().contains("Boost · "))) {
                            throw new AssertionError("unexpected boost prefix");
                        }
                    }
                    mc.setScreen(new Gallery());
                }
                case 40 -> capture(mc, "items");
                case 45 -> {
                    capture(mc, "tooltips");
                    mc.setScreen(null);
                    mc.player.getInventory().selected = 0;
                    mc.player.getInventory().setItem(0, STACKS.get(0).copy());
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                }
                case 85 -> {
                    capture(mc, "sheath");
                    mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                }
                case 110 -> {
                    capture(mc, "sheath-front");
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                }
                case 135 -> {
                    capture(mc, "sheath-hand");
                    mc.options.fov().set(55);
                    mc.player.setXRot(86);
                }
                case 155 -> {
                    capture(mc, "sheath-top");
                    mc.player.setXRot(0);
                    mc.player.getInventory().selected = 2;
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    mc.options.fov().set(60);
                    mc.options.hideGui = true;
                    var sheath = mc.player.getInventory().getItem(1);
                    if (sheath.getCapability(ItemSlashBlade.BLADESTATE).orElseThrow(AssertionError::new)
                            .getCarryType() != CarryType.NINJA) throw new AssertionError("sheath carry type");
                    mc.player.getInventory().setItem(0, sheath.copy());
                }
                case 175 -> {
                    capture(mc, "back");
                    mc.player.getInventory().setItem(0, STACKS.get(14).copy());
                }
                case 195 -> {
                    capture(mc, "back-blade");
                    mc.player.getInventory().selected = 3;
                    mc.player.setXRot(12);
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                }
                case 215 -> capture(mc, "hope");
                case 235 -> {
                    capture(mc, "rain");
                    String expected = System.getProperty("silverlighting.qa.voices");
                    if (expected != null) {
                        boolean spoken = mc.player.getPersistentData().contains("silverlighting:next_voice");
                        if (spoken != Boolean.parseBoolean(expected)) throw new AssertionError("Dialogue state " + spoken);
                        System.out.println("[SL-CLIENT] dialogue=" + spoken);
                    }
                    mc.options.hideGui = false;
                    mc.player.setYRot(180);
                    mc.player.setXRot(0);
                    mc.player.getInventory().selected = 2;
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    mc.options.fov().set(70);
                    var book = BookRegistry.INSTANCE.books.get(BOOK);
                    if (book == null) throw new AssertionError("No book");
                    var contents = book.getContents();
                    if (contents.isErrored()) throw contents.getException();
                    System.out.println("[SL-CLIENT] categories " + contents.categories.size() + " entries " + contents.entries.size());
                    if (contents.categories.size() != 5 || contents.entries.size() != 36) throw new AssertionError("Book count");
                    var images = mc.getResourceManager().listResources("textures/diary",
                            key -> key.getNamespace().equals("silverlighting") && key.getPath().endsWith(".jpg"));
                    if (images.size() != 59) throw new AssertionError("Diary image count " + images.size());
                    for (var image : images.keySet()) {
                        if (mc.getTextureManager().getTexture(image) == MissingTextureAtlasSprite.getTexture()) {
                            throw new AssertionError("Missing diary image " + image);
                        }
                    }
                    System.out.println("[SL-CLIENT] loaded diary images=" + images.size());
                    for (var entry : contents.entries.values()) {
                        for (int i = 0; i < entry.getPages().size(); i += 2) {
                            int index = i;
                            PAGES.add(() -> {
                                mc.setScreen(new GuiBookEntry(book, entry, index));
                                System.out.println("[SL-CLIENT] book " + entry.getId() + " page " + index);
                            });
                        }
                    }
                    PatchouliAPI.get().openBookGUI(BOOK);
                }
                case 255 -> {
                    capture(mc, "book");
                    PatchouliAPI.get().openBookEntry(BOOK, id("category_1/entry_5"), 0);
                }
                case 275 -> {
                    capture(mc, "book-start");
                    PatchouliAPI.get().openBookEntry(BOOK, id("category_1/entry_6"), 2);
                }
                case 295 -> {
                    capture(mc, "book-recipe");
                    PatchouliAPI.get().openBookEntry(BOOK, id("category_3/entry_1"), 0);
                }
                case 315 -> capture(mc, "book-image");
                default -> {
                    if (frame <= 315 || frame % 2 != 0) return;
                    if (page < PAGES.size()) PAGES.get(page++).run();
                    else {
                        System.out.println("[SL-CLIENT] PASS spreads=" + page);
                        finished = true;
                        mc.stop();
                    }
                }
            }
        } catch (Throwable e) {
            finished = true;
            System.err.println("[SL-CLIENT] FAIL frame " + frame + " " + e);
            e.printStackTrace();
            mc.stop();
        }
    }

    private static final class Gallery extends Screen {
        Gallery() { super(Component.literal("SilverLighting")); }

        @Override public void render(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
            gfx.fillGradient(0, 0, width, height, 0xff333743, 0xff171b24);
            if (frame >= 41) {
                gfx.renderTooltip(font, STACKS.get(16), width / 7, height / 3);
                gfx.renderTooltip(font, STACKS.get(15), width / 7, height / 3 + 36);
                gfx.renderTooltip(font, STACKS.get(0), width / 7, height / 3 + 72);
                gfx.renderTooltip(font, STACKS.get(13), width / 2, height / 3);
                return;
            }
            int cell = Math.min(width / 5, (height - 20) / 4);
            float scale = (cell - 36) / 16f;
            for (int i = 0; i < STACKS.size(); i++) {
                int x = width / 2 + (i % 5 - 2) * cell;
                int y = height / 2 + (i / 5 - 2) * cell + 10;
                var item = STACKS.get(i);
                gfx.fill(x - cell / 2 + 3, y - 8, x + cell / 2 - 3, y + cell - 14, 0x18ffffff);
                gfx.pose().pushPose();
                gfx.pose().translate(x - 8 * scale, y, 0);
                gfx.pose().scale(scale, scale, 1);
                gfx.renderItem(item, 0, 0);
                gfx.pose().popPose();
                gfx.drawCenteredString(font, item.getHoverName(), x, y + cell - 30, 0xfff7e2);
            }
        }
    }
}

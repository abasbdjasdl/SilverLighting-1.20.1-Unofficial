package io.github.abasbdjasdl.silverlighting;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import mods.flammpfeil.slashblade.client.ClientHandler;
import mods.flammpfeil.slashblade.client.renderer.entity.DriveRenderer;
import mods.flammpfeil.slashblade.client.renderer.entity.SummonedSwordRenderer;
import mods.flammpfeil.slashblade.client.renderer.model.BladeModelManager;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import mods.flammpfeil.slashblade.client.renderer.util.BladeRenderState;
import mods.flammpfeil.slashblade.init.DefaultResources;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Pattern;

@Mod.EventBusSubscriber(modid = SilverLighting.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientEvents {
    private static final KeyMapping BOOST = new KeyMapping("key.silverlighting.specialboost", GLFW.GLFW_KEY_KP_ADD,
            "key.categories.silverlighting");
    private static final Map<String, String> LEGACY_LINES = new HashMap<>();
    private static final Pattern VOICE_KEY = Pattern.compile("(silverlighting\\.voice\\.[a-z]+\\.)(.+)(\\.\\d+)");

    private ClientEvents() {}

    @SubscribeEvent
    public static void models(ModelEvent.ModifyBakingResult event) {
        ClientHandler.bakeBlade(SilverLighting.SHEATH.get(), event);
        ClientHandler.bakeBlade(SilverLighting.BLADE.get(), event);
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Techniques.CRYSTAL.get(), DriveRenderer::new);
        event.registerEntityRenderer(Techniques.RAIN.get(), SummonedSwordRenderer::new);
        event.registerEntityRenderer(Techniques.HOPE.get(), HopeRenderer::new);
    }

    /** A bare, upright blade with its tip above the floor. Learn bounds again on model reload. */
    private static final class HopeRenderer extends EntityRenderer<Techniques.HopeStand> {
        private final Map<WavefrontObject, Map<String, AABB>> bounds = new WeakHashMap<>();

        HopeRenderer(EntityRendererProvider.Context context) {
            super(context);
        }

        private static AABB measure(WavefrontObject model, String part) {
            double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX;
            double maxX = Double.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
            for (var group : model.groupObjects) {
                if (!part.equals(group.name) && !(part + "_luminous").equals(group.name)) continue;
                for (var face : group.faces) for (var v : face.vertices) {
                    minX = Math.min(minX, v.x);
                    minY = Math.min(minY, v.y);
                    minZ = Math.min(minZ, v.z);
                    maxX = Math.max(maxX, v.x);
                    maxY = Math.max(maxY, v.y);
                    maxZ = Math.max(maxZ, v.z);
                }
            }
            return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        }

        @Override public ResourceLocation getTextureLocation(Techniques.HopeStand stand) {
            var state = Blades.state(stand.getItem());
            return state == null ? DefaultResources.resourceDefaultTexture
                    : state.getTexture().orElse(DefaultResources.resourceDefaultTexture);
        }

        @Override public void render(Techniques.HopeStand stand, float yaw, float partial, PoseStack pose,
                                     MultiBufferSource buffers, int light) {
            var blade = stand.getItem();
            var state = Blades.state(blade);
            if (state == null) return;
            var model = BladeModelManager.getInstance().getModel(state.getModel().orElse(DefaultResources.resourceDefaultModel));
            var texture = getTextureLocation(stand);
            String part = state.isBroken() ? "blade_damaged" : "blade";
            var box = bounds.computeIfAbsent(model, key -> new HashMap<>()).computeIfAbsent(part, p -> measure(model, p));
            if (!Double.isFinite(box.minX) || box.getXsize() < 1) return;
            float scale = (float) (1.8 / box.getXsize());
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
            pose.translate(0, .12, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(90));
            pose.scale(scale, scale, scale);
            pose.translate(-box.minX, -box.getCenter().y, -box.getCenter().z);
            BladeRenderState.renderOverrided(blade, model, part, texture, pose, buffers, light);
            BladeRenderState.renderOverridedLuminous(blade, model, part + "_luminous", texture, pose, buffers, light);
            pose.popPose();
        }
    }

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent event) {
        event.register(BOOST);
        MinecraftForge.EVENT_BUS.addListener(ClientEvents::input);
        MinecraftForge.EVENT_BUS.addListener(ClientEvents::tooltip);
    }

    // 1.20 reads JSON translations only. Read the enabled 1.12 packs without importing their other keys.
    @SubscribeEvent
    public static void voices(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> {
            LEGACY_LINES.clear();
            String locale = Minecraft.getInstance().getLanguageManager().getSelected();
            var path = SilverLighting.id("lang/" + locale + ".lang");
            for (var resource : manager.getResourceStack(path)) {
                try (var reader = resource.openAsReader()) {
                    for (String line; (line = reader.readLine()) != null;) {
                        int split = line.indexOf('=');
                        if (split < 1) continue;
                        var key = VOICE_KEY.matcher(line.substring(0, split).replace("\uFEFF", "").strip());
                        if (!key.matches()) continue;
                        String value = line.substring(split + 1);
                        if (!value.isBlank()) LEGACY_LINES.put(key.group(1) + bladeId(key.group(2)) + key.group(3), value);
                    }
                } catch (IOException e) {
                    com.mojang.logging.LogUtils.getLogger().warn("Could not read {} in {}", path, resource.sourcePackId(), e);
                }
            }
        });
    }

    private static String bladeId(String id) {
        if (id.startsWith("flammpfeil.slashblade.named.")) {
            String name = id.substring("flammpfeil.slashblade.named.".length()).replace('.', '_');
            return "slashblade." + name.replace("orotiagito_seald", "orotiagito_sealed").replace("yashatrue", "yasha_true");
        }
        if (id.startsWith("wrap.reforged.") && id.endsWith("_katana")) {
            return "slashblade.rodai_" + id.substring("wrap.reforged.".length(), id.length() - "_katana".length());
        }
        return switch (id) {
            case "flammpfeil.slashblade:slashbladewrapper" -> "silverlighting.sheath";
            case "flammpfeil.slashblade:slashbladewhite" -> "slashblade.slashblade_white";
            case "flammpfeil.slashblade:slashbladewood" -> "slashblade.slashblade_wood";
            case "flammpfeil.slashblade:slashbladebamboolight" -> "slashblade.slashblade_bamboo";
            case "flammpfeil.slashblade:slashbladesilverbamboolight" -> "slashblade.slashblade_silverbamboo";
            case "flammpfeil.slashblade:slashblade" -> "slashblade.slashblade";
            default -> id;
        };
    }

    static void speak(BladeVoices.Line line) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        var data = player.getPersistentData();
        long now = player.level().getGameTime();
        if (data.getLong("silverlighting:next_voice") > now) return;
        boolean modern = I18n.exists(line.key() + 0);
        int count = 0;
        while (count < 256 && (modern ? I18n.exists(line.key() + count) : LEGACY_LINES.containsKey(line.key() + count))) count++;
        if (count == 0) return;
        String key = line.key() + player.getRandom().nextInt(count);
        var message = modern ? Component.translatable(key) : Component.literal(LEGACY_LINES.get(key));
        data.putLong("silverlighting:next_voice", now + 300);
        player.displayClientMessage(line.blade().copy().append(" · ").append(message), false);
    }

    private static void tooltip(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        if (!stack.is(SilverLighting.ANTI.get()) || !stack.hasTag()) return;
        var tag = stack.getTag();
        var lines = event.getToolTip();
        if (tag.contains("killCount")) lines.add(Component.literal("KillCount:" + tag.getInt("killCount")).withStyle(ChatFormatting.DARK_RED));
        if (tag.contains("proudSoul")) lines.add(Component.literal("ProudSoul:" + tag.getInt("proudSoul")).withStyle(ChatFormatting.DARK_RED));
        if (tag.contains("RepairCounter")) lines.add(Component.literal("Refine:" + tag.getInt("RepairCounter")).withStyle(ChatFormatting.DARK_RED));
    }

    private static void input(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var client = Minecraft.getInstance();
        while (BOOST.consumeClick()) {
            if (client.player == null || client.screen != null || client.isPaused()) continue;
            boolean offHand = client.options.keyShift.isDown();
            if (Boost.forBlade(offHand ? client.player.getOffhandItem() : client.player.getMainHandItem()) != null) {
                Boost.request(offHand);
            }
        }
    }
}

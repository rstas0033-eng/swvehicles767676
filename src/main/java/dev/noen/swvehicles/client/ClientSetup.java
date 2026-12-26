package dev.noen.swvehicles.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.noen.swvehicles.Kind;
import dev.noen.swvehicles.SWVehicles;
import dev.noen.swvehicles.VehicleEntity;
import dev.noen.swvehicles.CloneEntity;
import dev.noen.swvehicles.Weapon;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import dev.noen.swvehicles.Clone;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = SWVehicles.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    public static final KeyMapping FIRE = key("fire", GLFW.GLFW_KEY_R);
    public static final KeyMapping TOGGLE = key("toggle", GLFW.GLFW_KEY_G);
    public static final KeyMapping SPECIAL = key("special", GLFW.GLFW_KEY_B);
    public static final KeyMapping DOWN = key("down", GLFW.GLFW_KEY_C);
    public static final KeyMapping BOOST = key("boost", GLFW.GLFW_KEY_V);

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.swvehicles." + name, InputConstants.Type.KEYSYM, code, "key.categories.swvehicles");
    }

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent e) {
        e.register(FIRE);
        e.register(TOGGLE);
        e.register(SPECIAL);
        e.register(DOWN);
        e.register(BOOST);
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        for (Clone c : Clone.values()) {
            e.registerEntityRenderer(SWVehicles.CLONES.get(c).get(), CloneRenderer::new);
        }
        for (Kind k : Kind.values()) {
            e.registerEntityRenderer(SWVehicles.TYPES.get(k).get(), VehicleRenderer::new);
        }
    }

    /** Шкала перегрева пушек под прицелом. */
    @SubscribeEvent
    public static void hud(RegisterGuiOverlaysEvent e) {
        e.registerAboveAll("weapon_heat", (gui, graphics, partial, width, height) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.options.hideGui || mc.player == null
                    || !(mc.player.getVehicle() instanceof VehicleEntity v)
                    || v.getControllingPassenger() != mc.player) return;
            int x = width / 2 - 40, y = height / 2 + 16;
            graphics.fill(x - 1, y - 1, x + 81, y + 5, 0x90000000);
            graphics.fill(x, y, x + (int) (80 * v.heat()), y + 4, v.overheated() ? 0xFFFF3030 : 0xFF40A0FF);
            if (v.overheated()) {
                graphics.drawCenteredString(mc.font, Component.translatable("hud.swvehicles.overheat"),
                        width / 2, y + 8, 0xFF5555);
            }
        });
    }

    /** Корпус и щит своей машины; у техники и клонов под прицелом - прочность под прицелом. */
    @SubscribeEvent
    public static void durability(RegisterGuiOverlaysEvent e) {
        e.registerAboveAll("durability", (gui, graphics, partial, width, height) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.options.hideGui || mc.player == null) return;
            if (mc.player.getVehicle() instanceof VehicleEntity v) {
                bar(graphics, 8, height - 30, "Корпус", v.hull(), v.kind.health, 0xFF50D060);
                if (v.kind.maxShield() > 0) bar(graphics, 8, height - 46, "Щит", v.shield(), v.kind.maxShield(), 0xFF40A0FF);
            } else if (mc.crosshairPickEntity instanceof VehicleEntity v) {
                bar(graphics, width / 2 - 40, height / 2 + 24, "Корпус", v.hull(), v.kind.health, 0xFF50D060);
                if (v.kind.maxShield() > 0) bar(graphics, width / 2 - 40, height / 2 + 40, "Щит", v.shield(), v.kind.maxShield(), 0xFF40A0FF);
            } else if (mc.crosshairPickEntity instanceof CloneEntity c) {
                bar(graphics, width / 2 - 40, height / 2 + 24, "Здоровье", c.getHealth(), c.getMaxHealth(), 0xFFE05050);
                bar(graphics, width / 2 - 40, height / 2 + 40, "Броня", c.plating(), CloneEntity.MAX_PLATING, 0xFFC0C0D0);
            }
        });
    }

    private static void bar(GuiGraphics g, int x, int y, String name, float value, float max, int color) {
        g.drawString(Minecraft.getInstance().font, name + " " + (int) value + "/" + (int) max, x, y, 0xFFFFFF);
        g.fill(x - 1, y + 9, x + 81, y + 14, 0x90000000);
        g.fill(x, y + 10, x + (int) (80 * value / max), y + 13, color);
    }

    /** Загружаем модели и текстуры при входе в мир, чтобы не было фриза при первом появлении. */
    @Mod.EventBusSubscriber(modid = SWVehicles.ID, value = Dist.CLIENT)
    public static final class Preload {
        @SubscribeEvent
        public static void login(ClientPlayerNetworkEvent.LoggingIn e) {
            var textures = Minecraft.getInstance().getTextureManager();
            for (Kind k : Kind.values()) {
                VehicleModel.get(k);
                textures.getTexture(new ResourceLocation(SWVehicles.ID, "textures/entity/" + k.id + ".png"));
            }
            for (Clone c : Clone.values()) {
                VehicleModel.get(c.id, "clone");
                textures.getTexture(new ResourceLocation(SWVehicles.ID, "textures/entity/" + c.id + ".png"));
            }
            for (Weapon w : Weapon.values()) {
                VehicleModel.get(w.id, null);
                if (w.dual()) VehicleModel.get(w.id + "_left", null);
                textures.getTexture(new ResourceLocation(SWVehicles.ID, "textures/entity/" + w.texture + ".png"));
            }
        }
    }

    @SubscribeEvent
    public static void reload(RegisterClientReloadListenersEvent e) {
        e.registerReloadListener((ResourceManagerReloadListener) manager -> VehicleModel.clearCache());
    }
}

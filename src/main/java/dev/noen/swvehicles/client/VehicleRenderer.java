package dev.noen.swvehicles.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.noen.swvehicles.Kind;
import dev.noen.swvehicles.SWVehicles;
import dev.noen.swvehicles.VehicleEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.HashMap;
import java.util.Map;

public class VehicleRenderer extends EntityRenderer<VehicleEntity> {
    public VehicleRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public ResourceLocation getTextureLocation(VehicleEntity v) {
        return new ResourceLocation(SWVehicles.ID, "textures/entity/" + v.kind.id + ".png");
    }

    @Override
    public void render(VehicleEntity v, float yaw, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        VehicleModel model = VehicleModel.get(v.kind);
        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(partial, v.yRotO, v.getYRot())));
        stack.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(partial, v.xRotO, v.getXRot())));
        float s = v.kind.scale / 16f;
        stack.scale(s, s, s);
        stack.translate(0, 0, -v.kind.centerZ);
        model.render(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(v))), light,
                pose(model, v, partial), VehicleModel.detail(entityRenderDispatcher.distanceToSqr(v)));
        stack.popPose();
        super.render(v, yaw, partial, stack, buffers, light);
    }

    private static float seconds(VehicleEntity v, int since, float partial) {
        return (v.tickCount - since + partial) / 20f;
    }

    private static float[][] pose(VehicleModel m, VehicleEntity v, float partial) {
        float[][] pose = m.newPose();
        if (v.deathSince >= 0) {
            m.apply(pose, "destroyed", seconds(v, v.deathSince, partial));
            return pose;
        }
        float time = (v.tickCount + partial) / 20f;
        boolean crewed = !v.getPassengers().isEmpty();
        Map<String, Float> vars = variables(v, partial);

        if (v.moving) {
            m.apply(pose, "move", time);
        } else if (crewed || v.wasAir) {
            m.apply(pose, "idle", time);
            m.apply(pose, "scan", time);
        }

        // анимации из исходного аддона (tools/convert_anims.py)
        float open = ramp(v, v.openSince, v.isOpen(), partial);
        float air = ramp(v, v.airSince, v.wasAir, partial);
        m.apply(pose, "ad_fly", time, air, vars);
        m.apply(pose, "ad_air", time, air, vars);
        m.apply(pose, "ad_opened", time, open, vars);
        m.apply(pose, "ad_closed", time, 1 - open, vars);
        m.apply(pose, crewed || v.wasAir ? "ad_on" : "ad_off", time, 1, vars);
        m.apply(pose, "ad_drive", time, 1, vars);
        if (v.moving) m.apply(pose, "ad_walk", vars.get("modified_distance_moved") * 0.25f, 1, vars);
        if (v.fireSince >= 0 && seconds(v, v.fireSince, partial) < 5) m.apply(pose, "ad_armed", 0, 1, vars);

        oneShot(m, pose, v, "fire", v.fireSince, partial);
        oneShot(m, pose, v, "barrel_roll", v.specialSince, partial);
        return pose;
    }

    /** Плавный переход 0..1 за 1.2 с после смены состояния. */
    private static float ramp(VehicleEntity v, int since, boolean on, float partial) {
        float k = since < 0 ? 1 : Mth.clamp(seconds(v, since, partial) / 1.2f, 0, 1);
        k = k * k * (3 - 2 * k); // мягкий старт и остановка
        return on ? k : 1 - k;
    }

    private static Map<String, Float> variables(VehicleEntity v, float partial) {
        float bank = Mth.lerp(partial, v.bankO, v.bank);
        float speed = (float) Math.hypot(v.getX() - v.xo, v.getZ() - v.zo) * 20;
        Map<String, Float> vars = new HashMap<>();
        vars.put("ground_speed", speed);
        vars.put("smooth_ground_speed", speed);
        vars.put("modified_distance_moved", Mth.lerp(partial, v.distanceO, v.distance));
        vars.put("steering", bank * 5);
        vars.put("smooth_yaw", bank);
        vars.put("fighter:heat", v.heat() * 8);
        vars.put("health", 1f);
        vars.put("max_health", 1f);
        return vars;
    }

    private static void oneShot(VehicleModel m, float[][] pose, VehicleEntity v, String name, int since, float partial) {
        VehicleModel.Animation a = m.animation(name);
        if (a == null || since < 0) return;
        float t = seconds(v, since, partial);
        if (t < a.length()) m.apply(pose, name, t);
    }
}

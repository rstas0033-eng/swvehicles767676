package dev.noen.swvehicles.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.noen.swvehicles.CloneEntity;
import dev.noen.swvehicles.SWVehicles;
import dev.noen.swvehicles.VehicleEntity;
import dev.noen.swvehicles.Weapon;
import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

import java.util.Map;

public class CloneRenderer extends EntityRenderer<CloneEntity> {
    private static final String[] ARMS = {"rightArm", "rightforearm", "leftArm", "leftforearm", "body"};
    private static final String[] LEGS = {"rightLeg", "leftLeg", "lowerrightleg", "lowerleftleg", "waist"};

    public CloneRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.4f;
    }

    @Override
    public ResourceLocation getTextureLocation(CloneEntity e) {
        return new ResourceLocation(SWVehicles.ID, "textures/entity/" + e.clone.id + ".png");
    }

    @Override
    public void render(CloneEntity e, float yaw, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        VehicleModel model = VehicleModel.get(e.clone.id, "clone");
        float body = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
        float[][] pose = pose(model, e, partial, body);
        int overlay = OverlayTexture.pack(0, OverlayTexture.v(e.hurtTime > 0 || e.deathTime > 0));

        int detail = VehicleModel.detail(entityRenderDispatcher.distanceToSqr(e));
        stack.pushPose();
        if (e.getVehicle() instanceof VehicleEntity v) RiderTilt.apply(stack, v, partial);
        stack.mulPose(Axis.YP.rotationDegrees(180 - body));
        float s = 0.9375f / 16f;
        stack.scale(s, s, s);
        Matrix4f[] bones = model.render(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(e))),
                light, overlay, pose, new Matrix4f(), detail);
        Weapon weapon = e.weapon();
        if (detail < 2) {
            gun(stack, buffers, light, overlay, detail, weapon, weapon.id, model.bone("rightforearm"), bones);
            if (weapon.dual()) {
                gun(stack, buffers, light, overlay, detail, weapon, weapon.id + "_left", model.bone("leftforearm"), bones);
            }
        }
        stack.popPose();
        super.render(e, yaw, partial, stack, buffers, light);
        boolean damaged = e.getHealth() < e.getMaxHealth() || e.plating() < CloneEntity.MAX_PLATING;
        if (e.isAlive() && damaged && entityRenderDispatcher.distanceToSqr(e) < 16 * 16) {
            renderNameTag(e, Component.literal("HP " + (int) e.getHealth() + "/" + (int) e.getMaxHealth()
                    + "  Броня " + (int) e.plating()), stack, buffers, light);
        }
    }

    private static void gun(PoseStack stack, MultiBufferSource buffers, int light, int overlay, int detail,
                            Weapon weapon, String name, int hand, Matrix4f[] bones) {
        if (hand < 0) return;
        VehicleModel gun = VehicleModel.get(name, null);
        ResourceLocation texture = new ResourceLocation(SWVehicles.ID, "textures/entity/" + weapon.texture + ".png");
        gun.render(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(texture)), light, overlay,
                gun.newPose(), bones[hand], detail);
    }

    private static float[][] pose(VehicleModel m, CloneEntity e, float partial, float body) {
        float[][] pose = m.newPose();
        float time = (e.tickCount + partial + e.getId() * 7) / 20f;
        if (e.deathTime > 0) {
            m.apply(pose, "death", (e.deathTime + partial) / 20f);
            return smooth(e, pose, partial, 30);
        }
        Weapon weapon = e.weapon();
        boolean sitting = e.isPassenger();
        boolean still = true;
        if (sitting) {
            m.apply(pose, "idle", time);
            m.clear(pose, ARMS);
            m.apply(pose, "sit", 0);
        } else {
            // покой, шаг и бег смешиваются по скорости; фаза шага идёт от пройденного пути
            float speed = e.walkAnimation.speed(partial);
            float move = Mth.clamp(speed * 3, 0, 1);
            float run = Mth.clamp((speed - 0.55f) * 4, 0, 1);
            float phase = e.walkAnimation.position(partial) * 0.11f;
            still = move < 0.15f;
            m.apply(pose, "idle", time, 1 - move, Map.of());
            m.apply(pose, "walk", phase % 1f * 1.0f, move * (1 - run), Map.of());
            m.apply(pose, "run", phase % 1f * 0.66f, move * run, Map.of());
            if (e.wounded()) m.apply(pose, "wounded", time);
            if (e.kneeling() && still) {
                m.clear(pose, LEGS);
                m.apply(pose, "kneel", 0);
            }
        }
        if (weapon.longRifle() && !e.wounded()) { // длинный ствол не должен волочиться по земле
            m.clear(pose, ARMS);
            m.apply(pose, "carry", 0);
        }
        float headYaw = Mth.wrapDegrees(Mth.rotLerp(partial, e.yHeadRotO, e.yHeadRot) - body);
        float pitch = Mth.lerp(partial, e.xRotO, e.getXRot());
        boolean aiming = e.aiming() || since(e, e.fireSince, partial) < 1;
        if (aiming) {
            m.clear(pose, ARMS);
            m.apply(pose, weapon.dual() ? "aim_dual" : weapon.pistol() ? "aim_pistol" : "aim", 0);
            m.add(pose, "rightArm", -pitch, 0, 0);
            if (!weapon.pistol()) m.add(pose, "leftArm", -pitch, 0, 0);
        }
        m.add(pose, "head", -pitch, -Mth.clamp(headYaw, -70, 70), 0);

        if (since(e, e.reloadSince, partial) < 1.6f) {
            m.clear(pose, ARMS);
            m.apply(pose, weapon.dual() ? "reload_dual" : "reload", since(e, e.reloadSince, partial));
        }
        if (!aiming && !sitting) {
            if (since(e, e.saluteSince, partial) < 1.8f) {
                m.clear(pose, "leftArm", "leftforearm");
                m.apply(pose, "salute", since(e, e.saluteSince, partial));
            } else if (since(e, e.signalSince, partial) < 1.3f) {
                m.clear(pose, "leftArm", "leftforearm");
                m.apply(pose, "signal", since(e, e.signalSince, partial));
            }
        }
        boolean rolling = since(e, e.rollSince, partial) < 0.6f;
        if (rolling) {
            m.clear(pose, LEGS);
            m.apply(pose, "roll", since(e, e.rollSince, partial));
        }
        float[][] shown = smooth(e, pose, partial, rolling ? 30 : 12);
        // отдача добавляется после сглаживания, чтобы оставалась резкой
        float fired = since(e, e.fireSince, partial);
        if (fired < 0.2f) {
            float[][] out = new float[shown.length][];
            for (int i = 0; i < shown.length; i++) out[i] = shown[i].clone();
            m.apply(out, weapon.dual() ? (e.shots % 2 == 0 ? "fire_l" : "fire_r") : weapon.pistol() ? "fire_r" : "fire", fired);
            return out;
        }
        return shown;
    }

    /** Поза плавно догоняет целевую: нет рывков при смене анимаций. */
    private static float[][] smooth(CloneEntity e, float[][] target, float partial, float rate) {
        float now = e.tickCount + partial;
        float dt = (now - e.shownAt) / 20f;
        e.shownAt = now;
        if (e.shownPose == null || e.shownPose.length != target.length || dt < 0 || dt > 0.5f) {
            e.shownPose = target;
            return target;
        }
        float k = 1 - (float) Math.exp(-dt * rate);
        for (int i = 0; i < target.length; i++) {
            for (int j = 0; j < target[i].length; j++) {
                float d = target[i][j] - e.shownPose[i][j];
                if (j < 3) d = Mth.wrapDegrees(d);
                e.shownPose[i][j] += d * k;
            }
        }
        return e.shownPose;
    }

    private static float since(CloneEntity e, int tick, float partial) {
        return (e.tickCount - tick + partial) / 20f;
    }
}

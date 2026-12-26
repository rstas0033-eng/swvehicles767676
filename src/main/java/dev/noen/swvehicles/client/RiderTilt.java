package dev.noen.swvehicles.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.noen.swvehicles.SWVehicles;
import dev.noen.swvehicles.VehicleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;

/** Пассажиры наклоняются и крутятся вместе с техникой вокруг точки сиденья. */
@Mod.EventBusSubscriber(modid = SWVehicles.ID, value = Dist.CLIENT)
public final class RiderTilt {
    private static final Set<Integer> PUSHED = new HashSet<>();
    /** Высота бёдер сидящего над позицией пассажира, см. VehicleEntity.positionRider. */
    private static final float HIPS = 0.65f;

    public static void apply(PoseStack stack, VehicleEntity v, float partial) {
        float yaw = 180 - Mth.rotLerp(partial, v.yRotO, v.getYRot());
        float roll = v.kind.rollPivot() == null ? 0 : v.attitude(partial)[0];
        stack.translate(0, HIPS, 0);
        stack.mulPose(Axis.YP.rotationDegrees(yaw));
        stack.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(partial, v.xRotO, v.getXRot())));
        stack.mulPose(Axis.ZP.rotationDegrees(roll));
        stack.mulPose(Axis.YP.rotationDegrees(-yaw));
        stack.translate(0, -HIPS, 0);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pre(RenderLivingEvent.Pre<?, ?> e) {
        if (e.getEntity().getVehicle() instanceof VehicleEntity v) {
            e.getPoseStack().pushPose();
            apply(e.getPoseStack(), v, e.getPartialTick());
            PUSHED.add(e.getEntity().getId());
        }
    }

    @SubscribeEvent
    public static void post(RenderLivingEvent.Post<?, ?> e) {
        if (PUSHED.remove(e.getEntity().getId())) e.getPoseStack().popPose();
    }

    /** Камера от первого лица кренится вместе с машиной. */
    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        Minecraft mc = Minecraft.getInstance();
        Entity viewer = e.getCamera().getEntity();
        if (mc.options.getCameraType().isFirstPerson() && viewer.getVehicle() instanceof VehicleEntity v
                && v.kind.rollPivot() != null) {
            e.setRoll(e.getRoll() - v.attitude((float) e.getPartialTick())[0]);
        }
    }
}

package shit.zen.utils.render;

import lombok.Generated;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import shit.zen.ClientBase;
import shit.zen.utils.math.Vector2f;

/**
 * World-to-screen projection for ESP / nametags / trajectory lines.
 * <p>
 * 1.21.11: the viewport comes from the window instead of {@code glGetIntegerv(GL_VIEWPORT)} (no raw GL queries any
 * more), {@code GameRenderer#getFov} returns a {@code float}, and the camera lives on {@code GameRenderer} rather than
 * {@code EntityRenderDispatcher}.
 */
public final class ProjectionUtil
extends ClientBase {
    private static final Matrix4f modelViewMatrix = new Matrix4f();
    private static final Matrix4f projectionMatrix = new Matrix4f();
    private static final Vector4f viewportRect = new Vector4f();
    private static final Vector4f tempVec4 = new Vector4f();
    private static final Vector3f tempVec3 = new Vector3f();
    private static final Quaternionf tempQuat = new Quaternionf();

    public static void updateMatrices() {
        Camera camera = mc.gameRenderer.getMainCamera();
        float fov = mc.gameRenderer.getFov(camera, 1.0f, true);
        projectionMatrix.set(mc.gameRenderer.getProjectionMatrix(fov));
        modelViewMatrix.identity();
        viewportRect.set(0.0f, 0.0f,
                (float) mc.getWindow().getWidth(), (float) mc.getWindow().getHeight());
    }

    public static Vector2f project(double worldX, double worldY, double worldZ, float partialTicks) {
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 cameraPos = camera.getPosition();
        Quaternionf cameraRotation = new Quaternionf(camera.rotation());
        cameraRotation.conjugate();
        Vector3f relativePos = new Vector3f((float)(cameraPos.x - worldX), (float)(cameraPos.y - worldY), (float)(cameraPos.z - worldZ));
        relativePos.rotate(cameraRotation);
        Entity cameraEntity = mc.getCameraEntity();
        if (mc.options.bobView().get() && cameraEntity instanceof Player player) {
            applyBobbing(player, relativePos, partialTicks);
        }
        double fov = mc.gameRenderer.getFov(camera, partialTicks, true);
        return projectInternal(relativePos, fov);
    }

    private static void applyBobbing(Player player, Vector3f relativePos, float partialTicks) {
        float walkDist = player.walkDist;
        float walkDelta = walkDist - player.walkDistO;
        float walkProgress = -(walkDist + walkDelta * partialTicks);
        float bobAmount = Mth.lerp(partialTicks, player.oBob, player.bob);
        Quaternionf pitchRotation = new Quaternionf().rotationX(Math.abs(Mth.cos(walkProgress * (float)Math.PI - 0.2f) * bobAmount) * 5.0f * ((float)Math.PI / 180));
        pitchRotation.conjugate();
        relativePos.rotate(pitchRotation);
        Quaternionf rollRotation = new Quaternionf().rotationZ(Mth.sin(walkProgress * (float)Math.PI) * bobAmount * 3.0f * ((float)Math.PI / 180));
        rollRotation.conjugate();
        relativePos.rotate(rollRotation);
        Vector3f bobOffset = new Vector3f(Mth.sin(walkProgress * (float)Math.PI) * bobAmount * 0.5f, -Math.abs(Mth.cos(walkProgress * (float)Math.PI) * bobAmount), 0.0f);
        bobOffset.y = -bobOffset.y;
        relativePos.add(bobOffset);
    }

    private static Vector2f projectInternal(Vector3f relativePos, double fov) {
        float halfHeight = (float)mc.getWindow().getGuiScaledHeight() / 2.0f;
        float scale = halfHeight / (relativePos.z() * (float)Math.tan(Math.toRadians(fov / 2.0)));
        if (relativePos.z() < 0.0f) {
            return new Vector2f(-relativePos.x() * scale + (float)mc.getWindow().getGuiScaledWidth() / 2.0f,
                    (float)mc.getWindow().getGuiScaledHeight() / 2.0f - relativePos.y() * scale);
        }
        return new Vector2f(Float.MAX_VALUE, Float.MAX_VALUE);
    }

    public static Vector2f project(double worldX, double worldY, double worldZ) {
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 cameraPos = camera.getPosition();
        tempVec3.set((float)(worldX - cameraPos.x), (float)(worldY - cameraPos.y), (float)(worldZ - cameraPos.z));
        tempQuat.set(camera.rotation()).conjugate();
        tempVec3.rotate(tempQuat);
        tempVec3.x = -tempVec3.x;
        tempVec4.set(tempVec3.x, tempVec3.y, -tempVec3.z, 1.0f);
        projectionMatrix.transform(tempVec4);
        if (tempVec4.w <= 0.0f) {
            return null;
        }
        float ndcX = tempVec4.x / tempVec4.w;
        float ndcY = tempVec4.y / tempVec4.w;
        if (Float.isNaN(ndcX) || Float.isNaN(ndcY) || ndcX < -1.2f || ndcX > 1.2f || ndcY < -1.2f || ndcY > 1.2f) {
            return null;
        }
        float screenX = viewportRect.x() + (1.0f + ndcX) * viewportRect.z() / 2.0f;
        float screenY = viewportRect.y() + (1.0f - ndcY) * viewportRect.w() / 2.0f;
        double guiScale = mc.getWindow().getGuiScale();
        if (guiScale == 0.0) {
            guiScale = 1.0;
        }
        return new Vector2f((float)((double)screenX / guiScale), (float)((double)screenY / guiScale));
    }

    @Generated
    private ProjectionUtil() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }
}

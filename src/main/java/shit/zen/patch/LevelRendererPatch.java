package shit.zen.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix3x2fStack;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import shit.zen.ZenClient;
import shit.zen.event.impl.RenderEvent;

/**
 * Fires {@link RenderEvent} once the whole level frame has been submitted.
 *
 * <p>1.20.1 signature: {@code renderLevel(PoseStack, float, long, boolean, Camera, GameRenderer, LightTexture,
 * Matrix4f)}. 1.21.11 replaced the {@code PoseStack}/{@code GameRenderer}/{@code LightTexture} arguments with
 * explicit matrices, a {@code GraphicsResourceAllocator}, a {@code GpuBufferSlice} fog parameter and a
 * {@code Vector4f} fog colour. The {@code PoseStack} no longer exists at this point of the frame, so the event is
 * carried with an empty 2D stack; modules that need world matrices should read them from the three {@code Matrix4f}
 * parameters (frustum / projection / model-view) or move to {@code RenderLevelStageEvent}.
 */
@Patch(LevelRenderer.class)
public class LevelRendererPatch {
    @Inject(
            method = "renderLevel",
            desc = "(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V",
            at = @At(At.Type.TAIL)
    )
    public static void onRenderLevel(
            LevelRenderer renderer,
            GraphicsResourceAllocator allocator,
            DeltaTracker deltaTracker,
            boolean renderBlockOutline,
            Camera camera,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            Matrix4f modelViewMatrix,
            GpuBufferSlice fog,
            Vector4f fogColor,
            boolean shouldRenderSky,
            CallbackInfo callbackInfo) {
        if (ZenClient.isReady()) {
            float partialTick = deltaTracker.getGameTimeDeltaPartialTick(false);
            ZenClient.getInstance().getEventBus().call(new RenderEvent(new Matrix3x2fStack(16), partialTick));
        }
    }
}

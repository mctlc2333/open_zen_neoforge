package shit.zen.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;
import shit.zen.ZenClient;
import shit.zen.modules.impl.render.NameTags;

/**
 * Hides vanilla name tags while the {@code NameTags} module is on.
 *
 * <p>1.20.1 hooked {@code EntityRenderer.renderNameTag(Entity, Component, PoseStack, MultiBufferSource, int)}.
 * 1.21.11 moved entity rendering to a two-phase model: {@code extractRenderState} fills an
 * {@link EntityRenderState}, then {@code submitNameTag(EntityRenderState, PoseStack, SubmitNodeCollector,
 * CameraRenderState)} records the draw. The hook therefore sits on {@code submitNameTag} and no longer sees the
 * live {@code Entity}; it identifies living entities through the render-state subtype instead, which is the same
 * filter the old code applied.
 */
@Patch(EntityRenderer.class)
public class EntityRendererPatch {
    @Inject(
            method = "submitNameTag",
            desc = "(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/CameraRenderState;)V",
            at = @At(At.Type.HEAD)
    )
    public static void onSubmitNameTag(EntityRenderer<?, ?> renderer, EntityRenderState state, PoseStack poseStack,
                                       SubmitNodeCollector collector, CameraRenderState cameraState,
                                       CallbackInfo callbackInfo) {
        if (state instanceof LivingEntityRenderState
                && ZenClient.isReady()
                && NameTags.INSTANCE != null
                && NameTags.INSTANCE.isEnabled()) {
            callbackInfo.cancel();
        }
    }
}

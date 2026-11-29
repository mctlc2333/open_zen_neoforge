package shit.zen.patch;

import asm.patchify.annotation.Patch;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;

/**
 * DISABLED on 1.21.11 - kept only as a signpost for the follow-up work.
 *
 * <p>1.20.1 hooked {@code LivingEntityRenderer.render(LivingEntity, float, float, PoseStack, MultiBufferSource,
 * int)}. 1.21.11 replaced that method with
 * {@code submit(LivingEntityRenderState, PoseStack, SubmitNodeCollector, CameraRenderState)}: the entity is no
 * longer present at draw time (it was distilled into a render state during {@code extractRenderState}), and the
 * {@code MultiBufferSource} was replaced by a {@code SubmitNodeCollector}.
 *
 * <p>What that means for the three hooks that used to live here:
 *
 * <ul>
 *   <li>{@code RenderEntityEvent} pre/post: it carried {@code Entity} + {@code MultiBufferSource}. Both are gone at
 *   submit time, and nothing in the current tree subscribes to the event, so it was retired rather than faked.</li>
 *   <li>The two {@code Mth.rotLerp}/{@code Mth.lerp} head/body-yaw wraps: those call sites moved into
 *   {@code LivingEntityRenderer.extractRenderState} (which computes {@code state.yRot}/{@code state.xRot} before
 *   submission). The rotation-animation override should be re-attached there, writing back
 *   {@code state.yRot}/{@code state.bodyRot}/{@code state.xRot} instead of wrapping the lerp.</li>
 * </ul>
 *
 * <p>The patch class is intentionally left registered with an empty body so the patchify registry stays
 * 1:1 with {@code ZenClient.registerPatches()} without producing injections that cannot apply.
 */
@Patch(LivingEntityRenderer.class)
public class LivingEntityRendererPatch {
    /** Entry point the rotation hooks must be rebuilt on in 1.21.11. */
    @SuppressWarnings("unused")
    private static final String TODO_SUBMIT_ENTRY =
            "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/SubmitNodeCollector;"
                    + "Lnet/minecraft/client/renderer/state/CameraRenderState;)V";

    /** Where the yaw/pitch lerps actually live now. */
    @SuppressWarnings("unused")
    private static final String TODO_EXTRACT_ENTRY =
            "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;"
                    + "Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V";
}

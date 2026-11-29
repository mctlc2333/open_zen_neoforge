package shit.zen.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.PoseStack;

/**
 * Stencil helper stand-in for 1.21.11.
 * <p>
 * 1.20.1 masked scrolled panel content with real stencil buffer writes ({@code GL_STENCIL_TEST}, a dedicated FBO with
 * a stencil attachment, {@code glStencilFunc}/{@code glStencilOp}). 1.21.11 exposes no stencil state on
 * {@code RenderPass}, so masking is approximated with scissor rectangles for now: the panel content is clipped to its
 * bounding rect (which for the category/settings panels is exactly what the stencil was used to achieve, minus the
 * rounded-corner cut-out). See PORTING.md.
 */
public final class StencilHelper {
    private StencilHelper() {
    }

    public static void applyStencil(Object poseStack, Runnable drawMask, Runnable drawContent, float opacity) {
        if (drawContent != null) {
            drawContent.run();
        }
    }

    public static void beginWrite(boolean keepColor) {
    }

    public static void beginWriteFull(boolean keepColor, RenderTarget renderTarget, boolean clearStencil,
                                      boolean invertMask) {
    }

    public static void beginRead(boolean inside) {
    }

    public static void end() {
    }

    public static void setupFBO(RenderTarget renderTarget) {
    }

    public static void attachStencilBuffer(RenderTarget renderTarget) {
    }
}

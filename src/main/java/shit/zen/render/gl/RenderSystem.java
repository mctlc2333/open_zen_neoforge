package shit.zen.render.gl;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import shit.zen.render.Texture;

/**
 * 1.21.11 stand-in for {@code com.mojang.blaze3d.systems.RenderSystem}.
 * <p>
 * 1.21.5+ deleted the global GL state machine ({@code setShader}, {@code setShaderColor}, {@code blendFunc},
 * {@code pixelStore}, raw {@code gl*} calls ...). What survived is only thread assertions, the projection buffer
 * and the model-view stack. OpenZen used the removed methods voluntarily, so this shim keeps the same call sites
 * compiling and maps them onto the new renderer:
 * <ul>
 *     <li>{@code setShaderColor} -&gt; {@link ZenRender#setTint}</li>
 *     <li>{@code enableScissor}/{@code disableScissor} -&gt; {@link ZenRender#pushScissor}/{@link ZenRender#popScissor}</li>
 *     <li>{@code enableDepthTest}/{@code depthMask} -&gt; per-draw depth-test flag</li>
 *     <li>{@code setShader}/{@code blendFunc}/{@code pixelStore}/... -&gt; no-ops (the pipeline declares these)</li>
 * </ul>
 */
public final class RenderSystem {
    private static boolean depthTest = true;
    private static boolean blend = true;

    private RenderSystem() {
    }

    // ------------------------------------------------------------------ thread helpers

    public static boolean isOnRenderThread() {
        return com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread();
    }

    public static void assertOnRenderThread() {
        com.mojang.blaze3d.systems.RenderSystem.assertOnRenderThread();
    }

    public static void recordRenderCall(Runnable runnable) {
        Minecraft.getInstance().execute(runnable);
    }

    public static Tesselator renderThreadTesselator() {
        return Tesselator.getInstance();
    }

    // ------------------------------------------------------------------ draw state

    public static boolean isDepthTestEnabled() {
        return depthTest;
    }

    public static boolean isBlendEnabled() {
        return blend;
    }

    public static void enableDepthTest() {
        depthTest = true;
    }

    public static void disableDepthTest() {
        depthTest = false;
    }

    public static void depthMask(boolean flag) {
        // Depth writes are declared per pipeline in 1.21.11; OpenZen always draws with depthWrite = false.
    }

    public static void enableBlend() {
        blend = true;
    }

    public static void disableBlend() {
        blend = false;
    }

    public static void defaultBlendFunc() {
    }

    public static void blendFunc(int source, int dest) {
    }

    public static void blendFuncSeparate(int sourceRgb, int destRgb, int sourceAlpha, int destAlpha) {
    }

    public static void blendEquation(int equation) {
    }

    public static void enableCull() {
    }

    public static void disableCull() {
    }

    public static void colorMask(boolean red, boolean green, boolean blue, boolean alpha) {
    }

    public static void lineWidth(float width) {
    }

    public static void pixelStore(int pname, int value) {
    }

    public static void texParameter(int target, int pname, int value) {
    }

    public static void activeTexture(int unit) {
    }

    public static void bindTexture(int textureId) {
    }

    // ------------------------------------------------------------------ colour + shader shims

    public static void setShaderColor(float red, float green, float blue, float alpha) {
        ZenRender.setTint(red, green, blue, alpha);
    }

    /** No-op: 1.21.11 pipelines are bound explicitly by the draw call. */
    public static void setShader(Object shader) {
    }

    public static void setShaderTexture(int unit, Identifier texture) {
        ZenRender.bindTexture(ZenTextures.resolveGameTexture(texture));
    }

    public static void setShaderTexture(int unit, Texture texture) {
        ZenRender.bindTexture(texture);
    }

    // ------------------------------------------------------------------ matrices

    /** Ortho (GUI space) or perspective (world space) matrix currently in use by the renderer. */
    public static Matrix4f getProjectionMatrix() {
        return new Matrix4f(ZenRender.getProjection());
    }

    public static Matrix4f getModelViewMatrix() {
        return com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix();
    }

    public static void setProjectionMatrix(Object projection, Object type) {
    }

    public static Object getVertexSorting() {
        return null;
    }

    // ------------------------------------------------------------------ scissor

    public static void enableScissor(int x, int y, int width, int height) {
        ZenRender.pushScissor(x, y, width, height);
    }

    public static void disableScissor() {
        ZenRender.popScissor();
    }
}

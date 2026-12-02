package shit.zen.render.gl;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import shit.zen.render.Texture;

/**
 * OpenZen drawing back-end for Minecraft 1.21.11 / NeoForge.
 * <p>
 * Replaces the 1.20.1 immediate-mode GL path ({@code Tesselator} + {@code BufferBuilder} + {@code BufferUploader}
 * + {@code RenderSystem.setShader}). On 1.21.11 every draw has to go through
 * {@code GpuDevice -> CommandEncoder -> RenderPass} with an immutable {@link RenderPipeline}, so this class:
 * <ul>
 *     <li>keeps a single 128-byte std140 UBO ({@code ZenMeshData}) holding projection + model-view,</li>
 *     <li>uploads gathered vertices through {@link VertexFormat#uploadImmediateVertexBuffer},</li>
 *     <li>opens one render pass against the main render target and draws,</li>
 *     <li>carries the "GUI space vs world space" projection, the active tint and the active scissor.</li>
 * </ul>
 * Geometry is always expanded to triangles on the CPU, so no index buffer is needed.
 */
public final class ZenRender {
    /** Two mat4 (16 floats each) in std140 = 128 bytes. */
    public static final int UNIFORM_SIZE = 128;

    private static final Matrix4f GUI_PROJECTION = new Matrix4f();
    private static final Matrix4f WORLD_PROJECTION = new Matrix4f();
    private static final Matrix4f IDENTITY = new Matrix4f();

    private static boolean worldSpace = false;
    private static boolean guiProjectionDirty = true;

    private static GpuTextureView textureView;
    private static GpuSampler textureSampler;

    /** GUI-space scissor rectangle (x, y, width, height) or {@code null}. */
    private static int[] scissor;
    /** RGBA multiplier applied to every emitted vertex (1.0 = untouched). */
    private static float tintR = 1.0f, tintG = 1.0f, tintB = 1.0f, tintA = 1.0f;

    private static int lastVertexCount;
    private static int lastDrawCalls;

    private ZenRender() {
    }

    // ------------------------------------------------------------------ frame / space state

    public static void useGuiSpace() {
        worldSpace = false;
        if (guiProjectionDirty) {
            rebuildGuiProjection();
            guiProjectionDirty = false;
        }
    }

    public static void useWorldSpace() {
        worldSpace = true;
        rebuildWorldProjection();
    }

    public static boolean isWorldSpace() {
        return worldSpace;
    }

    /** Projection matrix of the space currently being drawn into (GUI ortho or world perspective). */
    public static Matrix4f getProjection() {
        return worldSpace ? WORLD_PROJECTION : GUI_PROJECTION;
    }

    /** Called when the window is resized (and on the first GUI draw). */
    public static void invalidateGuiProjection() {
        guiProjectionDirty = true;
    }

    private static void rebuildGuiProjection() {
        Minecraft mc = Minecraft.getInstance();
        float width = mc.getWindow().getGuiScaledWidth();
        float height = mc.getWindow().getGuiScaledHeight();
        // Origin at the top-left corner, +Y downwards, same as the vanilla GUI projection.
        GUI_PROJECTION.identity().setOrtho(0.0f, width, height, 0.0f, -1000.0f, 1000.0f);
    }

    private static void rebuildWorldProjection() {
        Minecraft mc = Minecraft.getInstance();
        try {
            float fov = (float) mc.options.fov().get().intValue();
            mc.gameRenderer.getProjectionMatrix(fov).get(WORLD_PROJECTION);
        } catch (Throwable ignored) {
            // Fall back to a sane 70 degree perspective if the vanilla helper is unavailable.
            float aspect = (float) mc.getWindow().getWidth() / (float) Math.max(1, mc.getWindow().getHeight());
            WORLD_PROJECTION.identity().setPerspective((float) Math.toRadians(70.0), aspect, 0.05f, 10000.0f);
        }
    }

    // ------------------------------------------------------------------ state used by the shim

    public static void bindTexture(Texture texture) {
        if (texture == null) {
            // Textured draws with no explicit binding fall back to a 1x1 white texture so they stay visible.
            texture = whiteTexture();
        }
        if (texture == null) {
            textureView = null;
            textureSampler = null;
            return;
        }
        textureView = texture.getView();
        textureSampler = texture.getSampler();
    }

    private static Texture whiteTexture;

    public static Texture whiteTexture() {
        if (whiteTexture == null) {
            whiteTexture = ZenTextures.createWhite();
        }
        return whiteTexture;
    }

    public static void setTint(float r, float g, float b, float a) {
        tintR = r;
        tintG = g;
        tintB = b;
        tintA = a;
    }

    /**
     * Normalises the three pose types the client still produces into the single matrix the vertex pipeline wants:
     * a {@code Matrix4f} (world space), a vanilla {@code PoseStack} (GUI helpers) or a {@code Matrix3x2fStack}
     * ({@code GuiGraphics.pose()} in 1.21.11, which is a 2D affine transform).
     */
    public static Matrix4f mat(Object pose) {
        if (pose == null) {
            return IDENTITY;
        }
        if (pose instanceof Matrix4f matrix) {
            return matrix;
        }
        if (pose instanceof com.mojang.blaze3d.vertex.PoseStack stack) {
            return stack.last().pose();
        }
        if (pose instanceof org.joml.Matrix3x2fc affine) {
            return new Matrix4f(
                    affine.m00(), affine.m01(), 0.0f, 0.0f,
                    affine.m10(), affine.m11(), 0.0f, 0.0f,
                    0.0f, 0.0f, 1.0f, 0.0f,
                    affine.m20(), affine.m21(), 0.0f, 1.0f);
        }
        return IDENTITY;
    }

    public static void resetTint() {
        setTint(1.0f, 1.0f, 1.0f, 1.0f);
    }

    public static float tintR() { return tintR; }
    public static float tintG() { return tintG; }
    public static float tintB() { return tintB; }
    public static float tintA() { return tintA; }

    public static void pushScissor(int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        if (scissor == null) {
            scissor = new int[]{x, y, width, height};
        } else {
            // Intersect with the existing rectangle so nested clips keep working.
            int x1 = Math.max(scissor[0], x);
            int y1 = Math.max(scissor[1], y);
            int x2 = Math.min(scissor[0] + scissor[2], x + width);
            int y2 = Math.min(scissor[1] + scissor[3], y + height);
            scissor = new int[]{x1, y1, Math.max(0, x2 - x1), Math.max(0, y2 - y1)};
        }
    }

    public static void popScissor() {
        scissor = null;
    }

    public static void clearScissor() {
        scissor = null;
    }

    // ------------------------------------------------------------------ submission

    public static void submit(VertexFormat format, ByteBuffer vertices, int vertexCount, boolean texturing,
                              boolean depthTest, boolean lines) {
        if (vertexCount <= 0) {
            return;
        }
        if (vertices == null) {
            return;
        }
        if (vertices.remaining() <= 0) {
            // A caller that forgot to rewind still has the data in [0, position).
            if (vertices.position() > 0) {
                vertices.flip();
            }
            if (vertices.remaining() <= 0) {
                return;
            }
        }
        Minecraft mc = Minecraft.getInstance();
        RenderTarget target = mc.getMainRenderTarget();
        if (target == null) {
            return;
        }

        RenderPipeline pipeline = pipelineFor(texturing, depthTest, lines, worldSpace);
        if (pipeline == null) {
            return;
        }

        GpuBuffer vertexBuffer = format.uploadImmediateVertexBuffer(vertices);
        CommandEncoder encoder = com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder();

        Matrix4f projection = worldSpace ? WORLD_PROJECTION : GUI_PROJECTION;
        ByteBuffer uniformData = BufferUtils.createByteBuffer(UNIFORM_SIZE);
        Std140Builder.intoBuffer(uniformData)
                .putMat4f(projection)
                .putMat4f(IDENTITY);
        uniformData.rewind();
        GpuBuffer uniformBuffer = com.mojang.blaze3d.systems.RenderSystem.getDevice().createBuffer(() -> "Zen mesh uniforms",
                GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, uniformData);

        try (RenderPass pass = depthTest
                ? encoder.createRenderPass(() -> "Zen draw", target.getColorTextureView(), OptionalInt.empty(),
                        target.getDepthTextureView(), OptionalDouble.empty())
                : encoder.createRenderPass(() -> "Zen draw", target.getColorTextureView(), OptionalInt.empty())) {
            pass.setPipeline(pipeline);
            pass.setUniform("ZenMeshData", uniformBuffer);
            pass.setVertexBuffer(0, vertexBuffer);
            if (texturing && textureView != null) {
                pass.bindTexture("u_Texture", textureView, textureSampler);
            }
            if (scissor != null) {
                applyScissor(pass);
            }
            pass.draw(0, vertexCount);
        }

        lastVertexCount += vertexCount;
        lastDrawCalls++;
    }

    private static RenderPipeline pipelineFor(boolean texturing, boolean depthTest, boolean lines, boolean world) {
        if (lines) {
            return depthTest ? ZenPipelines.WORLD_LINES_DEPTH : ZenPipelines.WORLD_LINES;
        }
        if (world) {
            if (texturing) {
                return ZenPipelines.WORLD_TEXTURED;
            }
            return depthTest ? ZenPipelines.WORLD_COLOR_DEPTH : ZenPipelines.WORLD_COLOR;
        }
        return texturing ? ZenPipelines.UI_TEXTURED : ZenPipelines.UI_COLOR;
    }

    private static void applyScissor(RenderPass pass) {
        Minecraft mc = Minecraft.getInstance();
        int fbHeight = mc.getWindow().getHeight();
        double scale = (double) mc.getWindow().getWidth() / (double) mc.getWindow().getGuiScaledWidth();
        int x = (int) Math.floor(scissor[0] * scale);
        int y = (int) Math.floor(scissor[1] * scale);
        int width = (int) Math.ceil(scissor[2] * scale);
        int height = (int) Math.ceil(scissor[3] * scale);
        // GL scissor origin is bottom-left, GUI origin is top-left.
        int glY = fbHeight - (y + height);
        pass.enableScissor(x, Math.max(0, glY), Math.max(0, width), Math.max(0, height));
    }

    // ------------------------------------------------------------------
    // Pose helpers: the GUI now hands out Matrix3x2fStack while the world /
    // entity path still uses PoseStack, so both variants are accepted here.
    // ------------------------------------------------------------------

    public static void push(Object pose) {
        if (pose instanceof org.joml.Matrix3x2fStack affine) {
            affine.pushMatrix();
        } else if (pose instanceof com.mojang.blaze3d.vertex.PoseStack stack) {
            stack.pushPose();
        }
    }

    public static void pop(Object pose) {
        if (pose instanceof org.joml.Matrix3x2fStack affine) {
            affine.popMatrix();
        } else if (pose instanceof com.mojang.blaze3d.vertex.PoseStack stack) {
            stack.popPose();
        }
    }

    /** Convenience overload for 2D call sites that do not pass a Z offset. */
    public static void translate(Object pose, float x, float y) {
        translate(pose, x, y, 0.0f);
    }

    public static void translate(Object pose, float x, float y, float z) {
        if (pose instanceof org.joml.Matrix3x2fStack affine) {
            affine.translate(x, y);
        } else if (pose instanceof com.mojang.blaze3d.vertex.PoseStack stack) {
            stack.translate(x, y, z);
        }
    }

    /** Convenience overload for 2D call sites that scale uniformly in X/Y. */
    public static void scale(Object pose, float x, float y) {
        scale(pose, x, y, 1.0f);
    }

    public static void scale(Object pose, float x, float y, float z) {
        if (pose instanceof org.joml.Matrix3x2fStack affine) {
            affine.scale(x, y);
        } else if (pose instanceof com.mojang.blaze3d.vertex.PoseStack stack) {
            stack.scale(x, y, z);
        }
    }

    /** Z-axis rotation in degrees; the 2D matrix stack only knows radians. */
    public static void rotateZ(Object pose, float degrees) {
        if (pose instanceof org.joml.Matrix3x2fStack affine) {
            affine.rotate((float) Math.toRadians(degrees));
        } else if (pose instanceof com.mojang.blaze3d.vertex.PoseStack stack) {
            stack.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(degrees));
        }
    }
    public static void resetFrameStats() {
        lastVertexCount = 0;
        lastDrawCalls = 0;
    }

    public static int getLastVertexCount() {
        return lastVertexCount;
    }

    public static int getLastDrawCalls() {
        return lastDrawCalls;
    }
}

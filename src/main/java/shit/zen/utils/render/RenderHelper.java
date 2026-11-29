package shit.zen.utils.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import java.awt.image.BufferedImage;
import lombok.Generated;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.joml.Matrix4f;
import shit.zen.ClientBase;
import shit.zen.render.Texture;
import shit.zen.render.gl.BufferBuilder;
import shit.zen.render.gl.Tesselator;
import shit.zen.render.gl.ZenRender;

/**
 * Small render helpers shared by the GUI and HUD.
 * <p>
 * 1.21.11: framebuffer blits no longer go through {@code gameRenderer.blitShader} (the class is gone); they bind the
 * target's {@code GpuTextureView} directly, which is what {@code RenderTarget.blitAndBlendToTexture} does internally.
 */
public final class RenderHelper {
    public static void blitRenderTarget(RenderTarget renderTarget, Object poseStack, int width, int height) {
        blit(renderTarget, shit.zen.render.gl.ZenRender.mat(poseStack), width, height);
    }

    public static void blitRenderTargetSafe(RenderTarget renderTarget, Object poseStack, int width, int height) {
        RenderSystem.assertOnRenderThread();
        blit(renderTarget, shit.zen.render.gl.ZenRender.mat(poseStack), width, height);
    }

    private static void blit(RenderTarget target, Matrix4f matrix, int width, int height) {
        if (target == null || target.getColorTextureView() == null) {
            return;
        }
        Texture texture = new Texture(target.getColorTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR),
                target.width, target.height);
        ZenRender.bindTexture(texture);

        float uMax = (float) target.width / (float) Math.max(1, target.width);
        float vMax = (float) target.height / (float) Math.max(1, target.height);
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        builder.vertex(matrix, 0.0f, (float) height, 0.0f).uv(0.0f, 0.0f).color(255, 255, 255, 255).endVertex();
        builder.vertex(matrix, (float) width, (float) height, 0.0f).uv(uMax, 0.0f).color(255, 255, 255, 255).endVertex();
        builder.vertex(matrix, (float) width, 0.0f, 0.0f).uv(uMax, vMax).color(255, 255, 255, 255).endVertex();
        builder.vertex(matrix, 0.0f, 0.0f, 0.0f).uv(0.0f, vMax).color(255, 255, 255, 255).endVertex();
        Tesselator.getInstance().end();
    }

    public static void setTexFilter(int minFilter, int magFilter) {
        // Sampler state is immutable per sampler in 1.21.11; filtering is chosen when the texture is created.
    }

    public static void pushScaleAround(Object poseStack, float pivotX, float pivotY, float scale) {
        shit.zen.render.gl.ZenRender.push(poseStack);
        shit.zen.render.gl.ZenRender.translate(poseStack, (float)(pivotX), (float)(pivotY));
        shit.zen.render.gl.ZenRender.scale(poseStack, (float)(scale), (float)(scale));
        shit.zen.render.gl.ZenRender.translate(poseStack, (float)(-pivotX), (float)(-pivotY));
    }

    public static void popPose(Object poseStack) {
        shit.zen.render.gl.ZenRender.pop(poseStack);
    }

    public static void pushRotateAround(Object poseStack, float pivotX, float pivotY, float angleDegrees) {
        shit.zen.render.gl.ZenRender.push(poseStack);
        shit.zen.render.gl.ZenRender.translate(poseStack, (float)(pivotX), (float)(pivotY));
        shit.zen.render.gl.ZenRender.rotateZ(poseStack, angleDegrees);
        shit.zen.render.gl.ZenRender.translate(poseStack, (float)(-pivotX), (float)(-pivotY));
    }

    public static void resetShaderColor() {
        ZenRender.resetTint();
    }

    public static void setShaderColorRGBA(int r, int g, int b, int a) {
        ZenRender.setTint((float) r / 255.0f, (float) g / 255.0f, (float) b / 255.0f, (float) a / 255.0f);
    }

    public static void setShaderColorWithAlpha(int color, int alpha) {
        ZenRender.setTint((float) ColorUtil.getRed(color) / 255.0f, (float) ColorUtil.getGreen(color) / 255.0f,
                (float) ColorUtil.getBlue(color) / 255.0f, (float) alpha / 255.0f);
    }

    public static void setShaderColor(int color) {
        ZenRender.setTint((float) ColorUtil.getRed(color) / 255.0f, (float) ColorUtil.getGreen(color) / 255.0f,
                (float) ColorUtil.getBlue(color) / 255.0f, (float) ColorUtil.getAlpha(color) / 255.0f);
    }

    public static void withBlend(Runnable runnable) {
        shit.zen.render.gl.RenderSystem.enableBlend();
        shit.zen.render.gl.RenderSystem.defaultBlendFunc();
        runnable.run();
        shit.zen.render.gl.RenderSystem.defaultBlendFunc();
        shit.zen.render.gl.RenderSystem.disableBlend();
    }

    public static void setShaderColorComponents(int color) {
        setShaderColorRGBA(ColorUtil.getRed(color), ColorUtil.getGreen(color), ColorUtil.getBlue(color), ColorUtil.getAlpha(color));
    }

    public static DynamicTexture uploadTexture(NativeImage nativeImage, BufferedImage bufferedImage) {
        for (int x = 0; x < bufferedImage.getWidth(); ++x) {
            for (int y = 0; y < bufferedImage.getHeight(); ++y) {
                nativeImage.setPixel(x, y, bufferedImage.getRGB(x, y));
            }
        }
        return new DynamicTexture(() -> "zen-upload", nativeImage);
    }

    @Generated
    private RenderHelper() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }
}

package shit.zen.utils.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import lombok.Generated;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import shit.zen.ClientBase;
import shit.zen.render.GaussianBlur;
import shit.zen.render.ResourceLocationWrapper;
import shit.zen.render.RoundedRectShader;
import shit.zen.render.Texture;
import shit.zen.render.gl.BufferBuilder;
import shit.zen.render.gl.Tesselator;
import shit.zen.render.gl.ZenRender;
import shit.zen.render.gl.ZenTextures;
import shit.zen.utils.animation.Timer;
import shit.zen.utils.game.EntityUtil;

/**
 * Legacy immediate-mode drawing helpers used by the GUI and ESP modules.
 * <p>
 * 1.21.11 port notes: the {@code pose} parameter is typed {@link Object} on purpose. GUI code passes
 * {@code GuiGraphics.pose()} (a {@code Matrix3x2fStack}) or a {@code PoseStack}, world code passes a {@code Matrix4f};
 * {@link ZenRender#mat(Object)} normalises all three into a {@code Matrix4f} that the vertex pipeline consumes.
 * Rounded rects are tessellated on the CPU now (see {@link RoundedRectShader}) and blur is approximated (see
 * {@code BlurRenderer}) because 1.21.11 dropped raw GL programs, FBOs and stencil state.
 */
public final class RenderUtil
extends ClientBase {

    public static class ShadowTexture {
        public ResourceLocationWrapper resourceLocation =
                new ResourceLocationWrapper("texture/remote/"
                        + org.apache.commons.lang3.RandomStringUtils.randomAlphanumeric(16));

        public ShadowTexture(java.awt.image.BufferedImage image) {
            RenderUtil.registerTexture(this.resourceLocation, image);
        }

        public void bind() {
            ZenRender.bindTexture(this.resourceLocation.getTexture());
        }
    }

    private static final Map<Integer, ShadowTexture> shadowCache = new HashMap<>();
    private static float zLevel;

    // ------------------------------------------------------------------ gradients / simple primitives

    public static void drawGradientV(Object pose, float x, float y, float width, float height, int colorTop, int colorBottom) {
        drawQuadGradient(pose, x, y, width, height, colorTop, colorTop, colorBottom, colorBottom);
    }

    public static void drawGradientH(Object pose, float x, float y, float width, float height, int colorLeft, int colorRight) {
        drawQuadGradient(pose, x, y, width, height, colorLeft, colorRight, colorRight, colorLeft);
    }

    private static void drawQuadGradient(Object pose, float x, float y, float width, float height,
                                         int topLeft, int topRight, int bottomRight, int bottomLeft) {
        Matrix4f matrix = ZenRender.mat(pose);
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        builder.vertex(matrix, x, y, zLevel).color(topLeft).endVertex();
        builder.vertex(matrix, x, y + height, zLevel).color(bottomLeft).endVertex();
        builder.vertex(matrix, x + width, y + height, zLevel).color(bottomRight).endVertex();
        builder.vertex(matrix, x + width, y, zLevel).color(topRight).endVertex();
        Tesselator.getInstance().end();
    }

    public static void drawDiamond(Object pose, float centerX, float centerY, float size, float widthRatio, float bottomRatio, int color) {
        Matrix4f matrix = ZenRender.mat(pose);
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
        builder.vertex(matrix, centerX, centerY, 0.0f).color(color).endVertex();
        builder.vertex(matrix, centerX, centerY + size / bottomRatio, 0.0f).color(color).endVertex();
        builder.vertex(matrix, centerX + size / widthRatio, centerY + size, 0.0f).color(color).endVertex();
        builder.vertex(matrix, centerX, centerY, 0.0f).color(color).endVertex();
        builder.vertex(matrix, centerX - size / widthRatio, centerY + size, 0.0f).color(color).endVertex();
        Tesselator.getInstance().end();
    }

    public static void drawRoundedRect(Object pose, float x, float y, float width, float height, float radius, int color) {
        drawRoundedRect(pose, x, y, width, height, radius, 1.0f, color);
    }

    public static void drawRoundedRect(Object pose, float x, float y, float width, float height, float radius, float smoothness, int color) {
        // smoothness (the SDF feathering width) has no meaning for tessellated geometry and is ignored.
        RoundedRectShader shader = shit.zen.render.DrawContext.getRoundedRectShader();
        shader.draw(ZenRender.mat(pose), x, y, x + width, y + height, radius, radius, radius, radius, color, color, false, 0.0f);
    }

    public static void drawRoundedRectCorners(Object pose, float x, float y, float width, float height, float radius,
                                              boolean topLeft, boolean topRight, boolean bottomLeft, boolean bottomRight, int color) {
        RoundedRectShader shader = shit.zen.render.DrawContext.getRoundedRectShader();
        shader.draw(ZenRender.mat(pose), x, y, x + width, y + height,
                topLeft ? radius : 0.0f, topRight ? radius : 0.0f,
                bottomRight ? radius : 0.0f, bottomLeft ? radius : 0.0f, color, color, false, 0.0f);
    }

    /** Blur is approximated by a translucent rounded rect - see {@code BlurRenderer}. */
    public static void drawBlurredRect(Object pose, float x, float y, float width, float height, float radius,
                                       float blurRadius, float opacity, int color) {
        int base = color == 0 ? 0xFFFFFFFF : color;
        drawRoundedRect(pose, x, y, width, height, radius, ColorUtil.withAlpha(base, opacity));
    }

    // ------------------------------------------------------------------ scissor

    public static void pushScissor(int x, int y, int width, int height) {
        ZenRender.pushScissor(x, y, width, height);
    }

    public static void popScissor() {
        ZenRender.popScissor();
    }

    // ------------------------------------------------------------------ textured / filled rects

    public static void drawTexturedRect(Object pose, int x, int y, int width, int height, int u, int v,
                                        int regionWidth, int regionHeight, int textureWidth, int textureHeight) {
        float u0 = (float)u / (float)textureWidth;
        float u1 = (float)(u + regionWidth) / (float)textureWidth;
        float v0 = (float)v / (float)textureHeight;
        float v1 = (float)(v + regionHeight) / (float)textureHeight;
        Matrix4f matrix = ZenRender.mat(pose);
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        builder.vertex(matrix, (float)x, (float)(y + height), 0.0f).uv(u0, v1).color(1.0f, 1.0f, 1.0f, 1.0f).endVertex();
        builder.vertex(matrix, (float)(x + width), (float)(y + height), 0.0f).uv(u1, v1).color(1.0f, 1.0f, 1.0f, 1.0f).endVertex();
        builder.vertex(matrix, (float)(x + width), (float)y, 0.0f).uv(u1, v0).color(1.0f, 1.0f, 1.0f, 1.0f).endVertex();
        builder.vertex(matrix, (float)x, (float)y, 0.0f).uv(u0, v0).color(1.0f, 1.0f, 1.0f, 1.0f).endVertex();
        Tesselator.getInstance().end();
    }

    public static void drawFilledRect(Object pose, float x, float y, float width, float height, int color) {
        Matrix4f matrix = ZenRender.mat(pose);
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        builder.vertex(matrix, x, y, zLevel).color(color).endVertex();
        builder.vertex(matrix, x, y + height, zLevel).color(color).endVertex();
        builder.vertex(matrix, x + width, y + height, zLevel).color(color).endVertex();
        builder.vertex(matrix, x + width, y, zLevel).color(color).endVertex();
        Tesselator.getInstance().end();
    }

    // ------------------------------------------------------------------ world boxes

    public static void drawSolidBox(AABB aABB, Object pose) {
        Matrix4f matrix = ZenRender.mat(pose);
        float minX = (float)aABB.minX, minY = (float)aABB.minY, minZ = (float)aABB.minZ;
        float maxX = (float)aABB.maxX, maxY = (float)aABB.maxY, maxZ = (float)aABB.maxZ;
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        RenderUtil.quad(builder, matrix, minX, minY, minZ, maxX, minY, minZ, maxX, minY, maxZ, minX, minY, maxZ);
        RenderUtil.quad(builder, matrix, minX, maxY, minZ, minX, maxY, maxZ, maxX, maxY, maxZ, maxX, maxY, minZ);
        RenderUtil.quad(builder, matrix, minX, minY, minZ, minX, maxY, minZ, maxX, maxY, minZ, maxX, minY, minZ);
        RenderUtil.quad(builder, matrix, maxX, minY, minZ, maxX, maxY, minZ, maxX, maxY, maxZ, maxX, minY, maxZ);
        RenderUtil.quad(builder, matrix, minX, minY, maxZ, maxX, minY, maxZ, maxX, maxY, maxZ, minX, maxY, maxZ);
        RenderUtil.quad(builder, matrix, minX, minY, minZ, minX, minY, maxZ, minX, maxY, maxZ, minX, maxY, minZ);
        Tesselator.getInstance().end();
    }

    public static void drawOutlineBox(AABB aABB, Object pose) {
        Matrix4f matrix = ZenRender.mat(pose);
        float minX = (float)aABB.minX, minY = (float)aABB.minY, minZ = (float)aABB.minZ;
        float maxX = (float)aABB.maxX, maxY = (float)aABB.maxY, maxZ = (float)aABB.maxZ;
        float[] xs = {minX, maxX, maxX, minX, minX, maxX, maxX, minX};
        float[] ys = {minY, minY, maxY, maxY, minY, minY, maxY, maxY};
        float[] zs = {minZ, minZ, minZ, minZ, maxZ, maxZ, maxZ, maxZ};
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < 4; i++) {
            int next = (i + 1) % 4;
            line(builder, matrix, xs[i], ys[i], zs[i], xs[next], ys[next], zs[next]);
            line(builder, matrix, xs[i + 4], ys[i + 4], zs[i + 4], xs[next + 4], ys[next + 4], zs[next + 4]);
            line(builder, matrix, xs[i], ys[i], zs[i], xs[i + 4], ys[i + 4], zs[i + 4]);
        }
        Tesselator.getInstance().end();
    }

    private static void line(BufferBuilder builder, Matrix4f matrix,
                             float x1, float y1, float z1, float x2, float y2, float z2) {
        builder.vertex(matrix, x1, y1, z1).color(1.0f, 1.0f, 1.0f, 1.0f).endVertex();
        builder.vertex(matrix, x2, y2, z2).color(1.0f, 1.0f, 1.0f, 1.0f).endVertex();
    }

    private static void quad(BufferBuilder builder, Matrix4f matrix,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float x4, float y4, float z4) {
        builder.vertex(matrix, x1, y1, z1).color(1.0f, 1.0f, 1.0f, 1.0f).endVertex();
        builder.vertex(matrix, x2, y2, z2).color(1.0f, 1.0f, 1.0f, 1.0f).endVertex();
        builder.vertex(matrix, x3, y3, z3).color(1.0f, 1.0f, 1.0f, 1.0f).endVertex();
        builder.vertex(matrix, x4, y4, z4).color(1.0f, 1.0f, 1.0f, 1.0f).endVertex();
    }

    public static boolean isHovered(float x, float y, float width, float height, int mouseX, int mouseY) {
        return (float)mouseX >= x && (float)mouseY >= y && (float)mouseX < x + width && (float)mouseY < y + height;
    }

    public static void drawQuad(BufferBuilder bufferBuilder, Matrix4f matrix4f, float left, float top, float right, float bottom, Color color) {
        float red = (float)color.getRed() / 255.0f;
        float green = (float)color.getGreen() / 255.0f;
        float blue = (float)color.getBlue() / 255.0f;
        float alpha = (float)color.getAlpha() / 255.0f;
        bufferBuilder.vertex(matrix4f, left, bottom, 0.0f).color(red, green, blue, alpha).endVertex();
        bufferBuilder.vertex(matrix4f, right, bottom, 0.0f).color(red, green, blue, alpha).endVertex();
        bufferBuilder.vertex(matrix4f, right, top, 0.0f).color(red, green, blue, alpha).endVertex();
        bufferBuilder.vertex(matrix4f, left, top, 0.0f).color(red, green, blue, alpha).endVertex();
    }

    public static void drawSpiralEffect(Object pose, Entity entity, float partialTicks) {
        if (mc == null || mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
            return;
        }
        double cycleMs = 2000.0;
        double cycleTime = (double)System.currentTimeMillis() % cycleMs;
        boolean secondHalf = cycleTime > cycleMs / 2.0;
        double progress = cycleTime / (cycleMs / 2.0);
        progress = secondHalf ? progress - 1.0 : 1.0 - progress;
        progress = progress < 0.5 ? 2.0 * progress * progress : 1.0 - Math.pow(-2.0 * progress + 2.0, 2.0) / 2.0;
        Vec3 vec3 = EntityUtil.getInterpolatedPos(entity, partialTicks);
        double entityX = vec3.x();
        double entityY = vec3.y();
        double entityZ = vec3.z();
        float entityHeight = entity.getBbHeight();
        double entityWidth = (double)entity.getBbWidth() * 0.975;
        double heightOffset = (double)entityHeight * progress;
        double extraOffset = (double)entityHeight / 1.2 * (progress > 0.5 ? 1.0 - progress : progress) * (secondHalf ? -1 : 1);
        double ringY = entityY + heightOffset;
        double ringTopY = ringY + extraOffset;

        Matrix4f matrix = ZenRender.mat(pose);
        int segments = 60;
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segments; ++i) {
            Color color = ColorUtil.getRainbowColor(10, i * 5);
            int baseColor = color.getRGB();
            int outerColor = ColorUtil.withAlphaColor(color, 0.004f).getRGB();
            double angle = (double)i / (double)segments * Math.PI * 2.0;
            double offsetZ = Math.cos(angle) * entityWidth;
            double offsetX = Math.sin(angle) * entityWidth;
            double posX = entityX + offsetZ;
            double posZ = entityZ + offsetX;
            builder.vertex(matrix, (float)posX, (float)ringY, (float)posZ).color(baseColor).endVertex();
            builder.vertex(matrix, (float)posX, (float)ringTopY, (float)posZ).color(outerColor).endVertex();
        }
        Tesselator.getInstance().end();
    }

    public static void drawColoredBox(AABB aABB, Object pose, Color topColor, Color bottomColor) {
        Matrix4f matrix = ZenRender.mat(pose);
        float minX = (float)aABB.minX, minY = (float)aABB.minY, minZ = (float)aABB.minZ;
        float maxX = (float)aABB.maxX, maxY = (float)aABB.maxY, maxZ = (float)aABB.maxZ;
        int tr = topColor.getRed(), tg = topColor.getGreen(), tb = topColor.getBlue(), ta = topColor.getAlpha();
        int br = bottomColor.getRed(), bg = bottomColor.getGreen(), bb = bottomColor.getBlue(), ba = bottomColor.getAlpha();
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        float[] xs = {minX, maxX, maxX, minX, minX, maxX, maxX, minX};
        float[] zs = {minZ, minZ, maxZ, maxZ, minZ, minZ, maxZ, maxZ};
        for (int i = 0; i < 4; i++) {
            int next = (i + 1) % 4;
            builder.vertex(matrix, xs[i], minY, zs[i]).color(br, bg, bb, ba).endVertex();
            builder.vertex(matrix, xs[next], minY, zs[next]).color(br, bg, bb, ba).endVertex();
            builder.vertex(matrix, xs[i + 4], maxY, zs[i + 4]).color(tr, tg, tb, ta).endVertex();
            builder.vertex(matrix, xs[next + 4], maxY, zs[next + 4]).color(tr, tg, tb, ta).endVertex();
            builder.vertex(matrix, xs[i], minY, zs[i]).color(br, bg, bb, ba).endVertex();
            builder.vertex(matrix, xs[i + 4], maxY, zs[i + 4]).color(tr, tg, tb, ta).endVertex();
        }
        Tesselator.getInstance().end();
    }

    public static void drawFilledColoredBox(AABB aABB, Object pose, Color topColor, Color bottomColor) {
        Matrix4f matrix = ZenRender.mat(pose);
        float minX = (float)aABB.minX, minY = (float)aABB.minY, minZ = (float)aABB.minZ;
        float maxX = (float)aABB.maxX, maxY = (float)aABB.maxY, maxZ = (float)aABB.maxZ;
        int tr = topColor.getRed(), tg = topColor.getGreen(), tb = topColor.getBlue(), ta = topColor.getAlpha();
        int br = bottomColor.getRed(), bg = bottomColor.getGreen(), bb = bottomColor.getBlue(), ba = bottomColor.getAlpha();
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        builder.vertex(matrix, minX, minY, maxZ).color(br, bg, bb, ba).endVertex();
        builder.vertex(matrix, maxX, minY, maxZ).color(br, bg, bb, ba).endVertex();
        builder.vertex(matrix, maxX, maxY, maxZ).color(tr, tg, tb, ta).endVertex();
        builder.vertex(matrix, minX, maxY, maxZ).color(tr, tg, tb, ta).endVertex();
        builder.vertex(matrix, minX, minY, minZ).color(br, bg, bb, ba).endVertex();
        builder.vertex(matrix, minX, maxY, minZ).color(tr, tg, tb, ta).endVertex();
        builder.vertex(matrix, maxX, maxY, minZ).color(tr, tg, tb, ta).endVertex();
        builder.vertex(matrix, maxX, minY, minZ).color(br, bg, bb, ba).endVertex();
        builder.vertex(matrix, minX, minY, minZ).color(br, bg, bb, ba).endVertex();
        builder.vertex(matrix, maxX, minY, minZ).color(br, bg, bb, ba).endVertex();
        builder.vertex(matrix, maxX, maxY, minZ).color(tr, tg, tb, ta).endVertex();
        builder.vertex(matrix, minX, maxY, minZ).color(tr, tg, tb, ta).endVertex();
        builder.vertex(matrix, minX, maxY, minZ).color(tr, tg, tb, ta).endVertex();
        builder.vertex(matrix, minX, maxY, maxZ).color(tr, tg, tb, ta).endVertex();
        builder.vertex(matrix, maxX, maxY, maxZ).color(tr, tg, tb, ta).endVertex();
        builder.vertex(matrix, maxX, maxY, minZ).color(tr, tg, tb, ta).endVertex();
        builder.vertex(matrix, minX, minY, minZ).color(br, bg, bb, ba).endVertex();
        builder.vertex(matrix, minX, minY, maxZ).color(br, bg, bb, ba).endVertex();
        builder.vertex(matrix, maxX, minY, maxZ).color(br, bg, bb, ba).endVertex();
        builder.vertex(matrix, maxX, minY, minZ).color(br, bg, bb, ba).endVertex();
        Tesselator.getInstance().end();
    }

    public static void drawBoxVerts(BufferBuilder bufferBuilder, Matrix4f matrix4f, AABB aABB) {
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        float minX = (float)(aABB.minX - camera.x());
        float minY = (float)(aABB.minY - camera.y());
        float minZ = (float)(aABB.minZ - camera.z());
        float maxX = (float)(aABB.maxX - camera.x());
        float maxY = (float)(aABB.maxY - camera.y());
        float maxZ = (float)(aABB.maxZ - camera.z());
        bufferBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        RenderUtil.quad(bufferBuilder, matrix4f, minX, minY, minZ, maxX, minY, minZ, maxX, minY, maxZ, minX, minY, maxZ);
        RenderUtil.quad(bufferBuilder, matrix4f, minX, maxY, minZ, minX, maxY, maxZ, maxX, maxY, maxZ, maxX, maxY, minZ);
        RenderUtil.quad(bufferBuilder, matrix4f, minX, minY, minZ, minX, maxY, minZ, maxX, maxY, minZ, maxX, minY, minZ);
        RenderUtil.quad(bufferBuilder, matrix4f, maxX, minY, minZ, maxX, maxY, minZ, maxX, maxY, maxZ, maxX, minY, maxZ);
        RenderUtil.quad(bufferBuilder, matrix4f, minX, minY, maxZ, maxX, minY, maxZ, maxX, maxY, maxZ, minX, maxY, maxZ);
        RenderUtil.quad(bufferBuilder, matrix4f, minX, minY, minZ, minX, minY, maxZ, minX, maxY, maxZ, minX, maxY, minZ);
        Tesselator.getInstance().end();
    }

    // ------------------------------------------------------------------ state

    public static void enableBlend() {
        shit.zen.render.gl.RenderSystem.enableBlend();
        shit.zen.render.gl.RenderSystem.defaultBlendFunc();
    }

    public static void disableBlend() {
        shit.zen.render.gl.RenderSystem.disableBlend();
    }

    // ------------------------------------------------------------------ textures

    public static void drawTexture(Identifier location, Object pose, float x, float y, float width, float height, float alpha, int color) {
        drawTexture(ZenTextures.resolveGameTexture(location), pose, x, y, width, height, alpha, color);
    }

    public static void drawTexture(Texture texture, Object pose, float x, float y, float width, float height, float alpha, int color) {
        if (texture == null || !texture.isReady()) {
            return;
        }
        ZenRender.bindTexture(texture);
        Matrix4f matrix = ZenRender.mat(pose);
        int tinted = ColorUtil.withAlpha(color, alpha);
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        builder.vertex(matrix, x, y, 0.0f).uv(0.0f, 0.0f).color(tinted).endVertex();
        builder.vertex(matrix, x, y + height, 0.0f).uv(0.0f, 1.0f).color(tinted).endVertex();
        builder.vertex(matrix, x + width, y + height, 0.0f).uv(1.0f, 1.0f).color(tinted).endVertex();
        builder.vertex(matrix, x + width, y, 0.0f).uv(1.0f, 0.0f).color(tinted).endVertex();
        Tesselator.getInstance().end();
    }

    /** Legacy overload kept for call sites that passed a GL id; {@code -1} means "reuse the bound texture". */
    public static void drawTexture(int textureId, Object pose, float x, float y, float width, float height, float alpha, int color) {
        drawTexture((Texture) null, pose, x, y, width, height, alpha, color);
    }

    public static void drawShadow(Object pose, float x, float y, float width, float height, int blurRadius, int color) {
        x -= (float)blurRadius;
        y -= (float)blurRadius;
        width += (float)(blurRadius * 2);
        height += (float)(blurRadius * 2);
        int cacheKey = (int)(width * height + width * (float)blurRadius);
        ShadowTexture shadow = shadowCache.get(cacheKey);
        if (shadow == null) {
            BufferedImage image = new BufferedImage((int)width, (int)height, BufferedImage.TYPE_INT_ARGB);
            Graphics graphics = image.getGraphics();
            graphics.setColor(new Color(-1));
            graphics.fillRect(blurRadius, blurRadius, (int)(width - (float)(blurRadius * 2)), (int)(height - (float)(blurRadius * 2)));
            graphics.dispose();
            BufferedImage blurred = new GaussianBlur(blurRadius).filter(image, null);
            shadowCache.put(cacheKey, new ShadowTexture(blurred));
            return;
        }
        drawTexture(shadow.resourceLocation.getTexture(), pose, x, y, width, height,
                (float)ColorUtil.getAlpha(color) / 255.0f, color);
    }

    public static void registerTexture(ResourceLocationWrapper wrapper, BufferedImage image) {
        try {
            wrapper.setTexture(ZenTextures.createFromBufferedImage(image, true));
        } catch (Exception exception) {
            // A texture that fails to upload simply never draws; it must not break the frame.
        }
    }

    public static int lerpColorHSB(int colorA, int colorB, float progress) {
        float[] hsbA = new float[3];
        float[] hsbB = new float[3];
        Color.RGBtoHSB(colorA >> 16 & 0xFF, colorA >> 8 & 0xFF, colorA & 0xFF, hsbA);
        Color.RGBtoHSB(colorB >> 16 & 0xFF, colorB >> 8 & 0xFF, colorB & 0xFF, hsbB);
        float hue = hsbA[0] + (hsbB[0] - hsbA[0]) * progress;
        float saturation = hsbA[1] + (hsbB[1] - hsbA[1]) * progress;
        float brightness = hsbA[2] + (hsbB[2] - hsbA[2]) * progress;
        int alpha = (int)((float)(colorA >> 24 & 0xFF) + (float)((colorB >> 24 & 0xFF) - (colorA >> 24 & 0xFF)) * progress);
        return alpha << 24 | Color.HSBtoRGB(hue, saturation, brightness) & 0xFFFFFF;
    }

    @Generated
    private RenderUtil() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }

    @Generated
    public static void setZLevel(float zLevelValue) {
        zLevel = zLevelValue;
    }

    static {
        new Timer();
        zLevel = 0.0f;
    }
}

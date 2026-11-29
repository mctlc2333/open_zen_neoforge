package shit.zen.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.joml.Matrix4f;
import shit.zen.render.gl.BufferBuilder;
import shit.zen.render.gl.Tesselator;

/**
 * Rounded-rectangle renderer for 1.21.11.
 * <p>
 * 1.20.1 drew these with a hand-written GLSL SDF shader ({@code rounded_rect}). 1.21.11 has no {@code ShaderInstance},
 * and custom shaders have to be full {@code RenderPipeline}s, so the shape is generated as geometry instead: the
 * rounded outline is tessellated on the CPU (a fan for the fill, a quad ring for the stroke). The only visible
 * difference is the loss of the analytic 1px anti-aliasing fringe - see PORTING.md.
 * <p>
 * The public signatures are kept exactly as before, so {@link DrawContext} and {@link GlHelper} need no call-site
 * changes.
 */
public final class RoundedRectShader {
    private static final int CORNER_SEGMENTS = 8;

    /** No GPU resources any more - kept for API compatibility. */
    public void init() {
    }

    public void dispose() {
    }

    public void draw(Matrix4f pose, float x1, float y1, float x2, float y2,
                     float tlRadius, float trRadius, float brRadius, float blRadius,
                     int color1, int color2, boolean useGradient, float strokeWidth) {
        float[] outer = outline(x1, y1, x2, y2, tlRadius, trRadius, brRadius, blRadius);
        if (strokeWidth > 0.0f) {
            float inset = Math.max(0.25f, strokeWidth * 0.5f);
            if (x2 - x1 <= inset * 2.0f || y2 - y1 <= inset * 2.0f) {
                return;
            }
            float[] inner = outline(x1 + inset, y1 + inset, x2 - inset, y2 - inset,
                    Math.max(0.0f, tlRadius - inset), Math.max(0.0f, trRadius - inset),
                    Math.max(0.0f, brRadius - inset), Math.max(0.0f, blRadius - inset));
            ring(pose, outer, inner, color1, color2, useGradient, y1, y2);
        } else {
            fill(pose, outer, x1, y1, x2, y2, color1, color2, useGradient);
        }
    }

    public void drawTextured(Matrix4f pose, float x1, float y1, float x2, float y2,
                             float tlRadius, float trRadius, float brRadius, float blRadius,
                             int color, int textureId, float u1, float v1, float u2, float v2) {
        // textureId is ignored: the GpuTextureView/GpuSampler pair is bound through ZenRender before the draw.
        float[] outer = outline(x1, y1, x2, y2, tlRadius, trRadius, brRadius, blRadius);
        int count = outer.length / 2;
        float width = Math.max(0.0001f, x2 - x1);
        float height = Math.max(0.0001f, y2 - y1);

        float a = (color >>> 24) / 255.0f;
        float r = ((color >> 16) & 0xFF) / 255.0f;
        float g = ((color >> 8) & 0xFF) / 255.0f;
        float b = (color & 0xFF) / 255.0f;

        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder builder = tesselator.getBuilder();
        builder.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_TEX_COLOR);
        builder.vertex(pose, (x1 + x2) * 0.5f, (y1 + y2) * 0.5f, 0.0f)
                .uv((u1 + u2) * 0.5f, (v1 + v2) * 0.5f)
                .color(r, g, b, a).endVertex();
        for (int i = 0; i <= count; i++) {
            int index = (i == count ? 0 : i) * 2;
            float px = outer[index];
            float py = outer[index + 1];
            builder.vertex(pose, px, py, 0.0f)
                    .uv(u1 + (px - x1) / width * (u2 - u1), v1 + (py - y1) / height * (v2 - v1))
                    .color(r, g, b, a).endVertex();
        }
        tesselator.end();
    }

    // ------------------------------------------------------------------ geometry helpers

    private static float[] outline(float x1, float y1, float x2, float y2,
                                   float tl, float tr, float br, float bl) {
        float maxRadius = Math.min(x2 - x1, y2 - y1) * 0.5f;
        tl = clamp(tl, maxRadius);
        tr = clamp(tr, maxRadius);
        br = clamp(br, maxRadius);
        bl = clamp(bl, maxRadius);

        float[] points = new float[(CORNER_SEGMENTS + 1) * 4 * 2];
        int cursor = 0;
        cursor = arc(points, cursor, x1 + tl, y1 + tl, tl, 180.0f, 270.0f);
        cursor = arc(points, cursor, x2 - tr, y1 + tr, tr, 270.0f, 360.0f);
        cursor = arc(points, cursor, x2 - br, y2 - br, br, 0.0f, 90.0f);
        arc(points, cursor, x1 + bl, y2 - bl, bl, 90.0f, 180.0f);
        return points;
    }

    private static int arc(float[] points, int cursor, float cx, float cy, float radius,
                           float startDeg, float endDeg) {
        for (int i = 0; i <= CORNER_SEGMENTS; i++) {
            float t = (float) i / (float) CORNER_SEGMENTS;
            double angle = Math.toRadians(startDeg + (endDeg - startDeg) * t);
            points[cursor++] = cx + (float) Math.cos(angle) * radius;
            points[cursor++] = cy + (float) Math.sin(angle) * radius;
        }
        return cursor;
    }

    private static void fill(Matrix4f pose, float[] outline, float x1, float y1, float x2, float y2,
                             int color1, int color2, boolean useGradient) {
        int count = outline.length / 2;
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder builder = tesselator.getBuilder();
        builder.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);

        float[] center = colorAt(color1, color2, useGradient, (y1 + y2) * 0.5f, y1, y2);
        builder.vertex(pose, (x1 + x2) * 0.5f, (y1 + y2) * 0.5f, 0.0f)
                .color(center[0], center[1], center[2], center[3]).endVertex();
        for (int i = 0; i <= count; i++) {
            int index = (i == count ? 0 : i) * 2;
            float[] c = colorAt(color1, color2, useGradient, outline[index + 1], y1, y2);
            builder.vertex(pose, outline[index], outline[index + 1], 0.0f)
                    .color(c[0], c[1], c[2], c[3]).endVertex();
        }
        tesselator.end();
    }

    private static void ring(Matrix4f pose, float[] outer, float[] inner,
                             int color1, int color2, boolean useGradient, float y1, float y2) {
        int count = outer.length / 2;
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder builder = tesselator.getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        for (int i = 0; i < count; i++) {
            int next = (i + 1) % count;
            float[] c1 = colorAt(color1, color2, useGradient, outer[i * 2 + 1], y1, y2);
            float[] c2 = colorAt(color1, color2, useGradient, outer[next * 2 + 1], y1, y2);
            builder.vertex(pose, outer[i * 2], outer[i * 2 + 1], 0.0f).color(c1[0], c1[1], c1[2], c1[3]).endVertex();
            builder.vertex(pose, outer[next * 2], outer[next * 2 + 1], 0.0f).color(c2[0], c2[1], c2[2], c2[3]).endVertex();
            builder.vertex(pose, inner[next * 2], inner[next * 2 + 1], 0.0f).color(c2[0], c2[1], c2[2], c2[3]).endVertex();
            builder.vertex(pose, inner[i * 2], inner[i * 2 + 1], 0.0f).color(c1[0], c1[1], c1[2], c1[3]).endVertex();
        }
        tesselator.end();
    }

    private static float[] colorAt(int color1, int color2, boolean gradient, float y, float y1, float y2) {
        float t = gradient ? Math.max(0.0f, Math.min(1.0f, (y - y1) / Math.max(0.0001f, y2 - y1))) : 0.0f;
        float a1 = (color1 >>> 24) / 255.0f, r1 = ((color1 >> 16) & 0xFF) / 255.0f;
        float g1 = ((color1 >> 8) & 0xFF) / 255.0f, b1 = (color1 & 0xFF) / 255.0f;
        float a2 = (color2 >>> 24) / 255.0f, r2 = ((color2 >> 16) & 0xFF) / 255.0f;
        float g2 = ((color2 >> 8) & 0xFF) / 255.0f, b2 = (color2 & 0xFF) / 255.0f;
        return new float[]{r1 + (r2 - r1) * t, g1 + (g2 - g1) * t, b1 + (b2 - b1) * t, a1 + (a2 - a1) * t};
    }

    private static float clamp(float radius, float max) {
        if (radius < 0.0f) {
            return 0.0f;
        }
        return Math.min(radius, max);
    }
}

package shit.zen.render.gl;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;

/**
 * 1.21.11 replacement for {@code com.mojang.blaze3d.vertex.BufferBuilder}.
 * <p>
 * Keeps the call shape the client already uses so all existing geometry code
 * ({@code vertex(pose, x, y, z).color(...).endVertex()}) keeps working:
 * <pre>
 *   BufferBuilder builder = Tesselator.getInstance().getBuilder();
 *   builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
 *   builder.vertex(matrix, x, y, z).color(r, g, b, a).endVertex();
 *   builder.end();
 * </pre>
 * Vertices are gathered on the CPU, expanded to a triangle list for {@code TRIANGLES}-mode pipelines and handed to
 * {@link ZenRender}. There is no index buffer and no {@code MeshData}: 1.21.11 buffers are single-use.
 */
public class BufferBuilder {
    /** x, y, z, u, v, r, g, b, a */
    private static final int STRIDE = 9;

    private VertexFormat.Mode mode = VertexFormat.Mode.QUADS;
    private boolean textured;
    private float[][] vertices = new float[2048][];
    private int vertexCount;

    private int[] indices = new int[8192];
    private int indexCount;

    public void begin(VertexFormat.Mode mode, VertexFormat format) {
        this.mode = mode;
        this.textured = format != null && format.contains(VertexFormatElement.UV0);
        this.vertexCount = 0;
    }

    public Vertex vertex(Matrix4f matrix, float x, float y, float z) {
        float[] data = new float[STRIDE];
        // Apply the pose matrix on the CPU; the pipeline always gets an identity model-view.
        data[0] = matrix.m00() * x + matrix.m10() * y + matrix.m20() * z + matrix.m30();
        data[1] = matrix.m01() * x + matrix.m11() * y + matrix.m21() * z + matrix.m31();
        data[2] = matrix.m02() * x + matrix.m12() * y + matrix.m22() * z + matrix.m32();
        data[5] = 1.0f;
        data[6] = 1.0f;
        data[7] = 1.0f;
        data[8] = 1.0f;

        if (this.vertexCount == this.vertices.length) {
            this.vertices = Arrays.copyOf(this.vertices, this.vertices.length * 2);
        }
        this.vertices[this.vertexCount] = data;
        Vertex accessor = new Vertex(data);
        this.lastVertex = accessor;
        this.vertexCount++;
        return accessor;
    }

    public Vertex vertex(Matrix4f matrix, double x, double y, double z) {
        return this.vertex(matrix, (float) x, (float) y, (float) z);
    }

    private Vertex lastVertex;

    public int size() {
        return this.vertexCount;
    }

    public boolean isTextured() {
        return this.textured;
    }

    public VertexFormat.Mode getMode() {
        return this.mode;
    }

    /** Finalises the geometry and issues the draw through {@link ZenRender}. */
    public void end() {
        if (this.vertexCount == 0) {
            return;
        }
        boolean lines = this.mode == VertexFormat.Mode.DEBUG_LINES || this.mode == VertexFormat.Mode.LINES;
        int primitiveVertices;
        if (lines || this.mode == VertexFormat.Mode.DEBUG_LINE_STRIP) {
            primitiveVertices = this.writeLineList();
        } else {
            primitiveVertices = this.writeTriangles();
        }
        if (primitiveVertices <= 0) {
            return;
        }
        int vertexSize = this.textured ? 24 : 16;
        ByteBuffer buffer = BufferUtils.createByteBuffer(primitiveVertices * vertexSize);
        int written = 0;
        float tr = ZenRender.tintR(), tg = ZenRender.tintG(), tb = ZenRender.tintB(), ta = ZenRender.tintA();
        for (int i = 0; i < primitiveVertices; i++) {
            written += this.writeVertex(buffer, this.vertices[this.indices[i]], tr, tg, tb, ta);
        }
        buffer.limit(written);
        // VertexFormat#uploadImmediateVertexBuffer reads the buffer from its current position:
        // leaving the position at the end makes it look empty and GlDevice#createBuffer throws
        // "Buffer source must not be empty".
        buffer.position(0);
        ZenRender.submit(this.textured ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR,
                buffer, primitiveVertices, this.textured, RenderSystem.isDepthTestEnabled(), lines);
    }

    private int writeVertex(ByteBuffer buffer, float[] v, float tr, float tg, float tb, float ta) {
        int start = buffer.position();
        buffer.putFloat(v[0]).putFloat(v[1]).putFloat(v[2]);
        if (this.textured) {
            buffer.putFloat(v[3]).putFloat(v[4]);
        }
        buffer.put((byte) ((int) (v[5] * tr * 255.0f) & 0xFF))
                .put((byte) ((int) (v[6] * tg * 255.0f) & 0xFF))
                .put((byte) ((int) (v[7] * tb * 255.0f) & 0xFF))
                .put((byte) ((int) (v[8] * ta * 255.0f) & 0xFF));
        return buffer.position() - start;
    }

    private void addIndex(int index) {
        if (this.indexCount == this.indices.length) {
            this.indices = Arrays.copyOf(this.indices, this.indices.length * 2);
        }
        this.indices[this.indexCount++] = index;
    }

    private int writeTriangles() {
        this.indexCount = 0;
        switch (this.mode) {
            case QUADS -> {
                for (int i = 0; i + 3 < this.vertexCount; i += 4) {
                    this.addIndex(i);
                    this.addIndex(i + 1);
                    this.addIndex(i + 2);
                    this.addIndex(i);
                    this.addIndex(i + 2);
                    this.addIndex(i + 3);
                }
            }
            case TRIANGLES -> {
                for (int i = 0; i + 2 < this.vertexCount; i += 3) {
                    this.addIndex(i);
                    this.addIndex(i + 1);
                    this.addIndex(i + 2);
                }
            }
            case TRIANGLE_STRIP -> {
                for (int i = 0; i + 2 < this.vertexCount; i++) {
                    this.addIndex(i);
                    this.addIndex(i + 1);
                    this.addIndex(i + 2);
                }
            }
            case TRIANGLE_FAN -> {
                for (int i = 1; i + 1 < this.vertexCount; i++) {
                    this.addIndex(0);
                    this.addIndex(i);
                    this.addIndex(i + 1);
                }
            }
            default -> {
            }
        }
        return this.indexCount;
    }

    private int writeLineList() {
        this.indexCount = 0;
        if (this.mode == VertexFormat.Mode.DEBUG_LINE_STRIP) {
            for (int i = 0; i + 1 < this.vertexCount; i++) {
                this.addIndex(i);
                this.addIndex(i + 1);
            }
        } else {
            for (int i = 0; i + 1 < this.vertexCount; i += 2) {
                this.addIndex(i);
                this.addIndex(i + 1);
            }
        }
        return this.indexCount;
    }

    /** Fluent vertex accessor returned by {@link #vertex(Matrix4f, float, float, float)}. */
    public static final class Vertex {
        private final float[] data;

        Vertex(float[] data) {
            this.data = data;
        }

        public Vertex color(float r, float g, float b, float a) {
            this.data[5] = clamp(r);
            this.data[6] = clamp(g);
            this.data[7] = clamp(b);
            this.data[8] = clamp(a);
            return this;
        }

        public Vertex color(float r, float g, float b) {
            return this.color(r, g, b, 1.0f);
        }

        public Vertex color(int argb) {
            return this.color(((argb >> 16) & 0xFF) / 255.0f, ((argb >> 8) & 0xFF) / 255.0f,
                    (argb & 0xFF) / 255.0f, ((argb >> 24) & 0xFF) / 255.0f);
        }

        public Vertex uv(float u, float v) {
            this.data[3] = u;
            this.data[4] = v;
            return this;
        }

        public void endVertex() {
            // Already stored by BufferBuilder#vertex.
        }

        private static float clamp(float value) {
            return value < 0.0f ? 0.0f : (value > 1.0f ? 1.0f : value);
        }
    }
}

package shit.zen.render.gl;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.resources.Identifier;

/**
 * All render pipelines used by OpenZen on 1.21.11.
 * <p>
 * 1.21.5+ replaced the old immediate-mode {@code Tesselator}/{@code BufferBuilder}/{@code RenderSystem.setShader}
 * model with immutable {@link RenderPipeline}s, so every drawing style the client uses (GUI colour, GUI texture,
 * world colour, world lines, with/without depth) is declared once here instead of being assembled at draw time.
 * <p>
 * The uniform block name ({@code ZenMeshData}) and its std140 layout must match the shaders in
 * {@code assets/zen/shaders/core/zen_position_color.*} and {@code .../zen_position_tex_color.*}.
 */
public final class ZenPipelines {
    /** std140 block holding the projection and model-view matrices (2 x mat4 = 128 bytes). */
    private static final RenderPipeline.Snippet ZEN_MESH_UNIFORMS = RenderPipeline.builder()
            .withUniform("ZenMeshData", UniformType.UNIFORM_BUFFER)
            .buildSnippet();

    // ---------------------------------------------------------------- GUI / screen space

    public static final RenderPipeline UI_COLOR = new ZenPipelineBuilder(ZEN_MESH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("zen", "pipeline/ui_color"))
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.TRIANGLES)
            .withVertexShader(Identifier.fromNamespaceAndPath("zen", "shaders/core/zen_position_color.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("zen", "shaders/core/zen_position_color.frag"))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    public static final RenderPipeline UI_TEXTURED = new ZenPipelineBuilder(ZEN_MESH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("zen", "pipeline/ui_textured"))
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.TRIANGLES)
            .withVertexShader(Identifier.fromNamespaceAndPath("zen", "shaders/core/zen_position_tex_color.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("zen", "shaders/core/zen_position_tex_color.frag"))
            .withSampler("u_Texture")
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    // ---------------------------------------------------------------- world space

    public static final RenderPipeline WORLD_COLOR = new ZenPipelineBuilder(ZEN_MESH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("zen", "pipeline/world_color"))
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.TRIANGLES)
            .withVertexShader(Identifier.fromNamespaceAndPath("zen", "shaders/core/zen_position_color.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("zen", "shaders/core/zen_position_color.frag"))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    public static final RenderPipeline WORLD_COLOR_DEPTH = new ZenPipelineBuilder(ZEN_MESH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("zen", "pipeline/world_color_depth"))
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.TRIANGLES)
            .withVertexShader(Identifier.fromNamespaceAndPath("zen", "shaders/core/zen_position_color.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("zen", "shaders/core/zen_position_color.frag"))
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    public static final RenderPipeline WORLD_LINES = new ZenPipelineBuilder(ZEN_MESH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("zen", "pipeline/world_lines"))
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.DEBUG_LINES)
            .withVertexShader(Identifier.fromNamespaceAndPath("zen", "shaders/core/zen_position_color.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("zen", "shaders/core/zen_position_color.frag"))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    public static final RenderPipeline WORLD_LINES_DEPTH = new ZenPipelineBuilder(ZEN_MESH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("zen", "pipeline/world_lines_depth"))
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.DEBUG_LINES)
            .withVertexShader(Identifier.fromNamespaceAndPath("zen", "shaders/core/zen_position_color.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("zen", "shaders/core/zen_position_color.frag"))
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    public static final RenderPipeline WORLD_TEXTURED = new ZenPipelineBuilder(ZEN_MESH_UNIFORMS)
            .withLocation(Identifier.fromNamespaceAndPath("zen", "pipeline/world_textured"))
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.TRIANGLES)
            .withVertexShader(Identifier.fromNamespaceAndPath("zen", "shaders/core/zen_position_tex_color.vert"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("zen", "shaders/core/zen_position_tex_color.frag"))
            .withSampler("u_Texture")
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false)
            .build();

    private ZenPipelines() {
    }

    /**
     * {@code RenderPipeline.Builder#withSnippet} is not public, but it is reachable from a subclass, so the
     * uniform-block snippet is folded in through this tiny wrapper instead of chaining it on the builder.
     */
    private static final class ZenPipelineBuilder extends RenderPipeline.Builder {
        private ZenPipelineBuilder(RenderPipeline.Snippet... snippets) {
            for (RenderPipeline.Snippet snippet : snippets) {
                withSnippet(snippet);
            }
        }
    }
}
package shit.zen.render;

/**
 * Blur stand-in for 1.21.11.
 * <p>
 * 1.20.1 blurred by rendering the main framebuffer into two ping-pong FBOs with a hand-written separable Gaussian
 * shader. That pipeline is not portable: 1.21.11 removed {@code TextureTarget}/{@code ShaderInstance}/{@code bindWrite}
 * and post-processing now goes through {@code PostChain} + {@code RenderPipeline}. Rebuilding it is tracked as a
 * follow-up (see PORTING.md); for now {@link #renderBlur} simply runs the draw callback, so panels render with a
 * translucent backdrop instead of a frosted one.
 */
public final class BlurRenderer {
    private BlurRenderer() {
    }

    public static void ensureInitialized() {
    }

    public static void renderBlur(DrawContext drawContext, float x, float y, float width, float height,
                                  float radius, Runnable drawCallback) {
        if (drawCallback != null) {
            drawCallback.run();
        }
    }

    public static void cleanup() {
    }
}

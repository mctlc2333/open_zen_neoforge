package shit.zen.render.gl;

/**
 * 1.21.11 stand-in for {@code com.mojang.blaze3d.vertex.Tesselator}.
 * <p>
 * Vanilla removed the shared immediate-mode tessellator in 1.21.5. The client code only ever used
 * {@code Tesselator.getInstance().getBuilder()} + {@code end()}, which this shim reproduces.
 */
public final class Tesselator {
    private static final Tesselator INSTANCE = new Tesselator();

    private final BufferBuilder builder = new BufferBuilder();

    private Tesselator() {
    }

    public static Tesselator getInstance() {
        return INSTANCE;
    }

    public BufferBuilder getBuilder() {
        return this.builder;
    }

    /** Flushes the current builder (upload + draw). */
    public void end() {
        this.builder.end();
    }
}

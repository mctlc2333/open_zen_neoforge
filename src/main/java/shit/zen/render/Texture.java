package shit.zen.render;

import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.AbstractTexture;

/**
 * Thin wrapper around a 1.21.11 {@link GpuTextureView} + {@link GpuSampler}.
 * <p>
 * On 1.20.1 the client passed raw GL texture ids around; 1.21.11 has no raw GL handles, so every texture used by
 * the renderer is represented by this object and bound to a {@code RenderPass} through
 * {@link shit.zen.render.gl.ZenRender#bindTexture(Texture)}.
 */
public final class Texture {
    private final GpuTextureView view;
    private final GpuSampler sampler;
    private final int width;
    private final int height;

    public Texture(GpuTextureView view, GpuSampler sampler, int width, int height) {
        this.view = view;
        this.sampler = sampler;
        this.width = width;
        this.height = height;
    }

    public Texture(AbstractTexture abstractTexture) {
        this(abstractTexture.getTextureView(), abstractTexture.getSampler(),
                abstractTexture.getTexture() != null ? abstractTexture.getTexture().getWidth(0) : 64,
                abstractTexture.getTexture() != null ? abstractTexture.getTexture().getHeight(0) : 64);
    }

    public GpuTextureView getView() {
        return this.view;
    }

    public GpuSampler getSampler() {
        return this.sampler;
    }

    public int getWidth() {
        return this.width;
    }

    public int getHeight() {
        return this.height;
    }

    public boolean isReady() {
        return this.view != null;
    }

    /** GPU textures are owned by whoever created them; this only drops our reference. */
    public void close() {
    }
}

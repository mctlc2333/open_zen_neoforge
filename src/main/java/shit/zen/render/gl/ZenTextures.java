package shit.zen.render.gl;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import shit.zen.render.Texture;

/**
 * Texture creation helpers for 1.21.11.
 * <p>
 * Everything is created straight through {@code GpuDevice} so no {@code TextureManager} bookkeeping (and no raw
 * GL texture ids) is required for OpenZen's own atlases, remote images and framebuffer copies.
 */
public final class ZenTextures {
    private static final AtomicInteger COUNTER = new AtomicInteger();

    private ZenTextures() {
    }

    public static Texture createFromPng(byte[] pngBytes, boolean linearFilter) {
        try {
            NativeImage image = NativeImage.read(new ByteArrayInputStream(pngBytes));
            return create(image, linearFilter);
        } catch (IOException exception) {
            return null;
        }
    }

    public static Texture createFromBufferedImage(BufferedImage source, boolean linearFilter) {
        int width = source.getWidth();
        int height = source.getHeight();
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, width, height, false);
        int[] pixels = source.getRGB(0, 0, width, height, null, 0, width);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int argb = pixels[y * width + x];
                image.setPixel(x, y, argb);
            }
        }
        return create(image, linearFilter);
    }

    public static Texture create(NativeImage image, boolean linearFilter) {
        int width = image.getWidth();
        int height = image.getHeight();
        GpuTexture gpuTexture = RenderSystem.getDevice().createTexture(
                () -> "zen/texture-" + COUNTER.incrementAndGet(),
                GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                TextureFormat.RGBA8,
                width, height, 1, 1);
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(gpuTexture, image);
        image.close();

        GpuTextureView view = RenderSystem.getDevice().createTextureView(gpuTexture);
        var sampler = linearFilter
                ? RenderSystem.getSamplerCache().getClampToEdge(com.mojang.blaze3d.textures.FilterMode.LINEAR)
                : RenderSystem.getSamplerCache().getClampToEdge(com.mojang.blaze3d.textures.FilterMode.NEAREST);
        return new Texture(view, sampler, width, height);
    }

    public static Texture createFromStream(InputStream stream, boolean linearFilter) {
        try (InputStream in = stream) {
            return createFromPng(in.readAllBytes(), linearFilter);
        } catch (IOException exception) {
            return null;
        }
    }

    /** Resolves a vanilla (resource-pack) texture through the texture manager. */
    public static Texture resolveGameTexture(Identifier location) {
        if (location == null) {
            return null;
        }
        AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(location);
        if (texture == null || texture.getTextureView() == null) {
            return null;
        }
        return new Texture(texture);
    }

    private static Texture white;

    /** 1x1 opaque white texture, used as the neutral sampler for untextured draws. */
    public static Texture createWhite() {
        if (white != null) {
            return white;
        }
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, 1, 1, false);
        image.setPixel(0, 0, 0xFFFFFFFF);
        white = create(image, false);
        return white;
    }
}

package shit.zen.utils.render;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import lombok.Generated;
import shit.zen.manager.ConfigManager;
import shit.zen.render.Texture;
import shit.zen.render.gl.ZenTextures;

/**
 * Loads PNG assets out of the config directory for the HUD modules.
 * <p>
 * 1.21.11: returns a {@link Texture} (a {@code GpuTextureView}/{@code GpuSampler} pair) instead of a
 * {@code DynamicTexture}, since textures are no longer identified by a raw GL id.
 */
public final class TextureUtil {
    private static final Map<String, Texture> textureCache = new HashMap<>();

    public static Texture loadTexture(String fileName) {
        File file = new File(ConfigManager.CONFIG_DIR, fileName);
        if (!file.exists()) {
            System.out.println("Failed to find target file: " + fileName);
            return getMissingTexture();
        }
        Texture texture = textureCache.get(fileName);
        if (texture == null) {
            try (FileInputStream stream = new FileInputStream(file)) {
                texture = ZenTextures.createFromPng(stream.readAllBytes(), true);
                textureCache.put(fileName, texture);
            } catch (java.io.IOException ioException) {
                return getMissingTexture();
            }
        }
        return texture;
    }

    private static Texture getMissingTexture() {
        Texture texture = textureCache.get("__missing_texture__");
        if (texture == null) {
            BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, 0xFFFF00FF);
            image.setRGB(1, 0, 0xFF000000);
            image.setRGB(0, 1, 0xFF000000);
            image.setRGB(1, 1, 0xFFFF00FF);
            texture = ZenTextures.createFromBufferedImage(image, false);
            textureCache.put("__missing_texture__", texture);
        }
        return texture;
    }

    public static HashMap<String, String> parseQueryString(String queryString) {
        HashMap<String, String> result = new HashMap<>();
        if (queryString == null) {
            return result;
        }
        for (String pair : queryString.split("&")) {
            int equalsIndex = pair.indexOf(61);
            if (equalsIndex != -1) {
                result.put(URLDecoder.decode(pair.substring(0, equalsIndex), StandardCharsets.UTF_8),
                        URLDecoder.decode(pair.substring(equalsIndex + 1), StandardCharsets.UTF_8));
                continue;
            }
            result.put(URLDecoder.decode(pair, StandardCharsets.UTF_8), "");
        }
        return result;
    }

    @Generated
    private TextureUtil() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }
}

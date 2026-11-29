package shit.zen.render;

import net.minecraft.resources.Identifier;

/**
 * 1.21.11 identifier holder used by the runtime texture cache.
 * <p>
 * Names are only used as cache keys now: the actual GPU texture is created by
 * {@link shit.zen.render.gl.ZenTextures} and kept in this wrapper's {@link Texture}, so nothing has to be registered
 * with the vanilla {@code TextureManager}.
 */
public class ResourceLocationWrapper {
    private static final String PREFIX = "zen:";

    private final Identifier location;
    private Texture texture;

    public ResourceLocationWrapper(String path) {
        this.location = Identifier.tryParse(PREFIX + sanitizePath(path));
    }

    public ResourceLocationWrapper(Identifier location) {
        this.location = location;
    }

    static String sanitizePath(String path) {
        StringBuilder builder = new StringBuilder();
        for (char c : path.toLowerCase().toCharArray()) {
            if (c == ':' || Identifier.isAllowedInIdentifier(c)) {
                builder.append(c);
            }
        }
        return builder.toString();
    }

    public Identifier get() {
        return this.location;
    }

    public Texture getTexture() {
        return this.texture;
    }

    public void setTexture(Texture texture) {
        this.texture = texture;
    }

    @Override
    public String toString() {
        return String.valueOf(this.location);
    }
}

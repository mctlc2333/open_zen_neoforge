package shit.zen.render;

import it.unimi.dsi.fastutil.chars.Char2ObjectArrayMap;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import net.minecraft.resources.Identifier;
import shit.zen.render.gl.ZenTextures;

/**
 * One font atlas page (glyphs for a contiguous char range baked into a single image).
 * <p>
 * 1.21.11: the atlas image is uploaded with {@link ZenTextures#createFromBufferedImage} and kept as a
 * {@link Texture}; the previous code fumbled a raw pixel pointer through reflection and {@code DynamicTexture#upload},
 * neither of which exists any more. The {@code Identifier} is retained only as a stable cache key / debug label.
 */
class GlyphPage {
    final char startChar;
    final char endChar;
    final Font font;
    /** Optional second face used per character when {@link #font} has no glyph for it (CJK support). */
    final Font fallbackFont;
    final Identifier textureLocation;
    final int padding;
    private final Char2ObjectArrayMap<Glyph> glyphMap = new Char2ObjectArrayMap<>();
    int imageWidth;
    int imageHeight;
    boolean uploaded = false;
    Texture texture;

    public GlyphPage(char startChar, char endChar, Font font, Identifier textureLocation, int padding) {
        this(startChar, endChar, font, textureLocation, padding, null);
    }

    public GlyphPage(char startChar, char endChar, Font font, Identifier textureLocation, int padding, Font fallbackFont) {
        this.startChar = startChar;
        this.endChar = endChar;
        this.font = font;
        this.fallbackFont = fallbackFont;
        this.textureLocation = textureLocation;
        this.padding = padding;
    }

    public Glyph getGlyph(char c) {
        if (!this.uploaded) {
            this.buildAtlas();
        }
        return this.glyphMap.get(c);
    }

    public void reset() {
        if (this.texture != null) {
            this.texture.close();
            this.texture = null;
        }
        this.glyphMap.clear();
        this.imageWidth = -1;
        this.imageHeight = -1;
        this.uploaded = false;
    }

    public boolean contains(char c) {
        return c >= this.startChar && c < this.endChar;
    }

    private Font getFontForChar(char c) {
        if (this.font.canDisplay(c)) {
            return this.font;
        }
        if (this.fallbackFont != null && this.fallbackFont.canDisplay(c)) {
            return this.fallbackFont;
        }
        return this.font;
    }

    public void buildAtlas() {
        if (this.uploaded) {
            return;
        }
        int total = this.endChar - this.startChar - 1;
        int columns = (int) (Math.ceil(Math.sqrt(total)) * 1.5);
        this.glyphMap.clear();
        int index = 0;
        int colCount = 0;
        int maxWidth = 0;
        int maxHeight = 0;
        int curX = 0;
        int curY = 0;
        int rowHeight = 0;
        ArrayList<Glyph> glyphs = new ArrayList<>();
        AffineTransform affineTransform = new AffineTransform();
        FontRenderContext fontRenderContext = new FontRenderContext(affineTransform, true, false);
        while (index <= total) {
            char c = (char) (this.startChar + index);
            Font font = this.getFontForChar(c);
            Rectangle2D bounds = font.getStringBounds(String.valueOf(c), fontRenderContext);
            int width = (int) Math.ceil(bounds.getWidth());
            int height = (int) Math.ceil(bounds.getHeight());
            ++index;
            maxWidth = Math.max(maxWidth, curX + width);
            maxHeight = Math.max(maxHeight, curY + height);
            if (colCount >= columns) {
                curX = 0;
                curY += rowHeight + this.padding;
                colCount = 0;
                rowHeight = 0;
            }
            rowHeight = Math.max(rowHeight, height);
            glyphs.add(new Glyph(curX, curY, width, height, c, this));
            curX += width + this.padding;
            ++colCount;
        }
        BufferedImage atlasImage = new BufferedImage(
                Math.max(maxWidth + this.padding, 1),
                Math.max(maxHeight + this.padding, 1), BufferedImage.TYPE_INT_ARGB);
        this.imageWidth = atlasImage.getWidth();
        this.imageHeight = atlasImage.getHeight();
        Graphics2D graphics = atlasImage.createGraphics();
        graphics.setColor(new Color(255, 255, 255, 1));
        graphics.fillRect(0, 0, this.imageWidth, this.imageHeight);
        graphics.setColor(Color.WHITE);
        graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_GASP);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        for (Glyph glyph : glyphs) {
            graphics.setFont(this.getFontForChar(glyph.value()));
            FontMetrics fontMetrics = graphics.getFontMetrics();
            graphics.drawString(String.valueOf(glyph.value()), glyph.u(), glyph.v() + fontMetrics.getAscent());
            this.glyphMap.put(glyph.value(), glyph);
        }
        graphics.dispose();
        this.uploadTexture(atlasImage);
        this.uploaded = true;
    }

    private void uploadTexture(BufferedImage source) {
        try {
            this.texture = ZenTextures.createFromBufferedImage(source, true);
        } catch (Throwable throwable) {
            this.texture = null;
            throwable.printStackTrace();
        }
    }
}

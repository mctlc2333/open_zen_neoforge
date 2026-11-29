package shit.zen.render;

import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import shit.zen.ClientBase;
import shit.zen.render.gl.RenderSystem;
import shit.zen.render.gl.ZenRender;

/**
 * GUI drawing entry point.
 * <p>
 * 1.20.1 reset a pile of global GL state before every GUI consumer ({@code pixelStore}, {@code blendFunc},
 * {@code colorMask}, ...). None of that exists in 1.21.11 - the pipeline declares its own state - so the reset is
 * now just "drop the OpenZen tint / scissor / texture bindings and switch to the GUI projection".
 */
public class Renderer extends ClientBase {
    private static float guiScale = 1.0f;
    private static boolean verified = false;
    private static DrawContext currentCanvas;

    public static DrawContext getCanvas() {
        return currentCanvas;
    }

    public static float getGuiScale() {
        return guiScale;
    }

    public static void verify() {
        verified = true;
    }

    public static void updateGuiScale() {
        setGuiScale((float) mc.getWindow().getGuiScale());
    }

    public static void setGuiScale(float scale) {
        RenderSystem.assertOnRenderThread();
        guiScale = scale;
        verify();
    }

    public static void resetPixelStore() {
        // No pixel-store state exists in 1.21.11.
    }

    public static void resetRenderState() {
        RenderSystem.assertOnRenderThread();
        RenderSystem.enableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableScissor();
        ZenRender.resetTint();
        ZenRender.clearScissor();
        ZenRender.bindTexture(null);
    }

    public static void render(GuiGraphics guiGraphics, Consumer<DrawContext> consumer) {
        verify();
        if (currentCanvas != null) {
            consumer.accept(currentCanvas);
            return;
        }
        ZenRender.useGuiSpace();

        resetPixelStore();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();

        DrawContext drawContext = new DrawContext(guiGraphics);
        DrawContext previousCanvas = currentCanvas;
        currentCanvas = drawContext;
        try {
            consumer.accept(drawContext);
        } finally {
            currentCanvas = previousCanvas;
            drawContext.clearClipStack();
        }
        resetRenderState();
    }

    public static void renderConsumer(Consumer<DrawContext> consumer) {
        if (currentCanvas != null) {
            consumer.accept(currentCanvas);
            return;
        }
        render(null, consumer);
    }

    public static void setGuiScaleVerified(float scale) {
        setGuiScale(scale);
    }
}

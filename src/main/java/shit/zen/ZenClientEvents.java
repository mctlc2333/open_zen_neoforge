package shit.zen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import shit.zen.event.impl.GlRenderEvent;
import shit.zen.event.impl.KeyEvent;
import shit.zen.event.impl.PostMotionEvent;
import shit.zen.event.impl.Render2DEvent;
import shit.zen.event.impl.TickEvent;
import shit.zen.render.Renderer;
import shit.zen.render.gl.ZenRender;

/**
 * NeoForge-side bridge for the events that used to be produced exclusively by ASM patches.
 *
 * <p>Becomes inert the moment an ASM hook fires (see {@link ZenHooks}), so the two paths can coexist:
 * a runtime where every patch applied behaves exactly like the 1.20.1 build, and a runtime where the
 * patch agent is missing/partially applied still gets a ticking, rendering client.
 */
public final class ZenClientEvents {
    private ZenClientEvents() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ZenHooks.eventBridgeActive = true;
        if (!ZenHooks.bridgeShouldFire() || !ZenClient.isReady()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        ZenClient.getInstance().getEventBus().call(new TickEvent());
        ZenClient.getInstance().getEventBus().call(new PostMotionEvent());
    }

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        if (!ZenHooks.bridgeShouldFire() || !ZenClient.isReady()) {
            return;
        }
        ZenClient.getInstance().getEventBus().call(new KeyEvent(event.getKey(), event.getAction() != 0));
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        ZenHooks.eventBridgeActive = true;
        if (!ZenHooks.bridgeShouldFire() || !ZenClient.isReady()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        ZenClient.getInstance().getEventBus().call(new Render2DEvent(graphics.pose(), graphics, partialTick));
        ZenRender.push(graphics.pose());
        try {
            Renderer.render(graphics, drawContext -> ZenClient.getInstance().getEventBus()
                    .call(new GlRenderEvent(graphics, graphics.pose(), drawContext)));
        } finally {
            ZenRender.pop(graphics.pose());
        }
    }
}

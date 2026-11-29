package shit.zen.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Overwrite;
import asm.patchify.annotation.Patch;
import asm.patchify.annotation.WrapInvoke;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import shit.zen.ZenClient;
import shit.zen.ZenHooks;
import shit.zen.asm.Invocation;
import shit.zen.event.impl.GlRenderEvent;
import shit.zen.event.impl.Render2DEvent;
import shit.zen.modules.impl.render.AspectRatio;
import shit.zen.modules.impl.render.FullBright;
import shit.zen.modules.impl.render.NoHurtCam;
import shit.zen.render.Renderer;
import shit.zen.utils.misc.ReflectionUtil;

@Patch(GameRenderer.class)
public class GameRendererPatch {
    @Overwrite(method = "getNightVisionScale", desc = "(Lnet/minecraft/world/entity/LivingEntity;F)F")
    public static float overwriteGetNightVisionScale(LivingEntity entity, float partial) {
        if (FullBright.INSTANCE != null && FullBright.INSTANCE.isEnabled()) {
            return FullBright.INSTANCE.brightnessSetting.getValue().floatValue() / 100.0f;
        }
        return entity.hasEffect(MobEffects.NIGHT_VISION) ? 1.0f : 0.0f;
    }

    @Inject(
            method = "render",
            desc = "(Lnet/minecraft/client/DeltaTracker;Z)V",
            at = @At(value = At.Type.AFTER_INVOKE, method = "net/minecraft/client/gui/Gui/render", desc = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V")
    )
    public static void onRender(GameRenderer gameRenderer, net.minecraft.client.DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo callbackInfo) {
        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);
        ZenHooks.asmHooksActive = true;
        GuiGraphics graphics = new GuiGraphics(gameRenderer.getMinecraft(),
                new net.minecraft.client.gui.render.state.GuiRenderState(),
                gameRenderer.getMinecraft().getWindow().getGuiScaledWidth(),
                gameRenderer.getMinecraft().getWindow().getGuiScaledHeight());
        Render2DEvent event = new Render2DEvent(graphics.pose(), graphics, partialTick);
        if (ZenClient.isReady()) {
            ZenClient.getInstance().getEventBus().call(event);
            shit.zen.render.gl.ZenRender.push(graphics.pose());
            Renderer.render(graphics, glEvent -> {
                GlRenderEvent glRender = new GlRenderEvent(graphics, graphics.pose(), glEvent);
                ZenClient.getInstance().getEventBus().call(glRender);
            });
            shit.zen.render.gl.ZenRender.pop(graphics.pose());
        }
    }

    @WrapInvoke(
            method = "getProjectionMatrix",
            desc = "(F)Lorg/joml/Matrix4f;",
            target = "org/joml/Matrix4f/setPerspective",
            targetDesc = "(FFFF)Lorg/joml/Matrix4f;"
    )
    public static Matrix4f onGetProjectionMatrix(GameRenderer gameRenderer, float fov, Invocation<GameRenderer, Matrix4f> original) throws Exception {
        if (!ZenClient.isReady() || AspectRatio.INSTANCE == null || !AspectRatio.INSTANCE.isEnabled()) {
            return original.call();
        }
        PoseStack poseStack = new PoseStack();
        poseStack.last().pose().identity();
        float zoom = (Float) ReflectionUtil.getStaticField(gameRenderer, "zoom", "net/minecraft/client/renderer/GameRenderer");
        float zoomX = (Float) ReflectionUtil.getStaticField(gameRenderer, "zoomX", "net/minecraft/client/renderer/GameRenderer");
        float zoomY = (Float) ReflectionUtil.getStaticField(gameRenderer, "zoomY", "net/minecraft/client/renderer/GameRenderer");
        if (zoom != 1.0f) {
            shit.zen.render.gl.ZenRender.translate(poseStack, (float)(zoomX), (float)(-zoomY));
            shit.zen.render.gl.ZenRender.scale(poseStack, (float)(zoom), (float)(zoom));
        }
        poseStack.last().pose().mul(new Matrix4f().setPerspective(
                fov * (float) (Math.PI / 180.0),
                AspectRatio.INSTANCE.ratioSetting.getValue().floatValue(),
                0.05f,
                gameRenderer.getDepthFar()));
        return poseStack.last().pose();
    }

    @Inject(method = "bobHurt", desc = "(Lcom/mojang/blaze3d/vertex/PoseStack;F)V", at = @At(At.Type.HEAD))
    public static void onBobHurt(GameRenderer gameRenderer, PoseStack poseStack, float partial, CallbackInfo callbackInfo) {
        if (ZenClient.isReady() && NoHurtCam.INSTANCE != null && NoHurtCam.INSTANCE.isEnabled()) {
            callbackInfo.cancel();
        }
    }
}

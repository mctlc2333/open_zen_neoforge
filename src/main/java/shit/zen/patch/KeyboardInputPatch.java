package shit.zen.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.phys.Vec2;
import shit.zen.ZenClient;
import shit.zen.event.impl.StrafeEvent;

/**
 * Fires {@link StrafeEvent} once per frame after the keyboard input has been sampled.
 *
 * <p>1.20.1 wrote {@code forwardImpulse}/{@code leftImpulse}/{@code jumping} directly on
 * {@code KeyboardInput}. 1.21.11 split that into a {@code ClientInput} base holding the immutable
 * {@code keyPresses} record plus a mutable {@link Vec2} {@code moveVector} (x = strafe, y = forward),
 * and the old fields no longer exist. The hook therefore rewrites {@code moveVector} instead; the
 * sneak scaling that used to be applied to the impulses is applied to the vector.
 */
@Patch(KeyboardInput.class)
public class KeyboardInputPatch {
    @Inject(method = "tick", desc = "()V", at = @At(At.Type.TAIL))
    public static void onTick(KeyboardInput input, CallbackInfo callbackInfo) {
        if (!ZenClient.isReady() || input.moveVector == null) {
            return;
        }
        float forward = input.moveVector.y;
        float strafe = input.moveVector.x;
        boolean jumping = input.keyPresses.jump();

        StrafeEvent event = new StrafeEvent(forward, strafe, jumping);
        ZenClient.getInstance().getEventBus().call(event);

        float newForward = event.getForward();
        float newStrafe = event.getStrafe();
        if (input.keyPresses.shift()) {
            newStrafe = (float) (newStrafe * 0.3);
            newForward = (float) (newForward * 0.3);
        }
        input.moveVector = new Vec2(newStrafe, newForward);
    }
}

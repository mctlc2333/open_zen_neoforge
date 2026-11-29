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
 * {@code keyPresses} record plus a <b>protected</b> {@link Vec2} field {@code moveVector}
 * (x = strafe, y = forward). Reads go through the public {@code getMoveVector()}; the write is done
 * reflectively because the field has no setter and is not reachable from outside its package.
 * The sneak scaling that used to be applied to the impulses is applied to the vector.
 */
@Patch(KeyboardInput.class)
public class KeyboardInputPatch {
    @Inject(method = "tick", desc = "()V", at = @At(At.Type.TAIL))
    public static void onTick(KeyboardInput input, CallbackInfo callbackInfo) {
        if (!ZenClient.isReady()) {
            return;
        }
        Vec2 move = input.getMoveVector();
        if (move == null) {
            return;
        }
        float forward = move.y;
        float strafe = move.x;
        boolean jumping = input.keyPresses.jump();

        StrafeEvent event = new StrafeEvent(forward, strafe, jumping);
        ZenClient.getInstance().getEventBus().call(event);

        float newForward = event.getForward();
        float newStrafe = event.getStrafe();
        if (input.keyPresses.shift()) {
            newStrafe = (float) (newStrafe * 0.3);
            newForward = (float) (newForward * 0.3);
        }
        KeyboardInputPatch.setMoveVector(input, new Vec2(newStrafe, newForward));
    }

    private static void setMoveVector(KeyboardInput input, Vec2 value) {
        try {
            java.lang.reflect.Field field = net.minecraft.client.player.ClientInput.class.getDeclaredField("moveVector");
            field.setAccessible(true);
            field.set(input, value);
        } catch (Throwable ignored) {
            // The vector is purely cosmetic for a single frame; never break the tick because of it.
        }
    }
}
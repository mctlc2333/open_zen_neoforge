package shit.zen.patch;

import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import net.minecraft.client.KeyboardHandler;
import shit.zen.ZenClient;

/**
 * Re-emits raw key presses on Zen's internal event bus.
 *
 * <p>1.21.11 collapsed {@code keyPress(long window, int key, int scancode, int action, int modifiers)} into
 * {@code keyPress(long window, int action, KeyEvent event)}: the key/scancode/modifiers triple now travels in
 * {@link net.minecraft.client.input.KeyEvent}. Note the name clash with Zen's own event type - the vanilla one is
 * always referenced fully qualified below.
 */
@Patch(KeyboardHandler.class)
public class KeyboardHandlerPatch {
    @Inject(method = "keyPress", desc = "(JILnet/minecraft/client/input/KeyEvent;)V")
    public static void onKeyPress(KeyboardHandler handler, long window, int action,
                                  net.minecraft.client.input.KeyEvent keyEvent, CallbackInfo callbackInfo) {
        if (handler == null || !ZenClient.isReady()) return;
        shit.zen.event.impl.KeyEvent event = new shit.zen.event.impl.KeyEvent(keyEvent.key(), action != 0);
        ZenClient.getInstance().getEventBus().call(event);
        if (event.isCancelled()) {
            callbackInfo.cancelled = true;
        }
    }
}

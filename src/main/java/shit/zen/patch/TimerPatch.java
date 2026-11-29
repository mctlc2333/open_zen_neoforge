package shit.zen.patch;

import asm.patchify.annotation.Overwrite;
import asm.patchify.annotation.Patch;
import net.minecraft.client.DeltaTracker;
import shit.zen.ZenClient;
import shit.zen.utils.misc.ReflectionUtil;

/**
 * Scales the client tick delta so the module suite can run at a custom server tick rate.
 * <p>
 * 1.21.11: {@code net.minecraft.client.Timer} became {@code DeltaTracker.Timer}; the old
 * {@code advanceTime(long)} / {@code tickDelta} / {@code partialTick} members are now
 * {@code advanceTime(long, boolean)} / {@code deltaTicks} / {@code deltaTickResidual}. The overwrite reads and writes
 * those members by name through reflection, so the rest of the class layout stays untouched.
 */
@Patch(DeltaTracker.Timer.class)
public class TimerPatch {
    private static final String TIMER = "net/minecraft/client/DeltaTracker$Timer";

    @Overwrite(method = "advanceTime", desc = "(JZ)I")
    public static int overwriteAdvanceTime(DeltaTracker.Timer timer, long currentMs, boolean paused) {
        long lastMs = (Long) ReflectionUtil.getStaticField(timer, "lastMs", TIMER);
        float msPerTick = (Float) ReflectionUtil.getStaticField(timer, "msPerTick", TIMER);
        float rate = ZenClient.serverTickRate == 0.0f ? 1.0f : ZenClient.serverTickRate;
        float delta = (float) (currentMs - lastMs) / msPerTick * rate;
        float residual = (Float) ReflectionUtil.getStaticField(timer, "deltaTickResidual", TIMER) + delta;
        int wholeTicks = (int) residual;
        residual -= wholeTicks;
        ReflectionUtil.setInstanceField(timer, residual, "deltaTickResidual", TIMER);
        ReflectionUtil.setInstanceField(timer, delta, "deltaTicks", TIMER);
        ReflectionUtil.setInstanceField(timer, currentMs, "lastMs", TIMER);
        return wholeTicks;
    }
}

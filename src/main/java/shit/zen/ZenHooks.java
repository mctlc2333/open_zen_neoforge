package shit.zen;

/**
 * Tracks which half of the client hook layer is alive.
 *
 * <p>Zen grew up as a pure ASM agent mod: every gameplay/client hook is a
 * {@code asm.patchify} patch that rewrites a vanilla class at load time. That still works on
 * NeoForge (the patches are ordinary bytecode patches and NeoForge ships plain mojmap classes),
 * but it is fragile - a single changed descriptor kills the whole injection and then nothing
 * fires. The port therefore also registers a plain NeoForge event bridge
 * ({@link ZenClientEvents}) that produces the same {@code TickEvent}/{@code Render2DEvent}/
 * {@code GlRenderEvent} stream.
 *
 * <p>Both must never run at the same time or the HUD would be drawn twice per frame. The patch
 * side flips {@link #asmHooksActive} the first time one of its handlers actually executes, and the
 * bridge stays silent afterwards.
 */
public final class ZenHooks {
    /** Set to true by the first successfully executed patch hook. */
    public static volatile boolean asmHooksActive;
    /** Set to true once the NeoForge event bridge has been registered. */
    public static volatile boolean eventBridgeActive;

    private ZenHooks() {
    }

    public static boolean bridgeShouldFire() {
        return eventBridgeActive && !asmHooksActive;
    }
}

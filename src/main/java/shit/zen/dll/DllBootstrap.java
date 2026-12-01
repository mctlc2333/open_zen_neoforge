package shit.zen.dll;

import asm.patchify.loader.PatchAgent;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import shit.zen.ZenClient;
import shit.zen.asm.Bootstrap;

/**
 * Final hand-off step on the DLL injection path. By the time {@link #start} is
 * invoked, {@code GameLoaderBridge} has already re-defined every class in the
 * jar onto the Forge GameClassLoader, so {@link ZenClient} and all 21 patch
 * handler classes share Minecraft's class loader.
 *
 * <p>Injection does not go through FML, so the {@code @Mod} class is never
 * constructed by the loader: {@link ZenClient} must be instantiated here.
 * Its {@code init()} registers the patch classes, retransforms the already
 * loaded targets and wires the NeoForge event bridge.</p>
 */
public final class DllBootstrap {
    private static final Logger LOGGER = LogManager.getLogger(DllBootstrap.class);
    private static volatile boolean started = false;

    private DllBootstrap() {
    }

    public static synchronized void start(String extractedJarPath) {
        if (started) {
            LOGGER.info("bootstrap.start ignored (already started)");
            return;
        }
        started = true;
        try {
            LOGGER.info("bootstrap.start jar={}", extractedJarPath);
            LOGGER.info("bootstrap loader  = {}", DllBootstrap.class.getClassLoader());
            LOGGER.info("client loader     = {}", ZenClient.class.getClassLoader());
            LOGGER.info("Minecraft loader     = {}", Minecraft.class.getClassLoader());
            LOGGER.info("agent inst      = {}", PatchAgent.getInstrumentation());

            // Load mojmap → SRG mappings before we attempt any retransform.
            Bootstrap.init();

            // On the DLL path the jar is NOT in the mods folder, so FML never
            // constructs the @Mod class — nothing else will ever create
            // ZenClient. Construct it here; its init() registers the patch
            // classes, retransforms the already-loaded targets and wires the
            // NeoForge event bridge.
            if (ZenClient.getInstance() == null) {
                try {
                    new ZenClient(null, null);
                    LOGGER.info("ZenClient constructed on DLL path: {}", ZenClient.getInstance());
                } catch (Throwable ctorFailure) {
                    LOGGER.error("direct ZenClient construction failed, falling back to manual patch install",
                            ctorFailure);
                    ZenClient.registerPatches();
                    PatchAgent.installPatchesAndRetransform();
                }
            } else {
                LOGGER.info("ZenClient already constructed: {}", ZenClient.getInstance());
            }

            LOGGER.info("bootstrap done. client={} ready={}", ZenClient.getInstance(), ZenClient.isReady());
        } catch (Throwable t) {
            LOGGER.error("bootstrap.start failed", t);
        }
    }
}

package shit.zen.patch;

import asm.patchify.annotation.Patch;
import net.minecraft.network.protocol.PacketUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * DISABLED on 1.21.11.
 *
 * <p>1.20.1 hooked {@code PacketUtils.ensureRunningOnSameThread(Packet, PacketListener, BlockableEventLoop)}
 * and ran the packet inline from the calling thread. In 1.21.11 that overload no longer exists: the client
 * connection now hands packets to a {@code PacketProcessor}, and the remaining overloads are
 * {@code (Packet, PacketListener, ServerLevel)} (integrated-server path) and
 * {@code (Packet, PacketListener, PacketProcessor)} (client path). {@code PacketProcessor} exposes
 * {@code isSameThread()} / {@code scheduleIfPossible(...)}, so the equivalent hook has to be rebuilt against
 * that type - {@code PacketHandlerUtil} still speaks {@code BlockableEventLoop} and would need the same change.
 *
 * <p>Nothing else depends on this patch: client-side packet events are produced by
 * {@code ConnectionPatch}, which is untouched.
 */
@Patch(PacketUtils.class)
public class PacketUtilsPatch {
    @SuppressWarnings("unused")
    private static final Logger LOGGER = LoggerFactory.getLogger(PacketUtils.class);

    /** Entry point a future re-implementation has to target. */
    @SuppressWarnings("unused")
    private static final String TODO_ENTRY =
            "ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;"
                    + "Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V";
}

package shit.zen.patch;

import asm.patchify.annotation.Patch;
import asm.patchify.annotation.Transform;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import org.objectweb.asm.tree.MethodNode;
import shit.zen.ClientBase;
import shit.zen.modules.impl.render.NameProtect;

@Patch(FriendlyByteBuf.class)
public class FriendlyByteBufPatch extends ClientBase {
    public static MutableComponent readUtfWithNameProtection(String json) {
        String filtered = NameProtect.replacePlayerName(json);
        Component parsed = ComponentSerialization.CODEC
                .parse(com.mojang.serialization.JsonOps.INSTANCE, com.google.gson.JsonParser.parseString(filtered))
                .result()
                .orElseGet(Component::empty);
        return parsed instanceof MutableComponent mutable ? mutable : Component.literal(parsed.getString());
    }

    /**
     * 1.21.11 moved component JSON parsing out of {@code Component$Serializer} into
     * {@link ComponentSerialization}, and {@code FriendlyByteBuf#readComponent} no longer routes through a
     * static {@code fromJson} call we can retarget with a single INVOKESTATIC swap. The transform is kept as a
     * no-op so the patch registers (and stays visible in debug logs) without corrupting the bytecode.
     */
    // DISABLED (1.21.11): FriendlyByteBuf#readComponent() is gone — component I/O now goes through
    // ComponentSerialization.CODEC / StreamCodec, so there is no call site to retarget. Re-implementing
    // NameProtect needs a StreamCodec wrapper in the packet layer instead of a bytecode hook.
    //
    // @Transform(method = "readComponent", desc = "()Lnet/minecraft/network/chat/Component;")
    public static void transformMethod(MethodNode methodNode) {
        // intentionally empty: no matching call site exists on 1.21.11
    }
}
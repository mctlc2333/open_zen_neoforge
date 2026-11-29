package shit.zen.utils.misc;

import java.util.ArrayList;
import lombok.Generated;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.client.multiplayer.prediction.PredictiveAction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundSetDefaultSpawnPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.network.protocol.game.ServerGamePacketListener;
import net.minecraft.network.protocol.login.ClientboundCustomQueryPacket;
import net.minecraft.network.protocol.login.ClientboundLoginFinishedPacket;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import shit.zen.ClientBase;
import shit.zen.ZenClient;
import shit.zen.event.impl.PacketSendEvent;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;

public final class PacketUtil
extends ClientBase {
    public static final ArrayList<Packet<ServerGamePacketListener>> queuedPackets = new ArrayList<>();

    public static boolean shouldBypass(Packet<ServerGamePacketListener> packet) {
        PacketSendEvent packetSendEvent = new PacketSendEvent(packet);
        ZenClient.getInstance().getEventBus().call(packetSendEvent);
        if (packetSendEvent.isCancelled()) {
            return true;
        }
        if (queuedPackets.contains(packet)) {
            queuedPackets.remove(packet);
            return true;
        }
        return false;
    }

    public static void sendPredictive(PredictiveAction predictiveAction) {
        if (mc.getConnection() == null || mc.level == null) {
            return;
        }
        try {
            BlockStatePredictionHandler predictionHandler = PacketUtil.predictionHandler();
            if (predictionHandler == null) {
                mc.getConnection().send(predictiveAction.predict(0));
                return;
            }
            try (BlockStatePredictionHandler predicting = predictionHandler.startPredicting()) {
                int sequence = predicting.currentSequence();
                mc.getConnection().send(predictiveAction.predict(sequence));
            }
        } catch (Exception ex) {
            logger.error(ex);
            ex.printStackTrace();
        }
    }

    public static void sendPredictiveDirect(PredictiveAction predictiveAction) {
        if (mc.getConnection() == null || mc.level == null) {
            return;
        }
        try {
            BlockStatePredictionHandler predictionHandler = PacketUtil.predictionHandler();
            if (predictionHandler == null) {
                mc.getConnection().send(predictiveAction.predict(0));
                return;
            }
            try (BlockStatePredictionHandler predicting = predictionHandler.startPredicting()) {
                int sequence = predicting.currentSequence();
                PacketUtil.sendQueued(predictiveAction.predict(sequence));
            }
        } catch (Exception ex) {
            logger.error(ex);
            ex.printStackTrace();
        }
    }

    public static boolean isIgnored(Packet<?> packet) {
        if (mc.player == null) {
            return true;
        }
        if (mc.screen instanceof LevelLoadingScreen) {
            return true;
        }
        if (packet instanceof ClientboundCustomQueryPacket) {
            return true;
        }
        if (packet instanceof ClientboundTabListPacket) {
            return true;
        }
        if (packet instanceof ClientboundDisconnectPacket) {
            return true;
        }
        if (packet instanceof ClientboundLevelChunkPacketData) {
            return true;
        }
        if (packet instanceof ClientboundForgetLevelChunkPacket) {
            return true;
        }
        if (packet instanceof ClientboundPongResponsePacket) {
            return true;
        }
        if (packet instanceof ClientboundLoginPacket) {
            return true;
        }
        if (packet instanceof ClientboundLoginFinishedPacket) {
            return true;
        }
        if (packet instanceof ClientboundMapItemDataPacket) {
            return true;
        }
        if (packet instanceof ClientboundSetDefaultSpawnPositionPacket) {
            return true;
        }
        if (packet instanceof ClientboundSetEntityMotionPacket) {
            return true;
        }
        if (packet instanceof ClientboundCustomPayloadPacket) {
            return true;
        }
        if (packet instanceof ClientboundPlayerChatPacket) {
            return true;
        }
        if (packet instanceof ClientboundSetTitleTextPacket) {
            return true;
        }
        return mc.player.tickCount <= 60;
    }

    public static void sendQueued(Packet<ServerGamePacketListener> packet) {
        if (mc.player == null) {
            return;
        }
        queuedPackets.add(packet);
        mc.player.connection.send(packet);
    }

    public static void send(Packet<ServerGamePacketListener> packet) {
        if (mc.player == null) {
            return;
        }
        mc.player.connection.send(packet);
    }

    /** 1.21.11 requires the player's current eye rotations on the use-item packet. */
    public static ServerboundUseItemPacket useItemPacket(InteractionHand hand, int sequence) {
        float yaw = mc.player != null ? mc.player.getYRot() : 0.0f;
        float pitch = mc.player != null ? mc.player.getXRot() : 0.0f;
        return new ServerboundUseItemPacket(hand, sequence, yaw, pitch);
    }

    @Generated
    private PacketUtil() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }

    /** 1.21.11 made {@code ClientLevel#getBlockStatePredictionHandler} non-public, so it is reached reflectively. */
    private static BlockStatePredictionHandler predictionHandler() {
        if (mc.level == null) {
            return null;
        }
        try {
            java.lang.reflect.Method method = net.minecraft.client.multiplayer.ClientLevel.class
                    .getDeclaredMethod("getBlockStatePredictionHandler");
            method.setAccessible(true);
            return (BlockStatePredictionHandler) method.invoke(mc.level);
        } catch (Throwable ignored) {
            return null;
        }
    }}
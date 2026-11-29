package shit.zen.event.impl;

import org.joml.Matrix3x2fStack;
import lombok.Generated;
import shit.zen.event.EventMarker;

public record RenderEvent(Matrix3x2fStack poseStack, float partialTick)
        implements EventMarker {
    @Override
    @Generated
    public Matrix3x2fStack poseStack() {
        return this.poseStack;
    }

    @Override
    @Generated
    public float partialTick() {
        return this.partialTick;
    }

    @Generated
    public RenderEvent {
    }
}
package shit.zen.modules.impl.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import shit.zen.event.impl.EntityHurtEvent;
import shit.zen.event.impl.EntityRemoveEvent;
import shit.zen.event.impl.RenderEvent;
import shit.zen.modules.Category;
import shit.zen.modules.Module;
import shit.zen.settings.impl.NumberSetting;
import shit.zen.event.EventTarget;

public class DamageGlow extends Module {

    public record EntitySnapshot(long startTime, long expireTime, double snapshotX, double snapshotY, double snapshotZ,
                                 double xo, double yo, double zo, float yRot, float xRot, float yHeadRot,
                                 float xRotCopy, float yBodyRot, float yBodyRotO, float yHeadRotO, float xRotO,
                                 float walkAnimPos, float walkAnimSpeed, float attackAnim, float tickCount,
                                 float headYawDelta, float pitch, int hurtTime) {
    }

    public static DamageGlow INSTANCE;

    private final Map<Integer, List<EntitySnapshot>> glowingEntities = new ConcurrentHashMap<>();
    private final NumberSetting colorRSetting = new NumberSetting("Color R", 0, 0, 255, 1);
    private final NumberSetting colorGSetting = new NumberSetting("Color G", 0, 0, 255, 1);
    private final NumberSetting colorBSetting = new NumberSetting("Color B", 0, 0, 255, 1);
    private final NumberSetting alphaSetting = new NumberSetting("Alpha", 45.0, 0.0, 255.0, 1.0);

    public DamageGlow() {
        super("DamageGlow", Category.RENDER);
        INSTANCE = this;
    }

    @Override
    public void onEnable() {
        this.glowingEntities.clear();
    }

    private void addGlowEffect(LivingEntity entity) {
        List<EntitySnapshot> list = this.glowingEntities.computeIfAbsent(entity.getId(), k -> new CopyOnWriteArrayList<>());
        this.cleanExpiredGlows(list);
        EntitySnapshot last = list.isEmpty() ? null : list.get(list.size() - 1);
        int hurt = entity.hurtTime;
        long now = System.currentTimeMillis();
        if (hurt <= 0) return;
        if (last != null) {
            int elapsed = (int) ((now - last.startTime) / 50L);
            int remainder = Math.max(0, last.hurtTime - elapsed);
            if (hurt <= remainder) return;
        }
        float headYawDelta = entity.getYHeadRot() - entity.yBodyRot;
        float pitch = entity.getXRot();
        float tickCount = entity.tickCount + mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        EntitySnapshot snapshot = new EntitySnapshot(now, now + 1500L,
                entity.getX(), entity.getY(), entity.getZ(),
                entity.xo, entity.yo, entity.zo,
                entity.getYRot(), entity.getXRot(), entity.getYHeadRot(), entity.getXRot(),
                entity.yBodyRot, entity.yBodyRotO, entity.yHeadRotO, entity.xRotO,
                entity.walkAnimation.position(0.0f), entity.walkAnimation.speed(0.0f), entity.attackAnim,
                tickCount, headYawDelta, pitch, hurt);
        list.add(snapshot);
        if (list.size() > 6) {
            list.remove(0);
        }
    }

    private void cleanExpiredGlows(List<EntitySnapshot> list) {
        long now = System.currentTimeMillis();
        list.removeIf(s -> now > s.expireTime);
    }

    @EventTarget
    public void onEntityHurt(EntityHurtEvent event) {
        if (event.entity() instanceof Player && event.entity() == mc.player) return;
        LivingEntity entity = event.entity();
        this.addGlowEffect(entity);
    }

    @EventTarget
    public void onEntityRemove(EntityRemoveEvent event) {
        if (event.dead()) return;
        if (event.entity() instanceof Player && event.entity() == mc.player) return;
        if (event.entity() instanceof LivingEntity entity) {
            this.addGlowEffect(entity);
        }
    }

    @EventTarget
    public void onRender(RenderEvent renderEvent) {
        if (mc.level == null) return;
        for (Map.Entry<Integer, List<EntitySnapshot>> entry : this.glowingEntities.entrySet()) {
            Integer id = entry.getKey();
            List<EntitySnapshot> list = entry.getValue();
            this.cleanExpiredGlows(list);
            if (list.isEmpty()) continue;
            Entity entity = mc.level.getEntity(id);
            if (entity instanceof LivingEntity le) {
                this.renderEntityGlow(le, list, renderEvent);
            }
        }
        this.glowingEntities.entrySet().removeIf(entry -> entry.getValue().isEmpty());
    }

    private void renderEntityGlow(LivingEntity entity, List<EntitySnapshot> list, RenderEvent renderEvent) {
        // 1.21.11 moved entity rendering onto the RenderState pipeline: EntityModel#prepareMobModel/
        // setupAnim(entity, ...) and EntityRenderer#getTextureLocation(entity) no longer exist, so the old
        // emissive re-render is disabled until a RenderState-based implementation is written.
    }

    private float calcGlowAlpha(EntitySnapshot snapshot) {
        long remaining = snapshot.expireTime - System.currentTimeMillis();
        if (remaining <= 0L) return 0.0f;
        return Math.min(1.0f, remaining / 1500.0f);
    }
}

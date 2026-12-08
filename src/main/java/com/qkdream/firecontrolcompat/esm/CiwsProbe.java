package com.qkdream.firecontrolcompat.esm;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 女仆/AA 目标枚举的<b>只读探针</b>（同族 procedure 共用一份实现）。
 *
 * <p>每个 {@code *_targetProcedure.execute(...)} 的 HEAD 各插一行，回答"哪一种 AA 在被调用、
 * 它那一步能看到多少目标、在哪一层被过滤掉"：</p>
 *
 * <ul>
 *   <li>{@code entities>0 living>0 monster=0} ⇒ 类型过滤（只打 Monster）是主因；</li>
 *   <li>{@code entities=0} ⇒ 主世界实体表扫不到（Sable 子关卡实体不在表里）；</li>
 *   <li>{@code sable=-1} ⇒ 拿不到子关卡枚举 API。</li>
 * </ul>
 */
public final class CiwsProbe {

    /** 每个 procedure 上一次打印的 gameTime（20 tick 限频）。 */
    private static final Map<String, Long> LAST = new ConcurrentHashMap<>();

    private CiwsProbe() {
    }

    public static void probe(String proc, LevelAccessor level, double x, double y, double z, Entity shooter) {
        try {
            if (level == null) {
                return;
            }
            long now = 0L;
            if (level instanceof net.minecraft.world.level.Level real) {
                try {
                    now = real.getGameTime();
                } catch (Throwable ignored) {
                    now = 0L;
                }
            }
            Long last = LAST.get(proc);
            if (last != null && now - last < 20L) {
                return;
            }
            LAST.put(proc, now);
            Vec3 centre = new Vec3(x, y, z);
            AABB box = new AABB(centre, centre).inflate(32.0D);
            List<Entity> all = level.getEntitiesOfClass(Entity.class, box, e -> true);
            int living = 0;
            int monster = 0;
            double nearest = -1.0D;
            for (Entity entity : all) {
                if (entity instanceof LivingEntity) {
                    living++;
                }
                if (entity instanceof Monster) {
                    monster++;
                }
                double distance = entity.position().distanceTo(centre);
                if (nearest < 0.0D || distance < nearest) {
                    nearest = distance;
                }
            }
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "ciws-probe: proc={} at={} entities={} living={} monster={} sable=-1 nearest={} shooter={}",
                    proc,
                    String.format(Locale.ROOT, "%.1f,%.1f,%.1f", x, y, z),
                    all.size(), living, monster,
                    nearest < 0.0D ? "none" : String.format(Locale.ROOT, "%.1f", nearest),
                    shooter == null ? "none" : shooter.getId());
        } catch (Throwable ignored) {
            // 探针绝不打断上游
        }
    }
}
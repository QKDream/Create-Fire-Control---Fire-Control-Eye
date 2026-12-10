package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.CompatScanner;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.FireControlLeadSettings;
import com.qkdream.firecontrolcompat.IffRadar;
import com.qkdream.firecontrolcompat.RadarBlindZone;
import com.qkdream.firecontrolcompat.RadarEmitters;
import com.qkdream.firecontrolcompat.esm.EsmBarrage;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 火控计算机雷达扫描的两件事，都挂在上游的 {@code updateRadarScan} 上。
 *
 * <h2>一、全屏阻塞期间锁不上目标</h2>
 *
 * <p>每次扫描开始前，如果这台控制器处在干扰半径内，就把上游的三个锁定字段清空；采纳逻辑
 * （{@code ControllerFireAaMixin.adoptNearestContact}）在同一状态下也会跳过，所以清空之后不会
 * 立刻被我们自己填回去。</p>
 *
 * <h2>二、把我们的接触补进雷达表（1.80 曾整段丢失，本版恢复）</h2>
 *
 * <p>挂点选在 {@code updateRadarScan} 里<b>唯一那次</b> {@code List.copyOf(Collection)} 上，也就是
 * {@code radarContacts = List.copyOf(contacts)}：那里是"接触全部生成完（上游自己的扫描 + 它自己的
 * 可见性筛选都跑过了）、还没写进接触表"的那一瞬，正是本 mod 补接触与筛选该在的位置。用
 * {@code @Redirect} 而不是 {@code @Inject} 是因为要<b>改动</b>那个列表：拿到上游要拷贝的集合，
 * 复制成可变列表，补完、筛完，再把结果交回去。</p>
 *
 * <p>顺序（每一步都不能换）：</p>
 * <ol>
 *   <li>{@link CompatScanner#appendRadarContacts} —— 补弹药接触（实体 / shaolib / 数学弹）并做地形遮蔽；</li>
 *   <li>{@link CompatScanner#appendOverheadContacts} —— 补被仰角窗口挡在视野外的越顶弹药；</li>
 *   <li>{@link RadarBlindZone#apply} —— 低空盲区（模拟地球曲率），独立于遮蔽，挡不挡与开关无关；</li>
 *   <li>IFF 与速度门 —— 同一 IFF 信道的平台对这部雷达不可见；</li>
 *   <li>{@link RadarEmitters} 记账 —— 让 RWR 知道这部雷达在照谁。</li>
 * </ol>
 *
 * <h2>描述符怎么来的</h2>
 *
 * <p>{@code javap -p -c} 对着整合包里那份 {@code create-fire-control-1.0.4.jar} 核过：
 * {@code updateRadarScan:()V} 里 {@code List.copyOf} 只出现一次（字节码 823），同一方法里的
 * {@code Set.copyOf}（678）owner 与描述符都不同、不会被这条 target 命中，所以 {@code ordinal = 0}
 * 钉的就是那一次。{@code require = 0} 是本 mod 的惯例：上游改了形状时宁可少一个功能，也不能让
 * 整合包起不来 —— 真丢了的话 {@code radar append: scope=controller …} 那行会消失，日志里看得见。</p>
 */
@Mixin(StabilizerControllerBlockEntity.class)
public abstract class ControllerRadarScanMixin {

    /**
     * 锁定写入探针（结论 D）：玩家按下锁定键时，记下"写之前这一枚在不在接触表里"。
     *
     * <pre>radar lock-write: controller=&lt;pos&gt; id=&lt;uuid&gt; in-contacts=&lt;bool&gt; contacts=&lt;n&gt; player=&lt;name&gt;</pre>
     *
     * <p>现场三台控制器：世界坐标那台 {@code locked=0bd9ec54 via=id in-contacts=true}，两台子层坐标
     * 的 {@code locked=none via=none}。这条探针把三种情形分开：探针根本不出现 ⇒ 玩家没按锁定；
     * {@code in-contacts=false} ⇒ 按了但那一枚不在接触表；{@code true} ⇒ 按了也在表里，那锁定为空
     * 就是写入/清除时序问题。锁定字段本身没有坐标依赖，"只能在世界系写"这个猜测需要它来证实或否掉。</p>
     */
    @Inject(method = "toggleRadarLock", at = @At("HEAD"), require = 0)
    private void firecontrolcompat$lockWriteProbe(
            net.minecraft.server.level.ServerPlayer player,
            java.util.UUID id,
            CallbackInfo ci) {
        try {
            StabilizerControllerBlockEntity self = (StabilizerControllerBlockEntity) (Object) this;
            boolean present = false;
            int size = 0;
            java.util.List<StabilizerControllerBlockEntity.RadarContact> contacts =
                    self.getRadarContacts();
            if (contacts != null) {
                size = contacts.size();
                for (StabilizerControllerBlockEntity.RadarContact contact : contacts) {
                    if (contact != null && id != null && id.equals(contact.subLevelId())) {
                        present = true;
                        break;
                    }
                }
            }
            FireControlCompat.LOGGER.info(
                    "radar lock-write: controller={} id={} in-contacts={} contacts={} player={}",
                    self.getBlockPos().toShortString(), id == null ? "none" : id, present, size,
                    player == null ? "-" : player.getName().getString());
        } catch (Throwable ignored) {
            // 探针失败不影响锁定
        }
    }

    /** 限频：20 tick 一行。 */
    @Unique
    private long firecontrolcompat$lastSuppressLog;

    /** 失败日志的限频：一条链路失败只写一行。 */
    @Unique
    private static long firecontrolcompat$lastHookFailureLog;

    @Inject(method = "updateRadarScan(Z)V", at = @At("HEAD"), require = 0)
    private void firecontrolcompat$suppressLock(CallbackInfo ci) {
        try {
            StabilizerControllerBlockEntity self = (StabilizerControllerBlockEntity) (Object) this;
            if (!EsmBarrage.isSuppressing(self.getLevel(), self.getBlockPos())) {
                return;
            }
            firecontrolcompat$clearLock(self);
            long now = self.getLevel() == null ? 0L : self.getLevel().getGameTime();
            if (now - this.firecontrolcompat$lastSuppressLog >= 20L) {
                this.firecontrolcompat$lastSuppressLog = now;
                FireControlCompat.LOGGER.info("esm: lock-suppress controller={} active=true",
                        self.getBlockPos().toShortString());
            }
        } catch (Throwable ignored) {
            // 抑制失败绝不影响雷达扫描本身
        }
    }

    /**
     * 上游 {@code radarContacts = List.copyOf(contacts)} 的替身：补接触、低空盲区、IFF、记账。
     *
     * <p>非静态处理器是本 mod 一贯的形状（1.70.x 的同一挂点也是这个形状），{@code this} 就是那台
     * 方块实体。</p>
     */
    @Redirect(
            method = "updateRadarScan(Z)V",
            at = @At(
                    value = "INVOKE",
                    ordinal = 0,
                    target = "Ljava/util/List;copyOf(Ljava/util/Collection;)Ljava/util/List;"
            ),
            require = 0
    )
    private List<StabilizerControllerBlockEntity.RadarContact> firecontrolcompat$redirectRadarContacts(
            Collection<StabilizerControllerBlockEntity.RadarContact> contacts
    ) {
        StabilizerControllerBlockEntity self = (StabilizerControllerBlockEntity) (Object) this;
        // 全屏阻塞：2000 格内所有雷达（含友军与自己）都不产生接触 —— 直接交空表。
        if (EsmBarrage.isSuppressing(self.getLevel(), self.getBlockPos())) {
            firecontrolcompat$barrageMask(self, contacts == null ? 0 : contacts.size());
            return List.of();
        }
        List<StabilizerControllerBlockEntity.RadarContact> out = contacts == null
                ? new ArrayList<>() : new ArrayList<>(contacts);
        int incoming = out.size();
        // 入口探针（1.80）：这一行出现就说明 C 侧共享入口真的被调用了。
        // 之前 `@Redirect(method = "updateRadarScan")` 匹配的是无参重载（1.0.5 里它只剩 7 行、
        // 没有 List.copyOf），于是整段控制器侧增强（append/blindZone/IFF/datalink）全部静默失效。
        if (firecontrolcompat$statDue("c2c", self)) {
            FireControlCompat.LOGGER.info(
                    "datalink: c2c-probe hit=true ordinal=0 self={} radarOn={}",
                    self.getBlockPos().toShortString(), self.isRadarActive());
        }
        firecontrolcompat$appendContacts(self, out);
        int afterAppend = out.size();
        firecontrolcompat$blindZone(self, out);
        firecontrolcompat$iffGate(self, out);
        firecontrolcompat$datalinkShare(self, out);
        firecontrolcompat$rememberEmitter(self);
        // 欺骗干扰：遮蔽真目标 + 补 6 个假目标（只对敌方雷达，EsmJamming 内部已做 IFF 判定）。
        try {
            com.qkdream.firecontrolcompat.esm.EsmJamming.applyDeception(self, out);
        } catch (Throwable failure) {
            firecontrolcompat$hookFailed("deceive", failure);
        }
        if (firecontrolcompat$statDue("append", self)) {
            FireControlCompat.LOGGER.info(
                    "append: scope=controller in={} out={} added={} kept-after-filters={}",
                    incoming, afterAppend, afterAppend - incoming, out.size());
        }
        firecontrolcompat$contactDump(self, out);
        firecontrolcompat$lockDump(self, out);
        // 这条列表就是 RadarSessionPayload.contacts 的来源：假目标必须在里面。
        try {
            int fakes = 0;
            for (StabilizerControllerBlockEntity.RadarContact contact : out) {
                if (contact != null && contact.subLevelId() != null
                        && (contact.subLevelId().getLeastSignificantBits() >>> 32) == 0x45534D44L) {
                    fakes++;
                }
            }
            if (fakes > 0 && firecontrolcompat$statDue("deceive-payload", self)) {
                FireControlCompat.LOGGER.info(
                        "esm: deceive sync controller={} payload={} fakes={}",
                        self.getBlockPos().toShortString(), out.size(), fakes);
            }
        } catch (Throwable ignored) {
            // 判据失败不影响接触
        }
        return List.copyOf(out);
    }

    /**
     * ① 接触表里到底有什么（报告 ①②③④ 的判据行）。
     *
     * <pre>radar contact dump: controller=&lt;pos&gt; total=&lt;n&gt; kinds=&lt;ground:n,air:n,entity:n&gt; ids=&lt;前3个&gt;</pre>
     *
     * <p>分类用的是和盲区同一套"目标离自己脚下地面多少格"（{@link RadarBlindZone#groundY}）：
     * {@code ground} = 离地 ≤4 格，{@code air} = 其余，{@code entity} = 该 id 在服务端能解析成实体
     * （高空气球、导弹这类；子关卡解析不到实体）。这样"表里有没有地面目标"不再靠猜。</p>
     */
    @Unique
    private static void firecontrolcompat$contactDump(
            StabilizerControllerBlockEntity self,
            List<StabilizerControllerBlockEntity.RadarContact> contacts) {
        try {
            if (!firecontrolcompat$statDue("dump", self)) {
                return;
            }
            Level level = self.getLevel();
            if (level == null) {
                return;
            }
            int ground = 0;
            int air = 0;
            int entity = 0;
            StringBuilder ids = new StringBuilder();
            for (StabilizerControllerBlockEntity.RadarContact contact : contacts) {
                if (contact == null || contact.center() == null) {
                    continue;
                }
                boolean isEntity = false;
                try {
                    isEntity = IffRadar.serverLevelOf(level) != null
                            && IffRadar.serverLevelOf(level).getEntity(contact.subLevelId()) != null;
                } catch (Throwable ignored) {
                    isEntity = false;
                }
                if (isEntity) {
                    entity++;
                } else {
                    double groundY = RadarBlindZone.groundY(level, contact.center());
                    double lowest = contact.bounds() == null
                            ? contact.center().y : contact.bounds().minY;
                    if (Double.isFinite(groundY) && (lowest - groundY) <= 4.0D) {
                        ground++;
                    } else {
                        air++;
                    }
                }
                if (ids.length() < 120 && contact.subLevelId() != null) {
                    if (ids.length() > 0) {
                        ids.append(',');
                    }
                    ids.append(contact.subLevelId());
                }
            }
            FireControlCompat.LOGGER.info(
                    "radar contact dump: controller={} total={} kinds=ground:{},air:{},entity:{} ids={}",
                    self.getBlockPos().toShortString(), contacts.size(), ground, air, entity, ids);
        } catch (Throwable failure) {
            firecontrolcompat$hookFailed("dump", failure);
        }
    }

    /**
     * ②③ 锁定字段与它和接触表的关系。
     *
     * <pre>radar lock: controller=&lt;pos&gt; locked=&lt;uuid|none&gt; via=&lt;id|object|none&gt;
     *      in-contacts=&lt;bool&gt; contacts=&lt;n&gt;</pre>
     *
     * <p>{@code via=} 说这个锁定是从哪个入口读到的（{@code getRadarLockedSubLevelId()} 还是
     * {@code getRadarLockedSubLevel()}）；{@code in-contacts=false} 就是"锁定写了，但接触表里没有
     * 这一枚"（时序/被过滤器剔掉/换靶），这正是 {@code getRadarContact(id)} 拿不到位置的那一半。</p>
     */
    @Unique
    private static void firecontrolcompat$lockDump(
            StabilizerControllerBlockEntity self,
            List<StabilizerControllerBlockEntity.RadarContact> contacts) {
        try {
            if (!firecontrolcompat$statDue("lock", self)) {
                return;
            }
            java.util.UUID id = null;
            String via = "none";
            try {
                id = self.getRadarLockedSubLevelId();
                if (id != null) {
                    via = "id";
                }
            } catch (Throwable ignored) {
                // 读不到就用对象那一份
            }
            if (id == null) {
                try {
                    dev.ryanhcode.sable.sublevel.SubLevel locked = self.getRadarLockedSubLevel();
                    if (locked != null) {
                        id = locked.getUniqueId();
                        via = "object";
                    }
                } catch (Throwable ignored) {
                    // 没有锁定
                }
            }
            boolean present = false;
            if (id != null) {
                for (StabilizerControllerBlockEntity.RadarContact contact : contacts) {
                    if (contact != null && id.equals(contact.subLevelId())) {
                        present = true;
                        break;
                    }
                }
            }
            FireControlCompat.LOGGER.info(
                    "radar lock: controller={} locked={} via={} in-contacts={} contacts={}",
                    self.getBlockPos().toShortString(), id == null ? "none" : id, via, present,
                    contacts.size());
        } catch (Throwable failure) {
            firecontrolcompat$hookFailed("lockdump", failure);
        }
    }

    /**
     * 每部雷达每 {@link #STAT_TICKS} tick 允许打一行 {@code blind:/iff:/append:} 统计。
     *
     * <p>这三行是"哪个过滤器把接触吃掉了"的唯一证据：只打"这次剔了几个"而不打"进去几个、
     * 出来几个"的旧日志里，"钩子没跑"和"钩子跑了但没剔"长得一模一样。</p>
     */
    @Unique
    private static boolean firecontrolcompat$statDue(String tag, StabilizerControllerBlockEntity self) {
        try {
            Level level = self.getLevel();
            long now = level == null ? 0L : level.getGameTime();
            String key = tag + "@" + self.getBlockPos().asLong();
            Long last = firecontrolcompat$STAT_AT.get(key);
            if (last != null && now - last < STAT_TICKS) {
                return false;
            }
            if (firecontrolcompat$STAT_AT.size() > 256) {
                firecontrolcompat$STAT_AT.clear();
            }
            firecontrolcompat$STAT_AT.put(key, now);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 限频间隔（tick）。 */
    @Unique
    private static final long STAT_TICKS = 40L;

    /** 每部雷达 × 每种统计上一次打印的 tick。 */
    @Unique
    private static final java.util.Map<String, Long> firecontrolcompat$STAT_AT =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 第 1、2 步：补接触（内部含地形遮蔽）。 */
    @Unique
    private static void firecontrolcompat$appendContacts(
            StabilizerControllerBlockEntity self,
            List<StabilizerControllerBlockEntity.RadarContact> contacts
    ) {
        try {
            CompatScanner.appendRadarContacts(self, contacts);
        } catch (Throwable failure) {
            firecontrolcompat$hookFailed("append", failure);
        }
        try {
            CompatScanner.appendOverheadContacts(self, contacts);
        } catch (Throwable failure) {
            firecontrolcompat$hookFailed("overhead", failure);
        }
    }

    /**
     * 第 3 步：低空盲区。
     *
     * <p>这一条是本版补回来的重点：1.80 只有显示器那条入口在调它，火控计算机的雷达<b>整段没有
     * 盲区</b>，等于"保留了功能但没人用"。它不依赖地形遮蔽那条链路（零射线，只读高度图），所以
     * 遮挡开关关掉也不会让它一起关掉。</p>
     */
    @Unique
    private static void firecontrolcompat$blindZone(
            StabilizerControllerBlockEntity self,
            List<StabilizerControllerBlockEntity.RadarContact> contacts
    ) {
        try {
            Level level = self.getLevel();
            Vec3 origin = self.getRadarOrigin();
            if (level == null || origin == null || contacts.isEmpty()) {
                return;
            }
            RadarBlindZone.apply(level, origin, contacts);
        } catch (Throwable failure) {
            firecontrolcompat$hookFailed("blind", failure);
        }
    }

    /** 第 4 步：IFF / 速度门（与 1.70.x 一致：速度门只在它被打开时才参与）。 */
    @Unique
    private static void firecontrolcompat$iffGate(
            StabilizerControllerBlockEntity self,
            List<StabilizerControllerBlockEntity.RadarContact> contacts
    ) {
        try {
            Level level = self.getLevel();
            if (level == null) {
                return;
            }
            Set<String> own = IffRadar.ownChannels(level, self);
            if (own.isEmpty() && !FireControlLeadSettings.speedGateEnabled()) {
                return;
            }
            int before = contacts.size();
            // 只剔"自己人"：`hiddenFromRadar` 的判据是 mark == IFF_FRIENDLY，信道读不出来、
            // 目标认不出来（IFF_NONE / IFF_UNKNOWN）一律放行。这一条 本轮 明确写在这里，是
            // 因为"确知敌方信道才剔"必须是<b>可以对着代码核</b>的规则，而不是"看起来只是朋友"。
            contacts.removeIf(contact -> IffRadar.hiddenFromRadar(level, contact, own));
            int after = contacts.size();
            if (firecontrolcompat$statDue("iff", self)) {
                FireControlCompat.LOGGER.info(
                        "iff: scope=controller in={} out={} hidden={} own-channels={}",
                        before, after, before - after, own.size());
            }
        } catch (Throwable failure) {
            firecontrolcompat$hookFailed("iff", failure);
        }
    }

    /** 第 5 步：RWR/ESM 记账。 */
    @Unique
    private static void firecontrolcompat$rememberEmitter(StabilizerControllerBlockEntity self) {
        try {
            RadarEmitters.remember(self);
            Level level = self.getLevel();
            if (level != null) {
                RadarEmitters.rememberScan(self, level.getGameTime());
            }
        } catch (Throwable ignored) {
            // 记账失败不影响雷达表
        }
    }

    /**
     * 第 4.5 步：把同一条数据链网络上**其它雷达**的接触并进本机的接触表（报告 ⑤-A）。
     *
     * <p>{@code DatalinkNetwork.sharedFor} 早就写好了（同频段、来源雷达开着、按子关卡去重、
     * 同一物理体归并、上限 64 条），但<b>从来没有任何调用者</b> —— 于是"绑定成功"之后接触一条
     * 都传不过去。这里把它接上：本机自己的接触传进去当去重基准，返回的共享接触按 id 再兜一次
     * 重复，然后追加到列表尾部。</p>
     *
     * <p>顺序放在盲区/IFF 之后：来源雷达已经对它们做过同样的筛选，本机再筛一遍等于按本机的
     * 地平线把它们再杀一次，而数据链的意义恰恰是"另一部雷达从别的位置看得见"。</p>
     *
     * <p>日志：{@code datalink: merge controller=<pos> nodes=<n> shared=<n> added=<n>}
     * （每部计算机 40 tick 一行）。{@code shared=0 added=0} 表示网络上没有别的雷达在提供接触，
     * 与"根本没有绑定"（{@code state=off}）分得开。</p>
     */
    @Unique
    private static void firecontrolcompat$datalinkShare(
            StabilizerControllerBlockEntity self,
            List<StabilizerControllerBlockEntity.RadarContact> contacts
    ) {
        try {
            java.util.List<StabilizerControllerBlockEntity.RadarContact> shared =
                    com.qkdream.firecontrolcompat.datalink.DatalinkNetwork.sharedFor(self, contacts);
            int added = 0;
            if (shared != null && !shared.isEmpty()) {
                Set<java.util.UUID> present = new java.util.HashSet<>();
                for (StabilizerControllerBlockEntity.RadarContact contact : contacts) {
                    if (contact != null && contact.subLevelId() != null) {
                        present.add(contact.subLevelId());
                    }
                }
                for (StabilizerControllerBlockEntity.RadarContact contact : shared) {
                    if (contact == null) {
                        continue;
                    }
                    java.util.UUID id = contact.subLevelId();
                    if (id != null && !present.add(id)) {
                        continue;
                    }
                    contacts.add(contact);
                    added++;
                }
            }
            if (firecontrolcompat$statDue("datalink", self)) {
                int nodes = 0;
                try {
                    nodes = com.qkdream.firecontrolcompat.datalink.DatalinkNetwork
                            .nodesFor(self).size();
                } catch (Throwable ignored) {
                    nodes = 0;
                }
                FireControlCompat.LOGGER.info(
                        "datalink: merge controller={} nodes={} shared={} added={}",
                        self.getBlockPos().toShortString(), nodes,
                        shared == null ? 0 : shared.size(), added);
            }
        } catch (Throwable failure) {
            firecontrolcompat$hookFailed("datalink", failure);
        }
    }

    /** 阻塞判据的限频表（每台控制器 100 tick 一行）。 */
    private static final java.util.Map<BlockPos, Long> BARRAGE_LOG_AT =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 阻塞把这张接触表整个清空的判据（每台雷达 100 tick 一行）。 */
    @Unique
    private static void firecontrolcompat$barrageMask(
            StabilizerControllerBlockEntity self, int incoming) {
        try {
            // 阻塞中每 100 tick 一行（用户口径），不跟着其它探针的 40 tick 节拍。
            long now = self.getLevel() == null ? 0L : self.getLevel().getGameTime();
            BlockPos key = self.getBlockPos().immutable();
            Long last = BARRAGE_LOG_AT.get(key);
            if (last != null && now - last < 100L) {
                return;
            }
            BARRAGE_LOG_AT.put(key, now);
            FireControlCompat.LOGGER.info(
                    "esm: barrage mask controller={} incoming={} out=0",
                    self.getBlockPos().toShortString(), incoming);
        } catch (Throwable ignored) {
            // 判据失败不影响屏蔽
        }
    }

    /** 一条链路失败只写一行，绝不让它把整次扫描打断。 */
    @Unique
    private static void firecontrolcompat$hookFailed(String step, Throwable failure) {
        try {
            long now = System.nanoTime() / 1_000_000L;
            if (now - firecontrolcompat$lastHookFailureLog < 10_000L) {
                return;
            }
            firecontrolcompat$lastHookFailureLog = now;
            FireControlCompat.LOGGER.info(
                    "radar hook: step={} failed, contacts kept as they are: {}",
                    step, failure.toString());
        } catch (Throwable ignored) {
            // 日志失败不值得再抛一次
        }
    }

    /** 把上游的三个锁定字段清空（字段名已用 javap 核对）。 */
    @Unique
    private static void firecontrolcompat$clearLock(StabilizerControllerBlockEntity controller) {
        try {
            for (String name : new String[]{"lockedSubLevelId", "lockedEntityId",
                    "lockedSubLevelAnchor"}) {
                java.lang.reflect.Field field = controller.getClass().getDeclaredField(name);
                field.setAccessible(true);
                field.set(controller, null);
            }
        } catch (Throwable ignored) {
            // 字段形状变化时静默跳过
        }
    }
}

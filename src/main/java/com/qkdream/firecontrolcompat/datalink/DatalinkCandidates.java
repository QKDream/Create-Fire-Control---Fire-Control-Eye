package com.qkdream.firecontrolcompat.datalink;

import com.hooya.stabilizedturret.network.BindingSessionPayload;
import com.qkdream.firecontrolcompat.IffRadar;
import com.qkdream.firecontrolcompat.SubLevelPositions;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 数据链节点出现在"绑定候选表"里（本轮，报告 ⑤）。
 *
 * <h2>为什么需要</h2>
 *
 * <p>火控学在绑定模式下会把<b>所有它能绑的部件</b>用框画出来，玩家点哪个就绑哪个。那张表由
 * {@code StabilizerBindingHandler#findBindingCandidates} 生成，只含它自己认识的方块 —— 我们的
 * 节点不在里面，所以玩家看不到可点的框。</p>
 *
 * <p>{@link com.qkdream.firecontrolcompat.mixin.DatalinkBindingSlotMixin} 负责"点上去之后算哪种
 * 槽"，这个类负责"它出现在框里"。两件都缺不了：只有槽没有框，玩家不知道往哪点；只有框没有槽，
 * 点上去被判成 {@code binding.invalid_auto}。</p>
 *
 * <h2>形状与声呐那套一致</h2>
 *
 * <p>见 {@link com.qkdream.firecontrolcompat.sonar.SonarCandidates}：同样 96 格可达范围（火控学
 * 自己找模块用的就是 96）、同样按世界系距离比较（结构上的节点坐标是 plot 系的）、同样不重复
 * 上游已经给出的方块。</p>
 */
public final class DatalinkCandidates {

    /** 火控学自己找模块的半径。 */
    private static final double REACH = 96.0D;

    /** 一次会话最多塞多少条（与上游同一上限的量级）。 */
    private static final int MAX_SESSION = 1024;

    private DatalinkCandidates() {
    }

    /** 要追加到上游候选表后面的那几条。 */
    public static List<BindingSessionPayload.Candidate> add(
            Level level, BlockPos controllerPos, List<BindingSessionPayload.Candidate> found) {
        List<BindingSessionPayload.Candidate> extra = new ArrayList<>();
        if (level == null || controllerPos == null || found == null) {
            return extra;
        }
        int room = MAX_SESSION - found.size();
        if (room <= 0) {
            return extra;
        }
        Vec3 centre = SubLevelPositions.worldCenter(level, controllerPos);
        for (DatalinkBlockEntity node : DatalinkNetwork.loadedNodes()) {
            if (extra.size() >= room) {
                break;
            }
            Level nodeLevel = node.getLevel();
            if (nodeLevel == null || node.isRemoved() || nodeLevel != level) {
                continue;
            }
            BlockPos pos = node.getBlockPos().immutable();
            if (present(found, pos)) {
                continue;
            }
            Vec3 world = SubLevelPositions.worldCenter(nodeLevel, pos);
            if (world.distanceToSqr(centre) > REACH * REACH) {
                continue;
            }
            BlockPos bound = node.resolvedBound();
            extra.add(new BindingSessionPayload.Candidate(
                    pos,
                    IffRadar.subLevelAt(nodeLevel, pos),
                    bound != null && bound.equals(controllerPos)));
        }
        return extra;
    }

    private static boolean present(List<BindingSessionPayload.Candidate> found, BlockPos pos) {
        for (BindingSessionPayload.Candidate candidate : found) {
            if (candidate != null && pos.equals(candidate.pos())) {
                return true;
            }
        }
        return false;
    }
}

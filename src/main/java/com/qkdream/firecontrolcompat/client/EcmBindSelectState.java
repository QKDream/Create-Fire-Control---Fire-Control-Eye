package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.network.EcmBindSyncPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;

/**
 * ECM 设置页四行的本地状态：<b>正在绑哪台</b>计算机、四槽现值、以及服务端最后一次报过来的
 * 候选表。
 *
 * <p>和 {@link RadarPowerSelectState} 同一个原则：这里<b>只放服务端说过的话</b>。点一下行进入
 * 抓键、按下键之后并不是本地把值改掉就显示 —— 而是发 {@code EcmBindSetPayload}，等
 * {@link EcmBindSyncPayload} 回来（{@link #accept}）才更新。所以被服务端拒掉的绑定永远不会
 * 出现在那四行上。</p>
 *
 * <p>1.80 的第三轮改动：ECM 不再有独立的绑定页，四行就画在设置页电子战区里，所以这个类只剩
 * "服务端回显的镜像"这一件事，不再负责开界面。</p>
 */
public final class EcmBindSelectState {

    private static BlockPos controllerPos = BlockPos.ZERO;
    private static UUID controllerSubLevel;
    private static String wireless = "";
    private static String remote1 = "";
    private static String remote2 = "";
    private static String remote3 = "";
    private static List<EcmBindSyncPayload.Candidate> candidates = List.of();
    private static int slot = com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_WIRELESS;

    private EcmBindSelectState() {
    }

    /** 收下服务端报的四槽 + 候选表（设置页的 ECM 四行照它画；不再弹任何独立页面）。 */
    public static void accept(EcmBindSyncPayload payload) {
        if (payload == null) {
            return;
        }
        controllerPos = payload.controllerPos() == null ? BlockPos.ZERO : payload.controllerPos();
        controllerSubLevel = payload.controllerSubLevel();
        wireless = clean(payload.wireless());
        remote1 = clean(payload.remote1());
        remote2 = clean(payload.remote2());
        remote3 = clean(payload.remote3());
        candidates = payload.candidates() == null ? List.of() : List.copyOf(payload.candidates());
    }

    /** 页面上点"清空"之后把本地那一格也归零（服务端很快就回显真值覆盖它）。 */
    public static void clearValue(int which) {
        switch (which) {
            case com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_WIRELESS -> wireless = "";
            case com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_REMOTE1 -> remote1 = "";
            case com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_REMOTE2 -> remote2 = "";
            case com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_REMOTE3 -> remote3 = "";
            default -> {
            }
        }
    }

    public static BlockPos controllerPos() {
        return controllerPos;
    }

    public static UUID controllerSubLevel() {
        return controllerSubLevel;
    }

    /** 当前选中的槽号（{@code EcmBindSetPayload.SLOT_*}）。 */
    public static int slot() {
        return slot;
    }

    /** 选中某一槽；只有合法的槽号会生效。 */
    public static void select(int which) {
        if (com.qkdream.firecontrolcompat.network.EcmBindSetPayload.slotName(which) != null) {
            slot = which;
        }
    }

    /** 某一槽当前绑的值，没绑就是空串。 */
    public static String value(int which) {
        return switch (which) {
            case com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_WIRELESS -> wireless;
            case com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_REMOTE1 -> remote1;
            case com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_REMOTE2 -> remote2;
            case com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_REMOTE3 -> remote3;
            default -> "";
        };
    }

    /** 某一槽的候选（服务端已经按槽分好，这里只筛一下）。 */
    public static List<EcmBindSyncPayload.Candidate> candidatesFor(int which) {
        String name = com.qkdream.firecontrolcompat.network.EcmBindSetPayload.slotName(which);
        if (name == null) {
            return List.of();
        }
        List<EcmBindSyncPayload.Candidate> out = new ArrayList<>();
        for (EcmBindSyncPayload.Candidate candidate : candidates) {
            if (candidate != null && name.equals(candidate.slot())) {
                out.add(candidate);
            }
        }
        return out;
    }

    /** 这台计算机一共几条候选（页面用它在"一条都没有"时改口）。 */
    public static int candidateCount() {
        return candidates.size();
    }

    private static String clean(String value) {
        return value == null ? "" : value;
    }
}

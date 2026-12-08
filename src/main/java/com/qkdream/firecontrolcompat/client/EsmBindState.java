package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.esm.BindAction;
import com.qkdream.firecontrolcompat.network.EsmBindSyncPayload;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端缓存：每条动作当前绑着的五样东西（线控普通/高级、全键盘、频率A/B）。
 *
 * <p>只有 {@code EsmBindSyncPayload} 送到才更新，所以设置页画出来的永远是<b>服务端说的那一份</b>；
 * 换维度/退服清空，免得把上一台的绑定贴到下一台上。</p>
 */
public final class EsmBindState {

    /** 一条动作的五样值；没绑就是空串。 */
    public record Values(String normal, String advanced, String keyboard, String freqA, String freqB) {

        public static Values empty() {
            return new Values("", "", "", "", "");
        }

        public String keyFor(int slot) {
            return switch (slot) {
                case 0 -> this.freqA;
                case 1 -> this.freqB;
                case 2 -> this.normal;
                case 3 -> this.advanced;
                case 4 -> this.keyboard;
                default -> "";
            };
        }
    }

    private static final Map<BindAction, Values> VALUES = new ConcurrentHashMap<>();

    private EsmBindState() {
    }

    /** 服务端报来的一次绑定。 */
    public static void accept(EsmBindSyncPayload payload) {
        try {
            BindAction action = payload == null ? null : BindAction.of(payload.actionId());
            if (action == null) {
                return;
            }
            VALUES.put(action, new Values(
                    nullToEmpty(payload.normal()), nullToEmpty(payload.advanced()),
                    nullToEmpty(payload.keyboard()), nullToEmpty(payload.freqA()),
                    nullToEmpty(payload.freqB())));
            FireControlCompat.LOGGER.info(
                    "bind-sync: action={} normal={} advanced={} keyboard={} freqA={} freqB={}"
                            + " received=true",
                    action.id(), dash(payload.normal()), dash(payload.advanced()),
                    dash(payload.keyboard()), dash(payload.freqA()), dash(payload.freqB()));
        } catch (Throwable ignored) {
            // 一次回显失败只影响显示
        }
    }

    /** 一条动作的值；没收到过就是空。 */
    public static Values of(BindAction action) {
        if (action == null) {
            return Values.empty();
        }
        return VALUES.getOrDefault(action, Values.empty());
    }

    public static boolean has(BindAction action) {
        return action != null && VALUES.containsKey(action);
    }

    /** 换世界/退服清空。 */
    public static void forget() {
        VALUES.clear();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String dash(String value) {
        return value == null || value.isEmpty() ? "-" : value;
    }
}

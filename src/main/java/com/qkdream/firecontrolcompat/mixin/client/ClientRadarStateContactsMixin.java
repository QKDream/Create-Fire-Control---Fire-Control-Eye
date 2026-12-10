package com.qkdream.firecontrolcompat.mixin.client;

import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.FireControlCompatDebug;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 客户端接触表判据：证明服务端注入的假目标确实到了客户端（{@code ClientRadarState#getContacts}）。
 *
 * <p>假目标 id 的高 32 位带 {@code 0x45534D44}（"ESMD"）标记，这里按 {@code toString()} 是否含
 * 该标记统计条数 —— 只用于判据，不参与渲染。</p>
 */
@Mixin(targets = "com.hooya.stabilizedturret.client.ClientRadarState")
public abstract class ClientRadarStateContactsMixin {

    private static long firecontrolcompat$lastLog;

    @Inject(method = "getContacts()Ljava/util/List;", at = @At("RETURN"), require = 0)
    private static void firecontrolcompat$logContacts(CallbackInfoReturnable<List<?>> info) {
        try {
            List<?> list = info.getReturnValue();
            if (list == null) {
                return;
            }
            long now = System.currentTimeMillis();
            if (now - firecontrolcompat$lastLog < 2000L) {
                return;
            }
            firecontrolcompat$lastLog = now;
            int fakes = 0;
            for (Object contact : list) {
                if (contact != null && contact.toString().contains("esmd")) {
                    fakes++;
                }
            }
            if (fakes > 0 || FireControlCompatDebug.verbose()) {
                FireControlCompat.LOGGER.info("esm: deceive client contacts={} fakes={} drawn={}",
                        list.size(), fakes, !list.isEmpty());
            }
        } catch (Throwable ignored) {
            // 判据失败不影响客户端
        }
    }
}

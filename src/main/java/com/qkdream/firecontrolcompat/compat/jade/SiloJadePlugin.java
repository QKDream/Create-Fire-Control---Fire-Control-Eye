package com.qkdream.firecontrolcompat.compat.jade;

import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.world.level.block.Block;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/**
 * 我方弹药的 Jade 插件入口（<b>软依赖</b>：Jade 不在时这个类根本不会被加载）。
 *
 * <h2>Jade 怎么发现插件（javap 实证 15.10.6）</h2>
 *
 * <p>{@code snownee.jade.util.CommonProxy#lambda$loadComplete$12} 扫
 * {@code ModFileScanData.getAnnotations()}，比对注解类型 {@code snownee/jade/api/WailaPlugin}，
 * 命中就 {@code Class.forName(类名)} → 判断 {@code IWailaPlugin.class.isAssignableFrom} →
 * 调 {@code register(IWailaCommonRegistration)} 与 {@code registerClient(IWailaClientRegistration)}。
 * 注解的 {@code value()} 有 {@code AnnotationDefault = ""}，所以只写 {@code @WailaPlugin} 也合法；
 * 这里显式给 {@code firecontrolcompat} 当配置分组名。</p>
 *
 * <h2>为什么是"软"的</h2>
 *
 * <ul>
 *   <li>这个类<b>不被我们自己的任何代码引用</b> —— 只有 Jade 的注解扫描会 {@code Class.forName} 它。
 *       Jade 缺席时没有任何代码路径碰到它，不会 {@code NoClassDefFoundError}；</li>
 *   <li>{@code build.ps1} 里 Jade 是可选的：包里有 Jade 才把这个包编进去，没有就跳过源文件，
 *       整个 mod 照样能构建、能跑。</li>
 * </ul>
 */
@WailaPlugin("firecontrolcompat")
public final class SiloJadePlugin implements IWailaPlugin {

    /**
     * 面包学的 silo head 方块类名。用 {@code Class.forName} 而不是直接写类字面量：
     * 这样本类对面包学也<b>没有编译期依赖</b>，两个 mod 的加载顺序怎么排都不会连带崩。
     */
    private static final String HEAD_BLOCK_CLASS =
            "net.mcreator.myfirstmod.block.GroundmissilelauncherheadBlock";

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        try {
            Class<? extends Block> headBlock =
                    Class.forName(HEAD_BLOCK_CLASS).asSubclass(Block.class);
            registration.registerBlockComponent(new SiloAmmoTooltipProvider(), headBlock);
            FireControlCompat.LOGGER.info(
                    "jade provider: registered=true block=mianbaos_modernwarfare:"
                            + "groundmissilelauncherhead uid={} provider={} class={}",
                    SiloAmmoTooltipProvider.UID,
                    SiloAmmoTooltipProvider.class.getSimpleName(), HEAD_BLOCK_CLASS);
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("jade provider: registered=false block={} reason={}",
                    HEAD_BLOCK_CLASS, String.valueOf(failure));
        }
    }
}

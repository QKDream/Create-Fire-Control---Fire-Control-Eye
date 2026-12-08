package com.qkdream.firecontrolcompat.mixin;

import com.qkdream.firecontrolcompat.BeamMissileCompat;
import com.qkdream.firecontrolcompat.WeaponHudLinker;
import net.mcreator.myfirstmod.block.AntiairmissilelauncherblockBlock;
import net.mcreator.myfirstmod.block.AntiairmissilelauncherleftBlock;
import net.mcreator.myfirstmod.block.AntiairmissilelauncherrightBlock;
import net.mcreator.myfirstmod.block.AntiairmissilelauncherthirdH1Block;
import net.mcreator.myfirstmod.block.AntiairmissilelauncherthirdH1sandBlock;
import net.mcreator.myfirstmod.block.AntiairmissilelauncherthirdH2Block;
import net.mcreator.myfirstmod.block.AntiairmissilelauncherthirdH2sandBlock;
import net.mcreator.myfirstmod.block.AntitankemissilelauncherBlock;
import net.mcreator.myfirstmod.block.Antitankemissilelauncherh2Block;
import net.mcreator.myfirstmod.block.AntitankmissilelaunchererxingLEFTBlock;
import net.mcreator.myfirstmod.block.AntitankmissilelaunchererxingRIGHTBlock;
import net.mcreator.myfirstmod.block.AntitankmissilelaunchersanxingBlock;
import net.mcreator.myfirstmod.block.AntitankmissilelaunchersixingBlock;
import net.mcreator.myfirstmod.block.AGMmissilemixedRACKBlock;
import net.mcreator.myfirstmod.block.AgmMissile1rackBlock;
import net.mcreator.myfirstmod.block.AgmMissile2rackBlock;
import net.mcreator.myfirstmod.block.AgmMissile3rackBlock;
import net.mcreator.myfirstmod.block.AgmMissile4rackBlock;
import net.mcreator.myfirstmod.block.AntiradiationmissilerackBlock;
import net.mcreator.myfirstmod.block.CruisemissilelowrackBlock;
import net.mcreator.myfirstmod.block.CruisemissilerackBlock;
import net.mcreator.myfirstmod.block.EarthpenetratorbombrackBlock;
import net.mcreator.myfirstmod.block.FarMissile1rackBlock;
import net.mcreator.myfirstmod.block.FarMissile2rackBlock;
import net.mcreator.myfirstmod.block.GroundmissilelauncherheadBlock;
import net.mcreator.myfirstmod.block.HighexplosiveguidedtorpedorackBlock;
import net.mcreator.myfirstmod.block.Jdam2rackBlock;
import net.mcreator.myfirstmod.block.MediumAIMmissile2rackBlock;
import net.mcreator.myfirstmod.block.Missile2rackBlock;
import net.mcreator.myfirstmod.block.MissilerackBlock;
import net.mcreator.myfirstmod.block.NuclearcruisemissilerackBlock;
import net.mcreator.myfirstmod.block.OpticalguidedmissilerackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The TAOV HUD-linker binds through {@code Item#useOn}, but these MCreator
 * launchers and weapon racks consume every main-hand click in
 * {@code Block#useWithoutItem}
 * (which runs before the held item's useOn in 1.21.1), so the linker never
 * receives the click. While the player is holding the linker or the ammunition
 * loading table, let the click pass through instead of running the reload logic, so
 * a launcher can be bound and recorded. Every air-defense launcher variant of the
 * 2.5.3 pack is listed, the three-tube H1/H2 (and their desert versions) included:
 * they all reload through the same procedures the missile mixins already hook.
 */
@Mixin({
        AntiairmissilelauncherblockBlock.class,
        AntiairmissilelauncherleftBlock.class,
        AntiairmissilelauncherrightBlock.class,
        AntiairmissilelauncherthirdH1Block.class,
        AntiairmissilelauncherthirdH1sandBlock.class,
        AntiairmissilelauncherthirdH2Block.class,
        AntiairmissilelauncherthirdH2sandBlock.class,
        AntitankemissilelauncherBlock.class,
        Antitankemissilelauncherh2Block.class,
        AntitankmissilelaunchererxingLEFTBlock.class,
        AntitankmissilelaunchererxingRIGHTBlock.class,
        AntitankmissilelaunchersanxingBlock.class,
        AntitankmissilelaunchersixingBlock.class,
        GroundmissilelauncherheadBlock.class,
        AgmMissile1rackBlock.class,
        AgmMissile2rackBlock.class,
        AgmMissile3rackBlock.class,
        AgmMissile4rackBlock.class,
        AGMmissilemixedRACKBlock.class,
        FarMissile1rackBlock.class,
        FarMissile2rackBlock.class,
        Missile2rackBlock.class,
        MediumAIMmissile2rackBlock.class,
        MissilerackBlock.class,
        OpticalguidedmissilerackBlock.class,
        AntiradiationmissilerackBlock.class,
        CruisemissilelowrackBlock.class,
        CruisemissilerackBlock.class,
        NuclearcruisemissilerackBlock.class,
        Jdam2rackBlock.class,
        EarthpenetratorbombrackBlock.class,
        HighexplosiveguidedtorpedorackBlock.class
})
public abstract class MianbaoLauncherLinkerUseMixin {

    @Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void firecontrolcompat$allowLinkerBinding(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hit,
            CallbackInfoReturnable<InteractionResult> cir) {
        /*
         * 独立分支（1.80 修 2.7.0 装填回归）：手持本模组弹种右键发射器时，装填就在这一层做完。
         *
         * 面包学 2.7.0 把 ...reloadProcedure#execute 变成重载（旧的 5 参只剩转发到
         * LegacyPre20261101...，新逻辑在带 BlockState 的 6 参版本里），按方法名注入的 @Inject
         * 不再确定落在方块真正调用的那个 execute 上，procedure 那条入口整个断开。方块的
         * useWithoutItem 一定先于它自己的 procedure 执行，所以装填改挂在这里最稳。
         *
         * 命中才改返回值并结束；未命中（包括面包学自己的弹种、空手、链接器）一律返回 false，
         * 原样继续走下面那段没有改动的共用判定。
         */
        if (BeamMissileCompat.tryLoadOnLauncherUse(level, pos, player)) {
            cir.setReturnValue(InteractionResult.SUCCESS);
            return;
        }
        if (WeaponHudLinker.isLinker(player.getMainHandItem())
                || com.qkdream.firecontrolcompat.AmmoClipboardItem.isClipboard(player.getMainHandItem())) {
            cir.setReturnValue(InteractionResult.PASS);
        }
    }
}

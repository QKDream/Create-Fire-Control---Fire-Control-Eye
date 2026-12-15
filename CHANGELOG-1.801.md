# 火控之眼 1.801 更新日志

> 1.80 之后的过渡版本：版本号升到 1.801（`neoforge.mods.toml` / `build.ps1` / `_pack_jar.ps1` / `_deploy_160.ps1` 同步），
> 产物为 `firecontrolcompat-1.801.jar`。协议与存档格式未改，可直接覆盖 1.80。

## 炮射导弹爆炸威力下调

`firecontrolcompat:atgm_mediumshell`（炮射导弹，`data/firecontrolcompat/munition_properties/projectiles/atgm_mediumshell.json`）：

| 项目 | 1.80 | 1.801 |
|---|---|---|
| `entity_damage`（直击/爆炸伤害） | 45.0 | **15.0** |
| `explosive_power`（爆炸半径） | 8.0 | **3.0** |

其余参数（穿深、金属射流 `jet_count`、初速、阻力）不变；`sfm_mediumshell` 与其它弹药未动。

## Vestalihy 光电接收器接入火控计算机

- 手持 **光电接收器（Photoreceiver）** 右键点击火控计算机方块：绑定到该计算机（写入它自己的 `scope_pos` NBT），
  聊天栏提示「光电接收器已绑定到火控计算机」，日志 `firecontrol-bound: receiver=<pos> controller=<pos> ok=true`。
- 9M119（Vestalihy `InvarMProjectile`）带着这份绑定发射后，不再走 Vestalihy 自己的光电瞄准线，
  而是按 **火控计算机当前的瞄准线**（`getMeasuredAimOrigin/Direction`）飞行；
  子层中的弹先经 `SubLevelPositions` 投影到世界坐标再计算。
- 日志判据：`firecontrol-bound: guide controller=<pos> receiver=<pos> shell=<id> speed=<…>`。
- 没绑到计算机的光电接收器仍按 Vestalihy 原逻辑工作（可选瞄准/光电/指挥镜方块）。

## 构建

- `Compilation OK! (794 classes)`，审计 `238 / 238 resolved`，`mixins.json` 首字节 `0x7B`。
- 部署：`firecontrolcompat-1.801.jar`，sha16 以 `_pack_jar.ps1` 输出为准。

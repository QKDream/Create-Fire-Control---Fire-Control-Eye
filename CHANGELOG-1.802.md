# 火控之眼 1.802 更新日志

> 适配上游 Create-Fire-Control 1.0.6（同时兼容 1.0.5.1）；版本号 1.801 → 1.802，产物 `firecontrolcompat-1.802.jar`。

## 适配 1.0.6（兼容 1.0.5.1）

- **连接显示器手动瞄准**：1.0.6 删除了 `aimTurretGroups(Vec3)`，改用 `aimTurretGroups(Contact, Vec3, boolean, boolean, boolean)`；
  我们的注入改为反射自适应：先试旧签名，没有就调 5 参新签名，两者都没有时只回中位并打一行 warn（不再崩溃）。
- **上游成员保护**：Mixins 插件在应用前检查目标方法/字段是否存在；缺失时跳过该 mixin 并打
  `compat: upstream-missing api=<成员> version=<版本> disabled=<Mixin>`（一次），不再抛 `InvalidAccessorException`。

## 恢复 RWR 雷达呼号（1.0.6 新 HUD）

- 1.0.6 用新的 `client.RwrHud`（400 单位圆盘 + 贴图标签）替换了旧的 `RadarHudRenderer#renderRwr`；
  新增注入在 `RwrHud#drawContacts` 的标签绘制处：有呼号的雷达画呼号文字，没呼号的保持上游贴图（AAA/RFL/MSL），
  同位置重复标签只画一次，导弹（MSL）仍用原贴图。
- 1.0.5.1 上仍走原来的 `RwrCallsignMixin`（旧 `renderRwr` 路径），互不影响。
- 判据：`rwr: callsign hud=1.0.6 labels=<n> callsigns=<n>`（1.0.6）或旧路径的行为不变。

## 其它

- 上游 1.0.6 新增的地形遮挡索引（`RadarTerrainIndex`）、弹药选择 HUD、挂架编辑器等与我们无冲突；
  我们的地形遮挡封装默认关闭，可后续评估复用。

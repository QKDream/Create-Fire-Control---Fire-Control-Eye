# 火控学 1.0.6 MZ 装弹机：弹药收集机制与外部弹药接入结论（读源码）

来源：`C:\Users\1\Documents\Codex\_firctrl_src\Create-Fire-Control-main`（1.0.6 源码，main 分支）。

## 结论：MZ 装弹机不支持外部弹药注册

### 1. 弹药清单是写死的枚举 `MzAmmo`

`content/loader/MzAmmo.java`
- `public enum MzAmmo { STANDARD("apfsds", true), AP, APDS, APFSDS, APHE, HE, HEF, HEAP, CANISTER, SMOKE, ANNIHILATION("annihilation", true) }`
- 每个常量在构造器里写死两个 `ResourceLocation`：
  - 非 internal：`cbcmodernwarfare:<name>_mediumcannon_cartridge` / `_round`
  - internal（STANDARD / ANNIHILATION）：`<create_fire_control 的 MOD_ID>:<name>_medium_cannon_cartridge` / `_round`
- `MzAmmo.of(ItemStack stack)`：只看物品注册 id 是否等于某个常量的 `cartridge`（或 fuzed `round`），否则返回 `null`。
- `MzAmmo.stack()` / `prepare(...)` 都是按枚举取 `BuiltInRegistries.ITEM` 里的对应物品。

⇒ 没有任何"注册表 / tag / 家族扫描 / 外部提供者"入口。

### 2. 所有存储、同步、渲染都用枚举类型

| 类:方法 | 用法 |
|---|---|
| `content/loader/MzRack.java` | 字段 `MzAmmo[] types` + `ItemStack[] stacks`；`insert(MzAmmo type, ItemStack)`、`count(MzAmmo)`、`request(MzAmmo)` 都以枚举为键 |
| `content/loader/MzLoaderBlockEntity#insertRound(ItemStack)`（:191） | `MzAmmo type = MzAmmo.of(cartridge); if (type == null ...) return false;` ⇒ 外部弹直接拒收 |
| `content/loader/MzShortcut`（record `(MzAmmo ammo, keyboard, advanced)`） | `save/load` 写 `ammo.name()`；`valid()` 用 `EnumSet<MzAmmo>`；`discover()` 只从枚举里发现 |
| `network/MzSettingsPayload`（:36/45） | 网络流用 `buf.writeEnum(row.ammo())` / `readEnum(MzAmmo.class)` ⇒ 枚举序数传输 |
| `client/renderer/MzLoaderRenderer` / `AzLoaderRenderer` / `Type10LoaderRenderer` | `EnumMap<MzAmmo, ItemStack>`，模型取 `ammoAt(slot)`/`MzAmmo::stack` |
| `client/MzSettingsScreen` | 列出 `MzAmmo.TYPES` 选弹 |
| `network/AmmoSelectionPayload` | `record AmmoSelectionPayload(MzAmmo ammo)`，HUD 显示选中的枚举 |

⇒ 要接外部弹药，必须改枚举本身（或上面整条链），不是"加一个 tag/注册"能解决的。

### 3. 我们现有中炮弹 / Vestalihy 9M114 中炮型

- 我们的中炮弹（`firecontrolcompat:atgm_mediumcannon_*`、`sap_mediumcannon_*`、`sfm_mediumcannon_*` 等，`firecontrolcompat` 命名空间）—— 不在枚举里。
- Vestalihy 9M114 中炮型（`vestalihy:invar_m_medium_cartridge` / `invar_m_medium_round`，`InvarMMediumCartridgeItem` / `InvarMMediumProjectile`）—— 不在枚举里。
- 现场行为：`MzLoaderBlockEntity#insertRound` 里 `MzAmmo.of()` 返回 null ⇒ 装不进去，也不会显示/可选。

## 探针

新增 `mixin/MzAmmoScanProbeMixin`（目标 `com.hooya.stabilizedturret.content.loader.MzAmmo`，`@Inject` 到 `of(ItemStack)` RETURN，只读、不改返回值）：
装弹机对这些物品调用 `MzAmmo.of` 时打一行：

```
mz: ammo scan id=firecontrolcompat:atgm_mediumcannon_cartridge ours=true vestalihy=false accepted=false
mz: ammo scan id=vestalihy:invar_m_medium_cartridge ours=false vestalihy=true accepted=false
```

（1.0.5.1 没有 `MzAmmo` 类，插件保护表会跳过该 mixin。）

## 替代方案（如果要真正做到）

1. **请上游开放**（推荐、最干净）：给 `MzAmmo` 加一个"外部弹药提供者"或改成 `Item -> type` 注册表（或读取 `cbcmodernwarfare:mediumcannon_*` / 任意实现了某个接口的物品），
   `MzLoaderBlockEntity`/`MzRack`/`MzShortcut` 的枚举换成 `Item`/`ResourceLocation`。这是上游改动的活。
2. **mixin 注入列表**（不推荐、改动面大）：需同时替换 `MzAmmo.of`、`MzRack`（`MzAmmo[]` → `ItemStack[]` 为主键）、`MzSettingsPayload` 编解码（`writeEnum`）、三个 loader 渲染器的 `EnumMap`、
   `MzShortcut` 持久化与 `AmmoSelectionPayload`。等于重写整条 MZ 链路，且与上游 1.0.6 后续版本极易冲突。
3. **映射到现有枚举**（不改上游字段的权宜）：让 `MzAmmo.of` 把我们的弹映射到最接近的现有枚举（如 HEAP），但那样装填器会用该枚举的默认弹、模型和后续产物都变成 CBC 的弹，丢失我们弹的制导/引信，**不可接受**。
4. 短期建议：保持现状（这是上游功能限制），等上游加接口；我们侧已加探针确认。


---

## 后续（2026-12-19）：议题搁置

已与上游作者确认：**不提供装弹机相关的单独外部接口**。

⇒ 本项（新 MZ 装弹机装入/显示/选择外部弹药）**搁置**；
   本模组保留只读探针（不影响任何行为），待未来出现扩展点再接入。


# Create Big Cannons: Autocannon Revolution

机械动力火炮：机炮弹药革命 — an addon for [Create Big Cannons](https://github.com/Cannoneers-of-Create/CreateBigCannons) adding modern autocannon munitions.

---

## 物品介绍 / Item Descriptions / Описание предметов

| 物品 | 中文 | English | Русский |
|------|------|---------|---------|
| **APFSDS Round** | 尾翼稳定脱壳穿甲弹。动能长杆穿透，穿深 9，机炮最高穿甲弹头。 | Fin-stabilized discarding sabot. Kinetic long-rod penetrator, pen 9. Highest AP round. | Бронебойный оперённый подкалиберный снаряд. Кинетический сердечник, пробитие 9. |
| **APHE Round** | 穿甲高爆弹。穿透后引爆，穿深 7，附带爆炸伤害。可装引信+灵魂火装置。 | Armor-piercing high-explosive. Penetrates then detonates, pen 7. Fuze + Soul Fire compatible. | Бронебойно-фугасный снаряд. Пробивает и взрывается, пробитие 7. |
| **SAP Round** | 半穿甲弹。兼顾穿透与爆炸，穿深 6。可装引信+灵魂火装置。 | Semi-armor-piercing. Balanced pen (6) and explosive filler. Fuze + Soul Fire compatible. | Полубронебойный снаряд. Сбалансированное пробитие (6). |
| **Shrapnel Round** | 榴霰弹。引爆释放 24 枚破片，散布 0.24，密集反人员。可装引信+灵魂火装置。 | Shrapnel shell. Releases 24 fragments on detonation, 0.24 spread, dense anti-personnel. | Шрапнельный снаряд. 24 поражающих элемента, разброс 0.24. |
| **Thermite Round** | 铝热剂弹头。撞击方块挖掘+引燃周围。可装灵魂火装置。 | Thermite warhead. Destroys impact block and ignites surroundings. Soul Fire compatible. | Термитный снаряд. Разрушает блок при попадании и поджигает область. |
| **Multi-Purpose Grenade** | 多用途榴弹。继承 CBC 现代战争的 HEAT 破甲行为：小型金属射流+爆炸，规模与穿甲（1）均小于原版 HEAT。可装引信/灵魂火装置。 | Multi-purpose HEAT grenade. Inherits CBC Modern Warfare HEAT behavior: small shaped-charge jet + explosion, smaller scale and penetration (1) than vanilla HEAT. | Многоцелевая граната. Кумулятивное поведение HEAT из CBC Modern Warfare: небольшая струя + взрыв, пробитие 1. |
| **Heavy Explosive Round** | 重爆弹。离膛后持续加速，命中前随飞行距离获得最高 +10 穿深（基础 6），命中后引发 APHE 式大威力爆炸。可装引信/灵魂火装置，支持高速弹药。 | Heavy explosive round. Accelerates after leaving the barrel and gains up to +10 penetration with flight distance (base 6), then detonates with a massive APHE-style blast. Fuze + Soul Fire compatible, HV compatible. | Тяжёлый фугасный снаряд. Разгоняется после вылета и получает до +10 пробития с дистанцией (база 6), затем мощный взрыв в стиле APHE. |
| **Frag Grenade** | 低速破片榴弹。速度极低，30 枚子破片全向散射，碰撞/5 tick 二次引爆大量破片。不可用于高速弹药。 | Low-velocity frag grenade. 30 submunitions, omnidirectional, dual-phase detonation. Not for HV cartridge. | Низкоскоростная осколочная граната. 30 суббоеприпасов, двухфазный подрыв. |
| **Smoke/Potion Round** | 烟雾/药水弹。无穿甲。空装时产生烟幕云团；装载滞留药水后释放药水云团。Shift 查看已装药水。不可装灵魂火装置。 | Smoke/potion round. No pen. Empty: smokescreen. Loaded with lingering potion: potion cloud. Shift to inspect. | Дымовой/зельевой снаряд. Без пробития. Пустой: дым. С зельем: облако эффектов. |
| **Soul Fire Device** | 灵魂火装置。与弹药合成，爆炸附加火焰+对 3×3×3 范围内生物造成 25% 最大生命伤害。与 Incendiary Tip 互斥。 | Soul fire device. Craft with ammo: adds fire field + 25% max HP damage in 3×3×3 area. Mutually exclusive with Incendiary Tip. | Устройство адского пламени. Добавляет огонь + 25% макс. HP урона в области 3×3×3. |
| **Universal Proximity Fuze** | 通用近炸引信。可堆叠，右键打开界面调节近炸距离；对 SABLE 结构、飞行中的导弹、CBC 武器拓展的鱼雷/火箭弹/深水炸弹/炸弹、TAOV 的 TAU 与地狱火近炸起爆。Shift 查看当前设定距离。 | Universal proximity fuze. Stackable; right-click to open the GUI and tune detonation distance. Detonates near SABLE structures, flying missiles, CBC Military Supplement torpedoes/rockets/depth charges/bombs, and TAOV TAU & Hellfire. Shift to inspect current range. | Универсальный неконтактный взрыватель. Настраиваемая дистанция подрыва; срабатывает у SABLE-конструкций, летящих ракет, торпед/ракет/глубинных бомб из CBC Military Supplement и ракет TAU и Hellfire из TAOV. |
| **High-Velocity Cartridge** | 高速机炮弹药。**初速 2 倍、穿透 2 倍**，支持除破片榴弹外所有弹头。未装弹头时外观为装药弹壳，装弹头后外观为标准弹药。 | High-velocity cartridge. **2x muzzle velocity and 2x penetration.** Accepts all rounds except Frag Grenade. Empty: filled case model; loaded: standard cartridge model. | Высокоскоростной патрон. **2x начальная скорость и 2x бронепробитие.** Принимает все снаряды кроме осколочной гранаты. |

---

## 弹药数据 / Ammunition Data / Характеристики боеприпасов

| 弹头 | 穿深 | 类型 | 可装引信 | 可装灵魂火 | 高速兼容 |
|------|------|------|----------|------------|----------|
| APFSDS | 9 | 动能穿甲 | ❌ | ❌ | ✅ |
| APHE | 7 | 穿甲高爆 | ✅ | ✅ | ✅ |
| SAP | 6 | 半穿甲 | ✅ | ✅ | ✅ |
| Shrapnel | — (24 枚破片 / 0.24 散布) | 破片杀伤 | ✅ | ✅ | ✅ |
| Thermite | — | 燃烧/挖掘 | ❌ | ✅ | ✅ |
| Multi-Purpose | 1 (破甲射流) | 破甲/爆炸 | ✅ | ✅ | ✅ |
| Heavy Explosive | 6 (+最高 10 距离加成) | 穿甲高爆 | ✅ | ✅ | ✅ |
| Frag Grenade | — (30 枚子破片) | 子母破片 | ❌ | ❌ | ❌ |
| Smoke/Potion | — | 烟雾/药水 | ✅ | ✅ | ✅ |

> **高速机炮弹药：** 弹头速度 ×2 **且穿透 ×2**（表内数值为基础值，装进高速机炮弹药后翻倍；重爆弹按最终有效穿透翻倍）。
> **HV rounds:** double the speeds **and** the penetration values above (Heavy Explosive doubles its final effective penetration).
> **Высокоскоростные патроны:** удваивают скорость **и** бронепробитие из таблицы.

**原版对比 / Vanilla comparison:** CBC 的 AP 机炮弹 — 穿深 2、韧性 1，纯动能、无引信、无爆炸（`data/createbigcannons/munition_properties/projectiles/ap_autocannon.json`）。

---

## 高速弹怎么做 / How to make high-velocity rounds

1. **老式高速弹壳（2.8fix4 之前就有）：** 机炮弹壳（已装药）+ 2 火药 → 高速机炮弹药（空壳）；再与任意弹头合成 → 高速机炮弹药。
2. **通用做法（推荐，兼容性最好）：** 先用 CBC 正常流程把我们的弹头装进**机炮弹药**（`createbigcannons:autocannon_cartridge`），再在合成栏里和**火药**一起升级 → 保留原弹壳，只把里面的弹头变成高速弹头。

第 2 种的外层物品仍是 `createbigcannons:` 命名空间的机炮弹药，因此**所有只收原版 CBC 弹药的附属机炮**（例如「机械动力：先进火控」控制下的面包军炮）都能装盒、开火，并且照样是 2 倍速度 + 2 倍穿透。

> 装火控的面包机炮时：2.8fix5 起老式高速弹壳也能直接装；如果没生效，请确认 `create_fire_control` 已安装（混入按它的存在门控）。

---

## 已删除 / Removed / Удалено

- ~~Smart Fuze 智能引信~~ (v1.09)
- ~~Fuze Controller 引信控制器~~ (v1.09)

---

## 依赖 / Dependencies / Зависимости

- Minecraft 1.21.1
- NeoForge 21.1+
- Create Big Cannons 5.11+
- Create 6.0+
- Ritchie's Projectile Library 2.1+
- CBC Modern Warfare 0.0.6+

可选 / Optional: SABLE、Vestalihy、CBC Military Supplement、TAOV Weapons（TAU/地狱火）、Create: Fire Control（火控面包机炮弹药兼容）— 通用近炸引信对结构、导弹、鱼雷、火箭弹、深水炸弹、炸弹的近炸功能需要它们。

## 链接 / Links / Ссылки

- GitHub: https://github.com/QKDream/Create-Big-Cannon-Autogun-Revolution
- Releases: https://github.com/QKDream/Create-Big-Cannon-Autogun-Revolution/releases
- Pages: https://qkdream.github.io/Create-Big-Cannon-Autogun-Revolution/

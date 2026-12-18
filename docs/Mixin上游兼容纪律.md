# 上游 Mixin 兼容纪律（第三次同类事故后定稿）

事故回顾：
1. 1.0.6 删除 `ConnectedDisplayBlockEntity.aimTurretGroups(Vec3)` —— `@Invoker` 抛 `InvalidAccessorException` 崩在加载阶段。
2. 成员保护最初用插件里的 `Class.forName` —— 在 `shouldApplyMixin` 提前加载目标类，`MixinTargetAlreadyLoadedException`。
3. 1.0.6 把 `StabilizerBindingHandler.findBindingCandidates(Level,BlockPos,Set,boolean)` 改成 5 参 —— 插件只按名字检查放行了，@Invoker 仍崩。

## 规则

1. **@Invoker / @Accessor / @Shadow 一律不用在会漂移的上游成员上**。
   - 需要调上游私有方法/读私有字段：写一个普通类（允许放在 mixin 包但不要注册进 `mixins.json`），
     `getDeclaredMethod` / `getDeclaredField` + `setAccessible(true)` 反射，按方法名枚举全部重载。
   - 调用时按参数表自适应：先试旧签名，再试新签名；找不到任何可用签名 ⇒ 返回中性值（空列表/null/false）
     + 打一行 `compat: upstream-missing api=<成员> version=<上游版本> disabled=<功能>`，**不崩**。
   - 参考实现：`mixin/StabilizerBindingCandidatesInvoker`、`mixin/ConnectedDisplayManualAimMixin`、`mixin/client/RwrCallsignHudMixin`。

2. **插件（`shouldApplyMixin`）里绝不能加载目标类**：禁止 `Class.forName` / `loadClass` / 上游类字面量。
   - 成员检查只用 `ClassLoader.getResourceAsStream(".../*.class")` + ASM（`readClassNode`），不触发类加载。
   - 只用 `FMLLoader.getLoadingModList()` / `ModList` 查模组版本与存在性。

3. **插件成员表按签名检查**：`UPSTREAM_MEMBERS` 条目格式 `类全名|field:名字` 或 `类全名|method:名字#参数个数`。
   - 方法条目一律带 `#参数个数`（如 `#4`）；缺参数个数视为任意重载（尽量避免）。
   - 1.0.5.1 有、1.0.6 没有的方法（如 `drawScaledCenteredString#7`）⇒ 自动跳过该 mixin。

4. **@Inject / @Redirect**：保留 `require = 0`（`mixins.json` 的 `injectors.defaultRequire=0`），找不到目标只跳过。

5. 每次上游更新：先拿新源码/jar，对 `UPSTREAM_MEMBERS` 里每个条目逐一核对（源码 grep 方法声明），
   再跑 `_fcx_inject_audit.py`（当前 dev 包是 1.0.5.1 / 玩家可能是 1.0.6，两边都要跑）。

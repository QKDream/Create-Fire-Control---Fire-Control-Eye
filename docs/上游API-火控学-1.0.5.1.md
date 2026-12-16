# 上游 API 参考 · 火控学 create-fire-control 1.0.5.1

> 全部签名由 `javap -p -cp create-fire-control-1.0.5.1.jar` 实读生成（不是凭记忆）。
> “我们已用”的判定：在本模组 `firecontrolcompat/src/main/java` 里能找到 `方法名(` 的调用点。
> jar 路径：`D:\.minecraft\versions\白菜包\mods\create-fire-control-1.0.5.1.jar`

## ① 控制器 / 绑定

### StabilizerControllerBlockEntity

- **private** `void selectAircraftWeapon(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 调用 ——【我们未用】
- **public** `net.minecraft.world.phys.Vec3 getInfraredAircraftOrigin()` — 读取 ——【我们未用】
- **public** `net.minecraft.world.phys.Vec3 getInfraredAircraftForward()` — 读取 ——【我们未用】
- **public** `void resetInfraredLockAfterLaunch()` — 调用 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity(net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState)` — 调用 ——【我们未用】
- **private** `void toggleAirToGroundLockFromWireless()` — 翻转 ——【我们未用】
- **private** `java.util.EnumSet<com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType> boundAircraftWeapons()` — 调用 ——【我们未用】
- **private** `void fireNextAircraftMissile()` — 调用 ——【我们未用】
- **private** `void fireDeferredAircraftRack(com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 调用 ——【我们未用】
- **private** `void fireAircraftRack(com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 调用 ——【我们未用】
- **private** `void notifyAircraftRackFireFailed()` — 调用 ——【我们未用】
- **private** `void fireNextAircraftRocket(boolean)` — 调用 ——【我们未用】
- **private** `void cycleAircraftWeapon()` — 循环切换 ——【我们未用】
- **private** `void cycleAircraftWeapon(int)` — 循环切换 ——【我们未用】
- **private** `void cycleGroundRadarTarget()` — 循环切换 ——【我们未用】
- **private** `void cycleAircraftRadarTarget()` — 循环切换 ——【我们未用】
- **private** `void selectNextAircraftRadarTarget(java.util.List<com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$RadarContact>, com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$AircraftRadarSight)` — 调用 ——【我们未用】
- **private** `void toggleAirToGroundLock(net.minecraft.server.level.ServerPlayer)` — 翻转 ——【我们未用】
- **private** `void toggleOpticalLock()` — 翻转 ——【我们未用】
- **public** `net.minecraft.server.level.ServerPlayer getAircraftMissileOperator()` — 读取 ——【我们已用】
- **private** `void acquireOpticalLock(net.minecraft.server.level.ServerPlayer)` — 调用 ——【我们未用】
- **private** `java.util.Set<java.util.UUID> ownControlledSubLevelIds()` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$GroundTargetSnapshot findAirToGroundTargetInPodFrame()` — 查找 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$GroundTargetSnapshot getAirToGroundTargetSnapshot()` — 读取 ——【我们已用】
- **public** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$GroundTargetSnapshot getAirToGroundLaunchTargetSnapshot()` — 读取 ——【我们未用】
- **package** `boolean isMissileLockVisible(net.minecraft.world.phys.Vec3, java.util.UUID, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.AABB, java.util.Set<java.util.UUID>, boolean)` — 判断 ——【我们未用】
- **package** `boolean isMissileLockPending(java.util.UUID)` — 判断 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$GroundTargetSnapshot resolveGroundTarget(java.util.UUID, java.util.Set<java.util.UUID>)` — 调用 ——【我们未用】
- **public** `void clearAirToGroundLock()` — 清空 ——【我们未用】
- **private** `void clearOpticalLock()` — 清空 ——【我们已用】
- **public** `boolean hasOpticalLock()` — 判断是否有 ——【我们已用】
- **public** `boolean isOpticalLockObscured()` — 判断 ——【我们已用】
- **public** `net.minecraft.world.phys.Vec3 getOpticalLockTarget()` — 读取 ——【我们已用】
- **public** `java.util.UUID getOpticalLockTargetId()` — 读取 ——【我们未用】
- **public** `java.util.UUID getRadarCameraAcquisitionId()` — 读取 ——【我们未用】
- **private** `void setRadarLockedTarget(java.util.UUID)` — 写入 ——【我们未用】
- **public** `com.hooya.stabilizedturret.network.TargetLockTelemetry getOpticalLockTelemetry()` — 读取 ——【我们未用】
- **public** `net.minecraft.world.phys.Vec3 getLockTargetVelocity(java.util.UUID, net.minecraft.world.phys.Vec3)` — 读取 ——【我们未用】
- **public** `com.hooya.stabilizedturret.network.TargetLockTelemetry getTargetLockTelemetry(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3)` — 读取 ——【我们未用】
- **public** `net.minecraft.world.phys.AABB getOpticalLockBounds()` — 读取 ——【我们已用】
- **private** `net.minecraft.world.phys.Vec3 opticalLockTarget()` — 调用 ——【我们未用】
- **private** `boolean lockedSubLevelStillExists(dev.ryanhcode.sable.sublevel.SubLevel)` — 调用 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$BearingSettings getBearingSettings(com.hooya.stabilizedturret.content.controller.BindingSlot, com.hooya.stabilizedturret.content.controller.BindingRef)` — 读取 ——【我们未用】
- **public** `void setBearingSettings(com.hooya.stabilizedturret.content.controller.BindingSlot, net.minecraft.core.BlockPos, double, double, double, boolean, boolean, net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.bearing.YawLimits)` — 写入 ——【我们未用】
- **public** `void setBearingSettings(com.hooya.stabilizedturret.content.controller.BindingSlot, net.minecraft.core.BlockPos, double, double, double, boolean, boolean, net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.bearing.YawLimits, int)` — 写入 ——【我们未用】
- **public** `void setPreviewBearingSettings(com.hooya.stabilizedturret.content.controller.BindingSlot, com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.bearing.PreviewBearingSettings)` — 写入 ——【我们未用】
- **public** `void applyGlobalBearingSettings(com.hooya.stabilizedturret.content.controller.BindingSlot, int, double, double, double, boolean, boolean, net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.bearing.YawLimits)` — 应用 ——【我们未用】
- **public** `void applySettings(double, double, double, double, boolean, boolean, boolean, boolean, double, double, double, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.controller.ScopePreset, boolean, boolean, double, boolean, boolean, boolean, double, double, double, double, double, double, double, com.hooya.stabilizedturret.content.controller.AircraftRadarAngles, com.hooya.stabilizedturret.content.controller.AircraftRadarPresets, com.hooya.stabilizedturret.content.controller.AircraftRadarCaptureAngles, double, double, double, double, double, double, double, double, boolean)` — 上游设置界面写回控制器（超长参数表） ——【我们已用】
- **public** `void queueWirelessInput(net.minecraft.server.level.ServerPlayer, net.minecraft.core.BlockPos, java.util.Set<java.lang.String>, java.util.Set<java.lang.String>)` — 调用 ——【我们未用】
- **private** `void clearAircraftRadarInput()` — 清空 ——【我们未用】
- **private** `void tickAircraftRadarInputs(com.hooya.stabilizedturret.content.controller.BindingRef, java.util.Map<?, ?>, java.util.BitSet)` — 调用 ——【我们未用】
- **private** `boolean acceptsAircraftRadarKey(com.hooya.stabilizedturret.network.AircraftRadarControlPayload$Action)` — 调用 ——【我们未用】
- **private** `void tickAircraftRocketRepeat()` — 调用 ——【我们未用】
- **public** `boolean hasPodBinding()` — 判断是否有 ——【我们未用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> getScopeReferenceBindings()` — 读取 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$VirtualScopeSolution virtualScopeGeometry()` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.BindingRef getScopePitchBinding()` — 读取 ——【我们未用】
- **public** `static void tick(net.minecraft.world.level.Level, net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState, com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity)` — 调用 ——【我们已用】
- **public** `void bind(com.hooya.stabilizedturret.content.controller.BindingSlot, com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们已用】
- **public** `com.hooya.stabilizedturret.content.controller.BindingSlot firstUnboundSlot()` — 调用 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.BindingRef getBinding(com.hooya.stabilizedturret.content.controller.BindingSlot)` — 读取某个绑定槽的目标（BindingRef，可为 null） ——【我们已用】
- **public** `boolean assignBearingRole(com.hooya.stabilizedturret.content.controller.BindingSlot, int, net.minecraft.core.BlockPos, com.hooya.stabilizedturret.content.controller.BindingSlot)` — 调用 ——【我们未用】
- **private** `static boolean isAssignableBearingRole(com.hooya.stabilizedturret.content.controller.BindingSlot)` — 判断 ——【我们未用】
- **private** `static boolean isPodBearingRole(com.hooya.stabilizedturret.content.controller.BindingSlot)` — 判断 ——【我们未用】
- **private** `void syncLegacyBearingBindings()` — 调用 ——【我们未用】
- **private** `static boolean isMissileDirectionAnchorSlot(com.hooya.stabilizedturret.content.controller.BindingSlot)` — 判断 ——【我们未用】
- **private** `void registerMissileDirectionAnchor(com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们未用】
- **private** `boolean isBoundMissileDirectionAnchor(com.hooya.stabilizedturret.content.controller.BindingRef)` — 判断 ——【我们未用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> getMissileLaunchers()` — 读取 ——【我们已用】
- **public** `com.hooya.stabilizedturret.content.controller.BindingRef getPrimaryLockLeadCannon()` — 读取 ——【我们未用】
- **public** `net.minecraft.world.phys.Vec3 getCannonLockLeadSightPoint(com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.CannonBallisticsCompat$ShotProfile, com.hooya.stabilizedturret.content.controller.CannonLeadSolver$Solution)` — 读取 ——【我们未用】
- **public** `net.minecraft.world.phys.Vec3 getCannonLockLeadSightPoint(com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.CannonBallisticsCompat$ShotProfile, com.hooya.stabilizedturret.content.controller.CannonLeadSolver$Solution, net.minecraft.world.phys.Vec3)` — 读取 ——【我们未用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> getCannonMountBindings()` — 读取 ——【我们已用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> getYawBearingBindings()` — 读取 ——【我们已用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> getPitchBearingBindings()` — 读取 ——【我们已用】
- **public** `boolean hasBearingBinding(com.hooya.stabilizedturret.content.controller.BindingRef)` — 判断是否有 ——【我们未用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> getAaMissileLaunchers()` — 读取 ——【我们已用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> getAircraftMissileRacks()` — 读取 ——【我们已用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> getAircraftRocketPods()` — 读取 ——【我们未用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> getCannonTurretPods()` — 读取 ——【我们未用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> getCountermeasureLaunchers()` — 读取 ——【我们未用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> getRemoteWeaponStations()` — 读取 ——【我们已用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> getIffTransponderBindings()` — 读取 ——【我们已用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> getAllFireControlBearingBindings()` — 读取 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType getSelectedAircraftWeapon()` — 读取 ——【我们已用】
- **public** `int getAircraftAmmoCount(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 读取 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$RocketImpactPrediction getRocketImpactPrediction()` — 读取 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.BindingRef getAntiRadiationSearchRack()` — 读取 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.BindingRef getNextAircraftBombRack()` — 读取 ——【我们未用】
- **public** `int getBearingGroupIndex(com.hooya.stabilizedturret.content.controller.BindingSlot, int)` — 读取 ——【我们未用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$BoundDevice> getBoundDevices()` — 读取 ——【我们未用】
- **public** `boolean unbindDevice(com.hooya.stabilizedturret.content.controller.BindingSlot, int, net.minecraft.core.BlockPos)` — 调用 ——【我们已用】
- **public** `boolean setCannonMountPodControl(net.minecraft.core.BlockPos, boolean)` — 写入 ——【我们未用】
- **public** `boolean isAircraftWeaponGuidanceReady(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 判断 ——【我们未用】
- **private** `boolean updateOpticalLock()` — 刷新 ——【我们未用】
- **private** `java.util.List<com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$TurretGroup> turretGroups()` — 调用 ——【我们已用】
- **private** `com.hooya.stabilizedturret.content.controller.BindingRef closestParentBearing(com.hooya.stabilizedturret.content.controller.BindingRef, java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef>)` — 调用 ——【我们已用】
- **private** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> parentBearings(com.hooya.stabilizedturret.content.controller.BindingRef, java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef>)` — 调用 ——【我们未用】
- **private** `double bearingSpatialDistance(com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们未用】
- **private** `int bearingChildDistance(com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们未用】
- **private** `static java.util.Comparator<com.hooya.stabilizedturret.content.controller.BindingRef> bindingOrder()` — 调用 ——【我们未用】
- **private** `java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> aimReferences(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$TurretGroup)` — 调用 ——【我们未用】
- **private** `int aimReferencePriority(com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$AimReference measureAimReference(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$TurretGroup)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$AimReference measureAimReference(com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们未用】
- **private** `boolean isBoundDirectionReference(com.hooya.stabilizedturret.content.controller.BindingRef)` — 判断 ——【我们未用】
- **private** `boolean isBoundForwardIndicator(com.hooya.stabilizedturret.content.controller.BindingRef)` — 判断 ——【我们未用】
- **private** `net.minecraft.world.phys.Vec3 measureForwardIndicatorDirection(com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.BindingRef getAimReferenceBinding()` — 读取 ——【我们未用】
- **private** `boolean hasAimReferenceBinding()` — 判断是否有 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.BindingRef getExclusiveHeavyCannonAimReference()` — 读取 ——【我们未用】
- **public** `boolean exclusivelyControlsHeavyCannon(net.minecraft.world.level.Level, net.minecraft.core.BlockPos)` — 调用 ——【我们未用】
- **public** `boolean blocksCompetingHeavyCannonAim(net.minecraft.world.level.Level, net.minecraft.core.BlockPos)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.network.AimGroupSessionPayload$GroupAim measuredAimGroup(com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$AimReference)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.network.AimGroupSessionPayload$GroupAim measuredCannonSightDirection(com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$AimReference)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.network.AimGroupSessionPayload$MuzzleFrame measuredMuzzleFrame(com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.CannonBallisticsCompat$ShotProfile)` — 调用 ——【我们未用】
- **private** `net.minecraft.world.phys.Vec3 requestedGroupDirection(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$TurretGroup, com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$AimReference)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.LaserRangeCompensation savedLaserRange(com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$GroupAimCommand requestedGroupAim(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$TurretGroup, com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$AimReference)` — 调用 ——【我们未用】
- **private** `net.minecraft.world.phys.Vec3 bearingAimPivot(com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们未用】
- **private** `net.minecraft.world.phys.Vec3 boundarySightDirection(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$TurretGroup, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `net.minecraft.world.phys.Vec3 remoteWeaponStationAimTarget(com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们未用】
- **private** `java.util.List<java.util.List<com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$TurretGroup>> aimClusters(java.util.List<com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$TurretGroup>)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$AimReference measureAimReference(java.util.List<com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$TurretGroup>)` — 调用 ——【我们未用】
- **private** `void applyAimDirectionFor(com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.BindingRef, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3)` — 应用 ——【我们未用】
- **private** `void applyAimDirectionFor(com.hooya.stabilizedturret.content.controller.BindingSlot, com.hooya.stabilizedturret.content.controller.BindingSlot, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3)` — 应用 ——【我们未用】
- **private** `net.minecraft.world.phys.Vec3 clampPitchRequestToTurret(com.hooya.stabilizedturret.content.controller.BindingSlot, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `net.minecraft.world.phys.Vec3 clampPitchRequestToTurret(com.hooya.stabilizedturret.content.controller.BindingRef, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `net.minecraft.world.phys.Vec3 turretUpFor(com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们未用】
- **private** `double applyAxisSign(com.hooya.stabilizedturret.content.controller.BindingSlot, double, org.joml.Vector3d)` — 应用 ——【我们未用】
- **private** `void commandBearing(com.hooya.stabilizedturret.content.controller.BindingSlot, double, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `void commandBearing(com.hooya.stabilizedturret.content.controller.BindingRef, boolean, double, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, double, double, double, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `void commandBearing(com.hooya.stabilizedturret.content.controller.BindingRef, boolean, double, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, double, double, double, net.minecraft.world.phys.Vec3, java.util.List<com.hooya.stabilizedturret.content.bearing.FiniteAimTarget>, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `net.minecraft.world.phys.Vec3 scaledBearingRequest(dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, double)` — 调用 ——【我们未用】
- **private** `static org.joml.Vector3d worldBearingAxis(dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity)` — 调用 ——【我们未用】
- **private** `static double signedBearingAngle(dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `static boolean isYawSlot(com.hooya.stabilizedturret.content.controller.BindingSlot)` — 判断 ——【我们未用】
- **private** `void removeInvalidBindings()` — 移除 ——【我们已用】
- **public** `void invalidateBindingsAt(net.minecraft.world.level.Level, net.minecraft.core.BlockPos)` — 调用 ——【我们已用】
- **public** `boolean isAircraftRadarActive()` — 机载雷达是否在工作（aircraftRadarPowered && hasAircraftRadar） ——【我们已用】
- **public** `boolean hasAircraftRadar()` — 是否有有效的 AIRCRAFT_RADAR 绑定（种类判据） ——【我们已用】
- **public** `boolean isRadarActive()` — 雷达总闸：机载看 aircraftRadarPowered，地面看雷达轴承能否解析 ——【我们已用】
- **public** `double getRadarRange()` — 地面雷达量程 ——【我们已用】
- **public** `double getRadarDepression()` — 地面雷达俯角 ——【我们已用】
- **public** `double getRadarElevation()` — 地面雷达仰角 ——【我们已用】
- **public** `double getRadarHudScale()` — 雷达 HUD 缩放 ——【我们未用】
- **public** `double getRadarHudX()` — 雷达 HUD X 偏移 ——【我们未用】
- **public** `double getRadarHudY()` — 雷达 HUD Y 偏移 ——【我们未用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$RadarContact> getRadarContacts()` — 当前接触表（List<RadarContact>） ——【我们已用】
- **public** `java.util.UUID getRadarLockedSubLevelId()` — 被锁定的子层 id ——【我们已用】
- **public** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$RadarContact getRadarContact(java.util.UUID)` — 按子层 id 取一条接触 ——【我们已用】
- **package** `long getRadarContactSampleTick()` — 读取 ——【我们未用】
- **public** `dev.ryanhcode.sable.sublevel.SubLevel getRadarLockedSubLevel()` — 被锁定的子层对象 ——【我们已用】
- **public** `net.minecraft.world.phys.Vec3 getRadarOrigin()` — 雷达原点（世界坐标） ——【我们已用】
- **public** `boolean isAircraftRadarMode()` — 等价于 isAircraftRadarActive（不是种类！） ——【我们已用】
- **public** `java.util.UUID getAircraftGuidanceTargetId()` — 读取 ——【我们未用】
- **public** `boolean hasAircraftEquipment()` — 是否装了机载设备（挂架非空） ——【我们未用】
- **public** `double getAircraftRadarRange()` — 读取 ——【我们已用】
- **public** `com.hooya.stabilizedturret.content.controller.AircraftRadarPresets getAircraftRadarPresets()` — 读取 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.AircraftRadarAngles getAircraftRadarSettingsAngles()` — 读取 ——【我们已用】
- **public** `com.hooya.stabilizedturret.content.controller.AircraftRadarCaptureAngles getAircraftRadarCaptureAngles()` — 读取 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.AircraftRadarKeys getAircraftRadarKeys()` — 读取 ——【我们未用】
- **public** `boolean setAircraftRadarKey(com.hooya.stabilizedturret.network.AircraftRadarControlPayload$Action, java.lang.String)` — 写入 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.AircraftRadarMode getAircraftRadarMode()` — 读取 ——【我们未用】
- **public** `long getAircraftHelmetSearchStart()` — 读取 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.AircraftRadarSector getAircraftRadarSector()` — 读取 ——【我们未用】
- **public** `double getAircraftProximityFuseRange()` — 读取 ——【我们未用】
- **public** `double getAircraftFuseSafetySeconds()` — 读取 ——【我们未用】
- **public** `double getAircraftRadarMinimumTargetSpeed()` — 读取 ——【我们未用】
- **public** `double getAircraftRadarHudScale()` — 读取 ——【我们未用】
- **public** `double getAircraftRadarHudX()` — 读取 ——【我们未用】
- **public** `double getAircraftRadarHudY()` — 读取 ——【我们未用】
- **public** `boolean isAircraftRocketSalvoMode()` — 判断 ——【我们未用】
- **public** `java.util.UUID getAircraftSelectedTargetId()` — 读取 ——【我们已用】
- **public** `net.minecraft.world.phys.Vec3 getAircraftVelocity()` — 读取 ——【我们未用】
- **public** `net.minecraft.world.phys.Vec3 getAircraftRadarForward()` — 读取 ——【我们已用】
- **public** `net.minecraft.world.phys.Vec3 getAircraftRadarUp()` — 读取 ——【我们已用】
- **private** `void updateAircraftVelocity()` — 刷新 ——【我们未用】
- **public** `float getRadarSweepDegrees()` — 读取 ——【我们未用】
- **private** `void toggleRadarLockFromWireless()` — 翻转 ——【我们未用】
- **public** `void toggleRadarLock(net.minecraft.server.level.ServerPlayer, java.util.UUID)` — 锁定/解锁一次（无线或指挥） ——【我们未用】
- **private** `void handleAircraftRadarInput(com.hooya.stabilizedturret.network.AircraftRadarControlPayload$Action)` — 调用 ——【我们未用】
- **private** `void moveAircraftRadarScan(net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `void toggleAircraftRadarPower()` — 翻转 ——【我们未用】
- **public** `void updateAircraftRadarAim(net.minecraft.server.level.ServerPlayer, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3)` — 刷新 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$AircraftRadarSight aircraftSight(net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `void setAircraftRadarSearchMode(com.hooya.stabilizedturret.content.controller.AircraftRadarMode)` — 写入 ——【我们未用】
- **private** `void rememberAircraftTwsSearch()` — 调用 ——【我们未用】
- **private** `void refreshAircraftRadarSector()` — 刷新 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.AircraftRadarSector$CaptureWindow updateAircraftCaptureWindow(net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.controller.AircraftRadarSector$Frame)` — 刷新 ——【我们未用】
- **private** `void toggleAircraftTrack()` — 翻转 ——【我们未用】
- **public** `void cancelAircraftHelmetSearch()` — 判断能否 ——【我们未用】
- **private** `void startAircraftTrack(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$RadarContact)` — 调用 ——【我们未用】
- **private** `void endAircraftTrack(boolean)` — 调用 ——【我们未用】
- **private** `boolean refreshAircraftTrack(net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.controller.AircraftRadarSector$Frame, long)` — 刷新 ——【我们未用】
- **private** `void updateRadarScan()` — 扫描一次（无参=委派；(Z) 是主体，612 行） ——【我们已用】
- **private** `void updateRadarScan(boolean)` — 扫描一次（无参=委派；(Z) 是主体，612 行） ——【我们已用】
- **private** `void resetAircraftRadarSearch()` — 调用 ——【我们未用】
- **private** `void centerAircraftRadarSearch()` — 调用 ——【我们未用】
- **private** `void addRadarMissileContacts(java.util.List<com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$RadarContact>, net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.controller.AircraftRadarSector$CaptureWindow, java.util.List<dev.ryanhcode.sable.sublevel.SubLevel>, java.util.Set<java.util.UUID>, java.util.Set<java.lang.String>, com.hooya.stabilizedturret.content.controller.AircraftRadarSector$Frame, double)` — 追加 ——【我们未用】
- **private** `void scanRadarMissiles(java.lang.Iterable<net.minecraft.world.entity.Entity>, java.util.List<com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$RadarContact>, net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.controller.AircraftRadarSector$CaptureWindow, java.util.Set<java.util.UUID>, java.util.Set<java.util.UUID>, java.util.Set<java.lang.String>, com.hooya.stabilizedturret.content.controller.AircraftRadarSector$Frame, double)` — 扫描 ——【我们未用】
- **private** `void addRadarMissileContact(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$RadarContact, java.util.List<com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$RadarContact>, java.util.Set<java.util.UUID>, net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.controller.AircraftRadarSector$CaptureWindow, com.hooya.stabilizedturret.content.controller.AircraftRadarSector$Frame, double)` — 追加 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$RadarContact radarMissileContact(net.minecraft.world.entity.Entity, java.util.Set<java.util.UUID>, java.util.Set<java.lang.String>, boolean)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$RadarContact virtualRadarMissileContact(com.hooya.stabilizedturret.content.missile.VirtualMissile, java.util.Set<java.util.UUID>, java.util.Set<java.lang.String>)` — 调用 ——【我们未用】
- **private** `static com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity$RadarContact radarMissileContact(java.util.UUID, net.minecraft.world.phys.AABB, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `java.util.List<java.util.Set<java.util.UUID>> radarConnectedClusters(java.util.List<dev.ryanhcode.sable.sublevel.SubLevel>, java.util.Set<java.util.UUID>)` — 调用 ——【我们未用】
- **private** `void beginRadarTopologyBuild(java.util.List<dev.ryanhcode.sable.sublevel.SubLevel>, java.util.Set<java.util.UUID>)` — 调用 ——【我们未用】
- **private** `void advanceRadarTopologyBuild(long)` — 调用 ——【我们未用】
- **private** `void cancelRadarTopologyBuild()` — 判断能否 ——【我们未用】
- **private** `static boolean hasUsableRadarBounds(dev.ryanhcode.sable.sublevel.SubLevel)` — 判断是否有 ——【我们未用】
- **private** `boolean inRadarSearchVolume(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.AABB, com.hooya.stabilizedturret.content.controller.AircraftRadarSector$Frame, com.hooya.stabilizedturret.content.controller.AircraftRadarSector$CaptureWindow, double)` — 调用 ——【我们未用】
- **private** `boolean withinAircraftRadarLimits(com.hooya.stabilizedturret.content.controller.AircraftRadarSector$Frame, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `void syncBearingHeadVisibility(java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef>, boolean)` — 调用 ——【我们未用】
- **private** `void syncConfiguredBearingHeadVisibility(com.hooya.stabilizedturret.content.controller.BindingSlot, java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef>)` — 调用 ——【我们未用】
- **private** `static void setBearingHeadHidden(dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity, boolean)` — 写入 ——【我们未用】
- **private** `void maintainBearings(com.hooya.stabilizedturret.content.controller.BindingSlot[], boolean, boolean)` — 调用 ——【我们未用】
- **private** `void maintainBearings(java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef>, boolean, boolean, boolean)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.bearing.custom.CustomBearingFireControl$Settings customStabilizerSettings(com.hooya.stabilizedturret.content.controller.BindingRef, boolean, boolean)` — 调用 ——【我们未用】
- **public** `net.minecraft.world.phys.Vec3 getCannonBallisticLaunchDirection(com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.CannonBallisticsCompat$ShotProfile, net.minecraft.world.phys.Vec3)` — 读取 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.BindingRef getCannonMountBinding()` — 读取 ——【我们未用】

### BindingSlot

- **public** `static com.hooya.stabilizedturret.content.controller.BindingSlot[] values()` — 调用 ——【我们已用】
- **public** `static com.hooya.stabilizedturret.content.controller.BindingSlot valueOf(java.lang.String)` — 调用 ——【我们已用】
- **private** `com.hooya.stabilizedturret.content.controller.BindingSlot(java.lang.String, java.lang.String)` — 调用 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.BindingSlot next()` — 调用 ——【我们已用】
- **private** `static com.hooya.stabilizedturret.content.controller.BindingSlot[] $values()` — 调用 ——【我们未用】

### BindingRef

- **private** `com.hooya.stabilizedturret.content.controller.BindingRef(net.minecraft.core.BlockPos, java.util.UUID, net.minecraft.resources.ResourceLocation, net.minecraft.resources.ResourceLocation, boolean, net.minecraft.world.level.block.entity.BlockEntity, java.util.UUID, java.util.UUID, net.minecraft.core.Direction)` — 调用 ——【我们未用】
- **public** `static com.hooya.stabilizedturret.content.controller.BindingRef capture(net.minecraft.world.level.Level, net.minecraft.core.BlockPos)` — 调用 ——【我们已用】
- **public** `static com.hooya.stabilizedturret.content.controller.BindingRef capture(com.hooya.stabilizedturret.content.bearing.custom.CustomBearingEntity)` — 调用 ——【我们已用】
- **public** `net.minecraft.core.BlockPos pos()` — 调用 ——【我们已用】
- **public** `com.hooya.stabilizedturret.content.controller.BindingRef refreshWirelessTerminal(net.minecraft.world.level.Level)` — 刷新 ——【我们未用】
- **public** `net.minecraft.world.level.block.entity.BlockEntity resolveRebuiltAirDefenseLauncher(net.minecraft.world.level.Level)` — 调用 ——【我们已用】
- **public** `net.minecraft.world.level.block.entity.BlockEntity resolve(net.minecraft.world.level.Level)` — 调用 ——【我们已用】
- **public** `boolean matches(net.minecraft.world.level.Level, net.minecraft.core.BlockPos)` — 调用 ——【我们已用】
- **public** `static com.hooya.stabilizedturret.content.controller.BindingRef load(net.minecraft.nbt.CompoundTag, java.lang.String)` — 调用 ——【我们已用】
- **public** `static com.hooya.stabilizedturret.content.controller.BindingRef loadTag(net.minecraft.nbt.CompoundTag)` — 调用 ——【我们已用】

**坑位提醒**：整台控制器 498 个成员，这里只列雷达/绑定/接触/机载相关的部分；完整签名用 javap -p 复现。
· `getRadarRange/Depression/Elevation/HudScale/HudX/HudY` 只对**地面**雷达有意义；机载另有 `getAircraftRadar*`。
· `isAircraftRadarMode()` 是 `isAircraftRadarActive()` 的别名（**不是种类**），判种类要用 `hasAircraftRadar()`。
· `getBlockPos()` 返回**子层内坐标**；与世界坐标比较必须走 `SubLevelPositions.worldCenter`。
· `updateRadarScan` 有两个重载：无参（7 行委派）与 `(Z)`（612 行主体）；注入时**必须写全描述符**。

## ② 输入 / 遥控

### RemoteInputTracker

- **public** `static void update(net.minecraft.server.level.ServerPlayer, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, net.minecraft.core.BlockPos, java.util.Set<java.lang.String>)` — 客户端上报：玩家此刻按着的键集合（写） ——【我们已用】
- **public** `static void update(net.minecraft.server.level.ServerPlayer, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, net.minecraft.core.BlockPos, java.util.Set<java.lang.String>, com.hooya.stabilizedturret.network.RemoteInputStatePayload$RangeSample)` — 客户端上报：玩家此刻按着的键集合（写） ——【我们已用】
- **public** `static void update(net.minecraft.server.level.ServerPlayer, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, net.minecraft.core.BlockPos, java.util.Set<java.lang.String>, com.hooya.stabilizedturret.network.RemoteInputStatePayload$RangeSample, java.util.List<com.hooya.stabilizedturret.content.remote.ControllerPulseQueue$Pulse>)` — 客户端上报：玩家此刻按着的键集合（写） ——【我们已用】
- **public** `static void update(net.minecraft.server.level.ServerPlayer, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, net.minecraft.core.BlockPos, java.util.Set<java.lang.String>, com.hooya.stabilizedturret.network.RemoteInputStatePayload$RangeSample, java.util.List<com.hooya.stabilizedturret.content.remote.ControllerPulseQueue$Pulse>, java.util.Set<java.lang.String>)` — 客户端上报：玩家此刻按着的键集合（写） ——【我们已用】
- **public** `static boolean isPressed(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, java.lang.String)` — 某个键此刻是否按着（控制器维度 / 关卡维度两个重载） ——【我们已用】
- **public** `static boolean usesPulses(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, java.lang.String)` — 该键是否走脉冲队列（手柄扳机类） ——【我们未用】
- **public** `static void clear(net.minecraft.server.level.ServerPlayer)` — 清掉某个玩家的按键/会话记录 ——【我们已用】
- **public** `static com.hooya.stabilizedturret.content.controller.NativeInputSnapshot snapshot(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, net.minecraft.core.BlockPos)` — 取一份原生输入快照（Level, Type, pos） ——【我们已用】
- **private** `static void prune()` — 调用 ——【我们已用】
- **public** `static void stopping(net.neoforged.neoforge.event.server.ServerStoppingEvent)` — 服务器停止时清理 ——【我们未用】
- **public** `static boolean isPressed(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, net.minecraft.core.BlockPos, java.lang.String)` — 某个键此刻是否按着（控制器维度 / 关卡维度两个重载） ——【我们已用】
- **private** `com.hooya.stabilizedturret.content.controller.RemoteInputTracker()` — 调用 ——【我们未用】

### RemoteControlTracker

- **public** `static void update(net.minecraft.server.level.ServerPlayer, boolean, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, net.minecraft.core.BlockPos)` — 客户端上报：玩家此刻按着的键集合（写） ——【我们已用】
- **public** `static com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity findController(net.minecraft.server.level.ServerPlayer)` — 查找 ——【我们已用】
- **public** `static com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity findInputController(net.minecraft.server.level.ServerPlayer)` — 按玩家找他正在操作的控制器 ——【我们已用】
- **public** `static boolean matchesActiveSession(net.minecraft.server.level.ServerPlayer, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, net.minecraft.core.BlockPos)` — 玩家是否处在这个 (type, hubPos) 会话里 ——【我们未用】
- **public** `static boolean matchesActiveHubSession(net.minecraft.server.level.ServerPlayer, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, net.minecraft.core.BlockPos)` — 调用 ——【我们未用】
- **public** `static java.util.List<net.minecraft.server.level.ServerPlayer> findActivePlayers(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity)` — 按控制器找全部正在遥控的玩家 ——【我们已用】
- **public** `static net.minecraft.server.level.ServerPlayer findActivePlayer(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type)` — 按控制器+类型找正在遥控的玩家 ——【我们已用】
- **public** `static void clear(net.minecraft.server.level.ServerPlayer)` — 清掉某个玩家的按键/会话记录 ——【我们已用】
- **private** `static boolean hasLiveController(net.minecraft.server.level.ServerPlayer, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, net.minecraft.core.BlockPos)` — 判断是否有 ——【我们未用】
- **private** `static void closePreviousViews(net.minecraft.server.level.ServerPlayer, com.hooya.stabilizedturret.content.controller.RemoteControlTracker$Session)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.RemoteControlTracker()` — 调用 ——【我们未用】

### ControllerKeyMappingCompat

- **public** `static java.lang.String signalForKeyboardKey(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, int, int)` — 键盘键码 → 信号名（NORMAL=keyUp / ADVANCED=buttonA / WIRELESS=key_XX） ——【我们已用】
- **public** `static java.lang.String signalForMouseButton(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, int)` — 鼠标键 → 信号名 ——【我们已用】
- **public** `static java.lang.String signalForMouseScroll(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, double)` — 滚轮 → 信号名 ——【我们已用】
- **public** `static java.util.Set<java.lang.String> signalsForMouseScroll(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, double)` — 滚轮 → 信号名集合 ——【我们未用】
- **public** `static net.minecraft.network.chat.Component displayKey(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, java.lang.String)` — 信号名 → 可显示的名字（Component） ——【我们已用】
- **public** `static java.util.Set<java.lang.String> pressedSignals(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type)` — 客户端此刻按着的上游键位集合 ——【我们已用】
- **public** `static java.util.Set<java.lang.String> observedSignals(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type)` — 客户端近期观察到的信号集合 ——【我们未用】
- **private** `static boolean physicalDown(net.minecraft.client.Minecraft, net.minecraft.client.KeyMapping)` — 调用 ——【我们未用】
- **private** `static java.lang.String normalSignalForKeyboardKey(int, int)` — 调用 ——【我们未用】
- **private** `static java.lang.String normalSignalForMouseButton(int)` — 调用 ——【我们未用】
- **private** `static net.minecraft.client.KeyMapping[] normalMappings(net.minecraft.client.Minecraft)` — 调用 ——【我们未用】
- **private** `static net.minecraft.client.KeyMapping normalMappingForSignal(java.lang.String)` — 调用 ——【我们未用】
- **private** `static java.lang.String advancedSignalForInput(java.lang.String, int)` — 调用 ——【我们未用】
- **private** `static com.hooya.stabilizedturret.client.ControllerKeyMappingCompat$InputBinding advancedBindingForSignal(java.lang.String)` — 调用 ——【我们未用】
- **private** `static boolean inputMatches(java.lang.Object, java.lang.String, int)` — 调用 ——【我们未用】
- **private** `static com.hooya.stabilizedturret.client.ControllerKeyMappingCompat$InputBinding inputBinding(java.lang.Object)` — 调用 ——【我们未用】
- **private** `static java.lang.Object[] advancedLayout()` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.client.ControllerKeyMappingCompat()` — 调用 ——【我们未用】

### RemoteTerminalDetector

- **public** `static boolean ownsTerminal(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity, net.minecraft.world.level.Level, net.minecraft.core.BlockPos, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type)` — 某个终端坐标是否属于该控制器 ——【我们未用】
- **public** `static boolean hasAnyTerminal(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity)` — 有没有任意终端 ——【我们未用】
- **public** `static boolean hasTerminal(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity, net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type)` — 该控制器上有没有这一类终端 ——【我们已用】
- **public** `static com.hooya.stabilizedturret.content.controller.BindingSlot slotFor(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type)` — 遥控器类型 → 绑定槽（BindingSlot） ——【我们已用】
- **private** `com.hooya.stabilizedturret.content.controller.RemoteTerminalDetector()` — 调用 ——【我们未用】

### DriveByWireCompat

- **public** `static java.lang.String[] keys(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type)` — 某一类遥控器的键名表 ——【我们已用】
- **public** `static java.lang.String[] names(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type)` — 某一类遥控器的显示名表 ——【我们已用】
- **public** `static java.lang.String translationKey(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, java.lang.String)` — 调用 ——【我们已用】
- **public** `static java.lang.String displayTranslationKey(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, java.lang.String)` — 调用 ——【我们已用】
- **public** `static java.lang.String descriptionKey(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, java.lang.String)` — 调用 ——【我们未用】
- **public** `static boolean isAvailable()` — drivebywire 是否在场（反射到了 ControllerSignalStore） ——【我们已用】
- **public** `static java.util.Map<?, ?> signals(net.minecraft.world.level.Level, net.minecraft.core.BlockPos)` — 读取 drivebywire 控制器方块的信号表（Map） ——【我们已用】
- **public** `static com.hooya.stabilizedturret.content.controller.DriveByWireCompat$SignalRead readSignals(net.minecraft.world.level.Level, net.minecraft.core.BlockPos)` — 带状态的信号读取（SignalRead） ——【我们未用】
- **public** `static int signal(java.util.Map<?, ?>, java.lang.String)` — 从信号表取某个键的强度（int） ——【我们已用】
- **public** `static boolean accepts(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type, java.lang.String)` — 这个键是否属于该类遥控器（WIRELESS = chordInputs 非空） ——【我们已用】
- **public** `static java.util.List<java.lang.String> keyList(com.hooya.stabilizedturret.content.controller.RemoteControllerCompat$Type)` — 某一类遥控器的键名 List ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.DriveByWireCompat()` — 调用 ——【我们未用】

**坑位提醒**：· `RemoteInputTracker` 只有“按 player **写**”（`update`）与“按控制器**读**”（`isPressed`），**没有**“按 player 读”；
  想按玩家查按键只能自建存储（我们就是因此有 `EsmHoldState`）。
· `RemoteInputTracker.update` 收的集合会被 `DriveByWireCompat.accepts(type,key)` 过滤；1.0.5.1 里 WIRELESS 走
  `ControllerInput.chordInputs`，所以 `key_82` 这种原始键码**能**通过。
· `signalForKeyboardKey` 三支不同：NORMAL→`normalSignalForKeyboardKey`（keyUp 体系）、ADVANCED→
  `advancedSignalForInput("KEYBOARD_KEY",…)`（buttonA 体系）、WIRELESS→`ControllerInput.channel`（key_XX 体系）。
· `ControllerKeyMappingCompat` 是**客户端**类，服务端不可直接调。
· `DriveByWireCompat.signals/signal` 是反射进 `edn.stratodonut.drivebywire.compat.ControllerSignalStore`；
  `isAvailable()` 为假时一律返回空表/0，不要把它当成“没信号”。

## ③ 雷达 / 接触

### RadarHudRenderer

- **private** `static com.hooya.stabilizedturret.client.RadarHudRenderer$ThreatPoint rwrThreatPoint(net.minecraft.client.Minecraft, com.hooya.stabilizedturret.client.ClientRadarState$Threat, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, int, int, int, int, double, float)` — 调用 ——【我们未用】
- **private** `static com.hooya.stabilizedturret.client.ClientRadarState$Contact searchFrameContact()` — 调用 ——【我们未用】
- **private** `static void renderRadarScope(net.minecraft.client.gui.GuiGraphics, net.minecraft.client.Minecraft)` — 调用 ——【我们未用】
- **private** `static void drawRadarTexture(net.minecraft.client.gui.GuiGraphics, int, int, int)` — 调用 ——【我们未用】
- **private** `static void drawSmoothContactCircle(net.minecraft.client.gui.GuiGraphics, int, int, float, int)` — 调用 ——【我们未用】
- **private** `static void drawMissile(net.minecraft.client.gui.GuiGraphics, int, int, int, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `static void drawRadarLockBars(net.minecraft.client.gui.GuiGraphics, int, int, int)` — 调用 ——【我们未用】
- **private** `static void drawRadarLockBars(net.minecraft.client.gui.GuiGraphics, int, int, int, int)` — 调用 ——【我们未用】
- **public** `static java.util.UUID findNearestContactToReticle()` — 查找 ——【我们未用】
- **private** `static com.hooya.stabilizedturret.client.RadarHudRenderer$ScreenPoint project(net.minecraft.client.Minecraft, net.minecraft.world.phys.Vec3, int, int, float)` — 调用 ——【我们已用】
- **package** `static com.hooya.stabilizedturret.client.RadarHudRenderer$CameraProjection cameraProjection(net.minecraft.client.Minecraft, double, float)` — 调用 ——【我们未用】
- **private** `static net.minecraft.network.chat.Component radarRangeText(double, boolean)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.client.RadarHudRenderer()` — 调用 ——【我们未用】

### GroundRadarEmitters

- **private** `com.hooya.stabilizedturret.content.controller.GroundRadarEmitters()` — 调用 ——【我们未用】

### RadarVisibility

- **public** `com.hooya.stabilizedturret.content.controller.RadarVisibility()` — 调用 ——【我们已用】
- **public** `java.util.Set<java.util.UUID> scan(net.minecraft.world.level.Level, net.minecraft.world.phys.Vec3, java.util.Set<java.util.UUID>, java.util.List<com.hooya.stabilizedturret.content.controller.RadarVisibility$Target>)` — 调用 ——【我们已用】
- **public** `com.hooya.stabilizedturret.content.controller.RadarVisibility$Result checkNow(net.minecraft.world.level.Level, net.minecraft.world.phys.Vec3, java.util.Set<java.util.UUID>, com.hooya.stabilizedturret.content.controller.RadarVisibility$Target)` — 调用 ——【我们已用】
- **public** `java.util.Set<java.util.UUID> scan(net.minecraft.world.level.Level, net.minecraft.world.phys.Vec3, java.util.Set<java.util.UUID>, java.util.List<com.hooya.stabilizedturret.content.controller.RadarVisibility$Target>, java.util.Set<java.util.UUID>)` — 调用 ——【我们已用】
- **private** `void evaluate(net.minecraft.server.level.ServerLevel, com.hooya.stabilizedturret.content.controller.RadarVisibility$Terrain, net.minecraft.world.phys.Vec3, java.util.Set<java.util.UUID>, com.hooya.stabilizedturret.content.controller.RadarVisibility$Target, long, java.util.Set<java.util.UUID>)` — 调用 ——【我们已用】
- **private** `void evaluate(net.minecraft.server.level.ServerLevel, com.hooya.stabilizedturret.content.controller.RadarVisibility$Terrain, net.minecraft.world.phys.Vec3, java.util.Set<java.util.UUID>, com.hooya.stabilizedturret.content.controller.RadarVisibility$Target, long, java.util.Set<java.util.UUID>, boolean)` — 调用 ——【我们已用】
- **private** `void prefetchMotion(net.minecraft.server.level.ServerLevel, com.hooya.stabilizedturret.content.controller.RadarVisibility$Terrain, net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.controller.RadarVisibility$Target, long, com.hooya.stabilizedturret.content.controller.RadarVisibility$Sample)` — 调用 ——【我们未用】
- **private** `static boolean clear(net.minecraft.server.level.ServerLevel, com.hooya.stabilizedturret.content.controller.RadarVisibility$Terrain, net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.controller.RadarVisibility$Target, java.util.Set<java.util.UUID>, com.hooya.stabilizedturret.content.controller.RadarVisibility$Progress, boolean)` — 清掉某个玩家的按键/会话记录 ——【我们已用】
- **private** `static boolean terrainClear(net.minecraft.server.level.ServerLevel, com.hooya.stabilizedturret.content.controller.RadarVisibility$Terrain, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, net.minecraft.core.BlockPos, com.hooya.stabilizedturret.content.controller.RadarVisibility$Progress, boolean, double)` — 调用 ——【我们未用】
- **private** `static void prefetch(net.minecraft.server.level.ServerLevel, com.hooya.stabilizedturret.content.controller.RadarVisibility$Terrain, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, double, double)` — 调用 ——【我们未用】
- **private** `static boolean blocked(net.minecraft.world.level.BlockGetter, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, net.minecraft.core.BlockPos, com.hooya.stabilizedturret.content.controller.RadarVisibility$Terrain)` — 调用 ——【我们已用】

### RadarMissileTarget

- **package** `com.hooya.stabilizedturret.content.controller.RadarMissileTarget(net.minecraft.world.entity.Entity, com.hooya.stabilizedturret.content.missile.VirtualMissile)` — 调用 ——【我们未用】
- **package** `static com.hooya.stabilizedturret.content.controller.RadarMissileTarget find(net.minecraft.server.level.ServerLevel, java.util.UUID)` — 找数学弹管理器 ——【我们已用】
- **package** `static com.hooya.stabilizedturret.content.controller.RadarMissileTarget findVirtual(net.minecraft.server.level.ServerLevel, java.util.UUID)` — 查找 ——【我们未用】
- **package** `static boolean isRadarMissile(net.minecraft.world.entity.Entity)` — 判断 ——【我们已用】
- **public** `com.hooya.stabilizedturret.content.missile.VirtualMissile virtual()` — 调用 ——【我们未用】

### ConnectedDisplayBlockEntity

- **public** `com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity(net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState)` — 调用 ——【我们未用】
- **public** `void setScanFilters(boolean, boolean, boolean)` — 写入 ——【我们未用】
- **public** `void setAutomaticMissileDefense(boolean)` — 写入 ——【我们未用】
- **public** `void setAutomaticMissileDefenseRange(double)` — 写入 ——【我们未用】
- **public** `void setMissileProximityRange(double)` — 写入 ——【我们未用】
- **public** `static double normalizeMissileDefenseRange(double)` — 调用 ——【我们未用】
- **public** `void setRadarRange(double)` — 写入 ——【我们未用】
- **public** `void toggleAutomaticMissileDefense()` — 翻转 ——【我们未用】
- **public** `void clearSelectedTarget()` — 清空 ——【我们未用】
- **public** `void requestManualFire()` — 调用 ——【我们未用】
- **public** `boolean requestMissileFire()` — 调用 ——【我们已用】
- **public** `boolean requestCruiseMissileFire()` — 调用 ——【我们未用】
- **public** `boolean requestBallisticMissileFire()` — 调用 ——【我们未用】
- **private** `net.minecraft.world.phys.Vec3 resolveMathematicalCruiseGroundTarget(net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **public** `void cycleCruiseMissileType()` — 循环切换 ——【我们未用】
- **public** `void cycleBallisticMissileType()` — 循环切换 ——【我们未用】
- **public** `boolean requestContextFire()` — 调用 ——【我们未用】
- **public** `boolean isScanningStructures()` — 判断 ——【我们未用】
- **public** `boolean isScanningLiving()` — 判断 ——【我们未用】
- **public** `boolean isScanningMissiles()` — 判断 ——【我们未用】
- **public** `boolean isAutomaticMissileDefense()` — 判断 ——【我们未用】
- **public** `double getAutomaticMissileDefenseRange()` — 读取 ——【我们未用】
- **public** `double getMissileProximityRange()` — 读取 ——【我们未用】
- **public** `double getRadarRange()` — 地面雷达量程 ——【我们已用】
- **public** `double getCannonFireRange()` — 读取 ——【我们未用】
- **public** `int getCannonFirePower()` — 读取 ——【我们未用】
- **public** `boolean hasBoundMissileLauncher()` — 判断是否有 ——【我们已用】
- **public** `boolean hasCruiseMissileAvailable()` — 判断是否有 ——【我们未用】
- **public** `boolean hasBallisticMissileAvailable()` — 判断是否有 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$WeaponCategory getSelectedWeapon()` — 读取 ——【我们已用】
- **public** `com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type getSelectedCruiseType()` — 读取 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.controller.MianbaoBallisticMissileCompat$Type getSelectedBallisticType()` — 读取 ——【我们未用】
- **public** `java.util.Set<com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type> getAvailableCruiseTypes()` — 读取 ——【我们未用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$CruiseStrikeTarget> getCruiseStrikeTargets()` — 读取 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$TargetKey getSelectedTarget()` — 读取 ——【我们已用】
- **public** `boolean isSelected(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact)` — 某个显示目标是否被选中 ——【我们已用】
- **public** `boolean isCruiseStrikeTarget(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact)` — 判断 ——【我们未用】
- **public** `net.minecraft.world.phys.Vec3 getRadarWorldOrigin()` — 读取 ——【我们已用】
- **public** `boolean isRadarMemoryActive()` — 判断 ——【我们未用】
- **public** `java.util.List<com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact> getContacts()` — 读取 ——【我们已用】
- **public** `long getContactSampleTick(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$TargetKey)` — 读取 ——【我们未用】
- **public** `static java.util.List<com.hooya.stabilizedturret.content.controller.RwrThreat> collectRwrRadarThreats(net.minecraft.world.level.Level, java.util.Set<java.util.UUID>, net.minecraft.world.phys.Vec3, double)` — 调用 ——【我们未用】
- **private** `static boolean isFreshRwrContact(long, long)` — 判断 ——【我们未用】
- **public** `com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact getContact(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$TargetKey)` — 读取 ——【我们已用】
- **public** `static java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> activeGroundRadarBindings(net.minecraft.world.level.Level)` — 调用 ——【我们未用】
- **private** `boolean isRadarActive()` — 雷达总闸：机载看 aircraftRadarPowered，地面看雷达轴承能否解析 ——【我们已用】
- **private** `net.minecraft.world.phys.Vec3 radarOrigin()` — 调用 ——【我们未用】
- **private** `void scan(long)` — 调用 ——【我们已用】
- **private** `void addContact(java.util.List<com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact>, com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$TargetKey, java.util.Set<java.util.UUID>, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.AABB, net.minecraft.world.phys.Vec3, long)` — 追加 ——【我们未用】
- **private** `void addContact(java.util.List<com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact>, com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$TargetKey, java.util.Set<java.util.UUID>, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.AABB, net.minecraft.world.phys.Vec3, long, boolean)` — 追加 ——【我们未用】
- **private** `void updateTrackedContacts(java.util.List<com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact>, long, java.util.Set<java.lang.String>, java.util.Set<java.util.UUID>)` — 刷新 ——【我们已用】
- **private** `boolean isContactTypeEnabled(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact)` — 判断 ——【我们未用】
- **private** `boolean isContactTypeEnabled(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$TargetKey, boolean)` — 判断 ——【我们未用】
- **private** `void scanMissiles(java.util.List<com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact>, net.minecraft.server.level.ServerLevel, net.minecraft.world.phys.Vec3, java.util.Set<java.util.UUID>, long, java.util.Set<java.lang.String>)` — 扫描 ——【我们未用】
- **private** `void engage(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact, long, boolean, boolean)` — 调用 ——【我们已用】
- **private** `void aimTurretGroups(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact, boolean)` — 调用 ——【我们未用】
- **private** `void aimTurretGroups(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact, net.minecraft.world.phys.Vec3, boolean)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$GroupAimRequest groupAimRequest(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$TurretGroup, com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact, net.minecraft.world.phys.Vec3, boolean)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact selectedContact()` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact nextAutomaticContact(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$TargetKey)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact nextMissileThreat()` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact nextTrackedMissileThreat()` — 调用 ——【我们未用】
- **private** `boolean isIncomingMissileThreat(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact)` — 判断 ——【我们未用】
- **package** `boolean isFriendlyFireControlMissile(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact)` — 判断 ——【我们未用】
- **private** `boolean isWithinMissileDefenseRange(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact)` — 判断 ——【我们未用】
- **private** `boolean canAutomaticallyAttack(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact)` — 判断能否 ——【我们未用】
- **private** `boolean isCreativePlayerContact(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact)` — 判断 ——【我们未用】
- **private** `boolean isFriendlyPlayerContact(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact, java.util.Set<java.lang.String>)` — 判断 ——【我们未用】
- **private** `boolean isLivingContactAlive(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact)` — 判断 ——【我们未用】
- **private** `boolean canAnyCannonAttack(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact)` — 判断能否 ——【我们未用】
- **private** `boolean clearLineToContact(net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact)` — 清空 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$AimSolution solveAim(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$AimSolution directAim(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$AimSolution directAim(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$AimSolution solveAim(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact, com.hooya.stabilizedturret.content.controller.CannonBallisticsCompat$ShotProfile)` — 调用 ——【我们未用】
- **private** `static com.hooya.stabilizedturret.content.bearing.custom.CustomBearingFireControl$Settings customStabilizerSettings(boolean, com.hooya.stabilizedturret.content.bearing.PreviewBearingSettings)` — 调用 ——【我们未用】
- **private** `void setCannonFire(boolean)` — 写入 ——【我们未用】
- **private** `void toggleCruiseStrikeTarget(com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$TargetKey, net.minecraft.world.phys.Vec3)` — 翻转 ——【我们未用】
- **private** `boolean trimCruiseStrikeTargets()` — 调用 ——【我们未用】
- **private** `void updateContacts(java.util.List<com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact>)` — 刷新 ——【我们未用】

**坑位提醒**：· `ConnectedDisplayBlockEntity` 295 个成员，只列接触/导弹/扫描相关的部分。
· `GroundRadarEmitters.active(Level)` 是“谁在照射”的**唯一**枚举入口，ARM 与 RWR 都从这里出发；
  要屏蔽某台雷达，注入点选这里（`isEmitting` 管单体、`active` 管列表）。
· `RadarHudRenderer` 是客户端渲染类，别在服务端碰。

## ④ 反辐射 / RWR

### AntiRadiationTargeting

- **public** `static boolean selected(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity)` — 反辐射模式是否已选 ——【我们已用】
- **public** `static boolean updateFrame(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity, net.minecraft.server.level.ServerPlayer, com.hooya.stabilizedturret.content.controller.AntiRadiationTargeting$Frame)` — 反辐射搜索帧推进 ——【我们未用】
- **public** `static void toggle(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity, net.minecraft.server.level.ServerPlayer)` — 反辐射模式开/关 ——【我们已用】
- **private** `static void acquire(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity, com.hooya.stabilizedturret.content.controller.AntiRadiationTargeting$State)` — 调用 ——【我们已用】
- **public** `static com.hooya.stabilizedturret.content.controller.BindingRef target(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity)` — 当前反辐射目标（BindingRef） ——【我们已用】
- **public** `static boolean searching(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity)` — 是否在搜索 ——【我们未用】
- **public** `static boolean enabled(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity)` — 反辐射是否启用 ——【我们已用】
- **public** `static void clear(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity)` — 清掉某个玩家的按键/会话记录 ——【我们已用】
- **private** `com.hooya.stabilizedturret.content.controller.AntiRadiationTargeting()` — 调用 ——【我们未用】

### RwrThreatCollector

- **public** `static java.util.List<com.hooya.stabilizedturret.content.controller.RwrThreat> collect(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity)` — 收集 RWR 威胁（按接收者） ——【我们已用】
- **private** `com.hooya.stabilizedturret.content.controller.RwrThreatCollector()` — 调用 ——【我们未用】

### RwrManagedMissiles

- **public** `static void track(net.minecraft.world.entity.Entity, java.util.Set<java.util.UUID>)` — 调用 ——【我们已用】
- **package** `static java.util.List<net.minecraft.world.entity.Entity> missiles(net.minecraft.server.level.ServerLevel)` — 当前数学弹列表 ——【我们已用】
- **public** `static java.util.Set<java.util.UUID> launcherStructure(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static java.util.List<com.hooya.stabilizedturret.content.controller.RwrThreat> collect(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity, java.util.Set<java.util.UUID>, net.minecraft.world.phys.AABB)` — 收集 RWR 威胁（按接收者） ——【我们已用】
- **public** `static void onServerStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent)` — 调用 ——【我们已用】
- **private** `com.hooya.stabilizedturret.content.controller.RwrManagedMissiles()` — 调用 ——【我们未用】

**坑位提醒**：· `RwrThreatCollector.collect(receiver)` 的名字是**接收者**，威胁里的 `position()` 是**来源**位置；
  要“关掉的那台不再报警”，必须按来源判（我们 `RwrThreatFilterMixin` 就是这么做的）。
· `AntiRadiationTargeting` 全部静态、以控制器为键；`target()` 返回 `BindingRef`，不是实体。

## ⑤ 数学弹

### MathematicalMissileManager

- **public** `static int activeCount()` — 活动数学弹数量 ——【我们已用】
- **public** `static double groundHeight(net.minecraft.server.level.ServerLevel, double, double)` — 调用 ——【我们未用】
- **public** `static boolean contains(net.minecraft.world.entity.Entity)` — 是否包含某个实体 ——【我们已用】
- **public** `static net.minecraft.server.level.ServerLevel root(net.minecraft.world.entity.Entity)` — 根实体 ——【我们已用】
- **public** `static net.minecraft.world.entity.Entity find(net.minecraft.server.level.ServerLevel, java.util.UUID)` — 找数学弹管理器 ——【我们已用】
- **public** `static java.util.List<net.minecraft.world.entity.Entity> missiles(net.minecraft.server.level.ServerLevel)` — 当前数学弹列表 ——【我们已用】
- **public** `static void capture(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent)` — 调用 ——【我们已用】
- **public** `static boolean advance(net.minecraft.world.entity.Entity)` — 推进一 tick ——【我们已用】
- **private** `static void advanceNativeEngine(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **private** `static void splitCluster(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **private** `static void collide(com.hooya.stabilizedturret.content.controller.MathematicalMissileManager$Shot)` — 调用 ——【我们未用】
- **private** `static net.minecraft.world.phys.Vec3 nearest(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3...)` — 调用 ——【我们已用】
- **private** `static void rotate(net.minecraft.world.entity.Entity, net.minecraft.world.phys.Vec3, boolean)` — 调用 ——【我们已用】
- **private** `static float lerpRotation(float, float)` — 调用 ——【我们未用】
- **public** `static void sync(net.neoforged.neoforge.event.tick.ServerTickEvent$Post)` — 调用 ——【我们已用】
- **public** `static void stop(net.neoforged.neoforge.event.server.ServerStoppingEvent)` — 调用 ——【我们已用】
- **private** `static boolean finite(net.minecraft.world.phys.Vec3)` — 调用 ——【我们已用】
- **private** `com.hooya.stabilizedturret.content.controller.MathematicalMissileManager()` — 调用 ——【我们未用】

**坑位提醒**：· 管理器以**根实体**为键；子层里的弹要用根实体查。
· `advance` 由上游自己每 tick 调，外部不要重复调用。

## ⑥ 制导 / 拦截

### GuidedMissileFlight

- **private** `com.hooya.stabilizedturret.content.controller.GuidedMissileFlight()` — 调用 ——【我们未用】
- **public** `static com.hooya.stabilizedturret.content.controller.GuidedMissileFlight$Step step(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, boolean, boolean)` — 调用 ——【我们未用】
- **public** `static int smokeCount(net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **public** `static net.minecraft.world.phys.Vec3 smokePosition(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, int)` — 调用 ——【我们未用】
- **public** `static double smokeTimeFraction(net.minecraft.world.phys.Vec3, int)` — 调用 ——【我们未用】

### MovingTargetIntercept

- **private** `com.hooya.stabilizedturret.content.controller.MovingTargetIntercept()` — 调用 ——【我们未用】
- **package** `static com.hooya.stabilizedturret.content.controller.MovingTargetIntercept$Solution solve(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, double, double, double, boolean, double, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3)` — 调用 ——【我们已用】
- **private** `static double speedError(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, double, double, double, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, double)` — 调用 ——【我们未用】
- **private** `static net.minecraft.world.phys.Vec3 requiredVelocity(net.minecraft.world.phys.Vec3, double, double, double)` — 调用 ——【我们未用】
- **private** `static boolean isFinite(net.minecraft.world.phys.Vec3)` — 判断 ——【我们已用】

### AcceleratingMissileIntercept

- **private** `com.hooya.stabilizedturret.content.controller.AcceleratingMissileIntercept()` — 调用 ——【我们未用】
- **public** `static com.hooya.stabilizedturret.content.controller.AcceleratingMissileIntercept$Solution solve(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.controller.AcceleratingMissileIntercept$SpeedProfile, int, int)` — 调用 ——【我们已用】
- **private** `static double firstRootInTick(double, double, double)` — 调用 ——【我们未用】
- **private** `static double rootInTick(double)` — 调用 ——【我们未用】
- **public** `static net.minecraft.world.phys.Vec3 targetPositionAt(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, long, long)` — 调用 ——【我们未用】
- **public** `static net.minecraft.world.phys.Vec3 guide(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.controller.AcceleratingMissileIntercept$SpeedProfile, int, int, double)` — 调用 ——【我们未用】
- **package** `static net.minecraft.world.phys.Vec3 guide(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.content.controller.AcceleratingMissileIntercept$SpeedProfile, int, int, double, double)` — 调用 ——【我们未用】
- **public** `static net.minecraft.world.phys.Vec3 acquire(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, double, double)` — 调用 ——【我们已用】
- **private** `static net.minecraft.world.phys.Vec3 acquire(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, double, double, double)` — 调用 ——【我们已用】
- **public** `static net.minecraft.world.phys.Vec3 rotateTowards(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3, double)` — 调用 ——【我们已用】
- **private** `static boolean isFinite(net.minecraft.world.phys.Vec3)` — 判断 ——【我们已用】

**坑位提醒**：· 这三个都是**纯计算**工具类，不改世界状态；可安全在服务端调用。
· 参数里的速度/加速度单位是 **格/tick**（不是格/秒），换算错会得到“追不上”的假象。

## ⑦ 机载 / 面包学兼容

### MianbaoAircraftCompat

- **private** `static java.util.Map<net.minecraft.resources.ResourceLocation, com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType> loadedBlocks()` — 调用 ——【我们未用】
- **private** `static java.util.Map<net.minecraft.resources.ResourceLocation, com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType> missileEntities()` — 调用 ——【我们未用】
- **private** `static void registerVariants(java.util.Map<net.minecraft.resources.ResourceLocation, com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType>, com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType, java.lang.String...)` — 调用 ——【我们未用】
- **private** `static java.util.Set<net.minecraft.resources.ResourceLocation> rackBlocks()` — 调用 ——【我们未用】
- **public** `static boolean isRack(net.minecraft.world.level.block.state.BlockState)` — 判断 ——【我们已用】
- **public** `static boolean isRadar(net.minecraft.world.level.block.state.BlockState)` — 判断 ——【我们未用】
- **public** `static boolean isSameRackVariant(net.minecraft.resources.ResourceLocation, net.minecraft.resources.ResourceLocation)` — 判断 ——【我们未用】
- **public** `static com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType weaponAt(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们已用】
- **public** `static int ammoCount(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 调用 ——【我们已用】
- **public** `static boolean isMissile(net.minecraft.world.entity.Entity)` — 是否导弹实体 ——【我们已用】
- **public** `static boolean isAirToGroundMissile(net.minecraft.world.entity.Entity)` — 判断 ——【我们已用】
- **public** `static boolean isAirToAir(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 判断 ——【我们未用】
- **public** `static boolean isInfrared(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 判断 ——【我们未用】
- **public** `static boolean isRadarGuided(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 判断 ——【我们未用】
- **public** `static boolean isAirToGround(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 判断 ——【我们未用】
- **public** `static boolean isLaserGuided(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 判断 ——【我们未用】
- **public** `static boolean isAntiRadiation(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 判断 ——【我们未用】
- **public** `static boolean isOpticalGuided(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 判断 ——【我们未用】
- **public** `static com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType typeOf(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **package** `static com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType weaponForEntityId(net.minecraft.resources.ResourceLocation)` — 调用 ——【我们未用】
- **public** `static int lifetimeTicks(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 调用 ——【我们未用】
- **public** `static int airToAirBurnTicks(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 调用 ——【我们未用】
- **public** `static int maneuverDelayTicks(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 调用 ——【我们未用】
- **public** `static double maximumSpeedBlocksPerTick(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 调用 ——【我们未用】
- **public** `static int accelerationTicks(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 调用 ——【我们未用】
- **public** `static com.hooya.stabilizedturret.content.controller.AcceleratingMissileIntercept$SpeedProfile speedProfile(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType, double)` — 调用 ——【我们未用】
- **public** `static com.hooya.stabilizedturret.content.controller.AcceleratingMissileIntercept$SpeedProfile speedProfile(net.minecraft.world.entity.Entity, double)` — 调用 ——【我们未用】
- **public** `static double maxTurnRadians(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 调用 ——【我们未用】
- **package** `static double turnRadiusScale(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 调用 ——【我们未用】
- **public** `static double maxLateralAcceleration(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 调用 ——【我们未用】
- **public** `static double interceptMaxTurnRadians(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType, double)` — 调用 ——【我们未用】
- **public** `static boolean fireOne(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 面包学防空：发射一发（三个重载） ——【我们已用】
- **public** `static net.minecraft.world.phys.Vec3 muzzle(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们已用】
- **public** `static net.minecraft.world.phys.Vec3 carrierVelocityAtMuzzle(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们未用】
- **public** `static net.minecraft.world.phys.Vec3 carrierVelocityAtPoint(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef, net.minecraft.world.phys.Vec3)` — 调用 ——【我们已用】
- **public** `static net.minecraft.world.phys.Vec3 launchDirection(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们已用】
- **public** `static double spawnDistanceSqr(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef, net.minecraft.world.entity.Entity)` — 调用 ——【我们已用】
- **private** `static net.minecraft.world.phys.Vec3 localMuzzle(com.hooya.stabilizedturret.content.controller.BindingRef, net.minecraft.world.level.block.state.BlockState)` — 调用 ——【我们已用】
- **private** `static java.util.Optional<java.lang.reflect.Method> findFireMethod(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 查找 ——【我们未用】
- **private** `static net.minecraft.resources.ResourceLocation blockId(net.minecraft.world.level.block.state.BlockState)` — 调用 ——【我们已用】
- **private** `static net.minecraft.resources.ResourceLocation id(java.lang.String)` — 调用 ——【我们已用】
- **private** `com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat()` — 调用 ——【我们未用】

### MianbaoAirDefenseCompat

- **public** `static boolean isLauncher(net.minecraft.world.level.block.state.BlockState)` — 判断 ——【我们已用】
- **public** `static boolean isLauncherId(net.minecraft.resources.ResourceLocation)` — 判断 ——【我们未用】
- **public** `static boolean isBoundLauncherPresent(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 判断 ——【我们未用】
- **public** `static boolean isMissile(net.minecraft.world.entity.Entity)` — 是否导弹实体 ——【我们已用】
- **public** `static boolean isHighSpeedMissile(net.minecraft.world.entity.Entity)` — 是否高速弹 ——【我们未用】
- **public** `static boolean isMissileType(net.minecraft.world.entity.EntityType<?>)` — 判断 ——【我们未用】
- **public** `static float nativeExplosionStrength(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static int getLifetimeTicks(net.minecraft.world.entity.Entity)` — 读取 ——【我们未用】
- **public** `static com.hooya.stabilizedturret.content.controller.AcceleratingMissileIntercept$SpeedProfile speedProfile(double)` — 调用 ——【我们未用】
- **public** `static com.hooya.stabilizedturret.content.controller.AcceleratingMissileIntercept$SpeedProfile speedProfile(net.minecraft.world.entity.Entity, double)` — 调用 ——【我们未用】
- **public** `static int guidanceDelayTicks()` — 调用 ——【我们未用】
- **public** `static double maxTurnRadians()` — 调用 ——【我们未用】
- **public** `static double maxTurnRadians(double)` — 调用 ——【我们未用】
- **public** `static boolean isAnyFireControlMissile(net.minecraft.world.entity.Entity)` — 判断 ——【我们已用】
- **private** `static boolean classifyMissile(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static int getAmmoCount(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 读取 ——【我们已用】
- **public** `static boolean hasOrdinaryRound(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 判断是否有 ——【我们已用】
- **public** `static int getRadarAmmoCount(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 面包学防空：雷达弹药数 ——【我们已用】
- **public** `static boolean fireOne(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 面包学防空：发射一发（三个重载） ——【我们已用】
- **public** `static boolean fireOne(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity)` — 面包学防空：发射一发（三个重载） ——【我们已用】
- **public** `static net.minecraft.world.phys.Vec3 getLauncherMuzzlePosition(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 读取 ——【我们已用】
- **public** `static net.minecraft.world.phys.Vec3 getLauncherDirection(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 读取 ——【我们已用】
- **public** `static double getLauncherSpawnDistanceSqr(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef, net.minecraft.world.entity.Entity)` — 读取 ——【我们已用】
- **public** `static net.minecraft.world.phys.Vec3 getTargetVelocity(dev.ryanhcode.sable.sublevel.SubLevel, net.minecraft.world.phys.Vec3)` — 读取 ——【我们未用】
- **package** `static java.lang.String fireProcedureClass(net.minecraft.world.level.block.entity.BlockEntity, java.lang.String)` — 调用 ——【我们未用】
- **private** `static java.util.Optional<java.lang.reflect.Method> findFireMethod(java.lang.String)` — 查找 ——【我们未用】
- **private** `static com.hooya.stabilizedturret.content.controller.MianbaoAirDefenseCompat$LauncherContext resolve(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们已用】
- **private** `static net.minecraft.core.Direction facing(net.minecraft.world.level.block.state.BlockState)` — 调用 ——【我们已用】
- **package** `static net.minecraft.world.phys.Vec3 localDirection(net.minecraft.world.level.block.state.BlockState)` — 调用 ——【我们未用】
- **private** `static net.minecraft.resources.ResourceLocation id(java.lang.String)` — 调用 ——【我们已用】
- **private** `com.hooya.stabilizedturret.content.controller.MianbaoAirDefenseCompat()` — 调用 ——【我们未用】

### MianbaoCruiseMissileCompat

- **public** `static boolean isBindingTarget(net.minecraft.world.level.block.state.BlockState)` — 判断 ——【我们未用】
- **public** `static boolean isSiloHead(net.minecraft.world.level.block.state.BlockState)` — 判断 ——【我们已用】
- **public** `static boolean isValidSilo(net.minecraft.world.level.Level, net.minecraft.core.BlockPos)` — 判断 ——【我们未用】
- **public** `static com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type blockType(net.minecraft.world.level.block.state.BlockState)` — 调用 ——【我们未用】
- **public** `static com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type missileType(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static boolean isMissile(net.minecraft.world.entity.Entity)` — 是否导弹实体 ——【我们已用】
- **public** `static boolean isRadarMissile(net.minecraft.world.entity.Entity)` — 判断 ——【我们已用】
- **public** `static boolean wasDetonated(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static boolean isMissileType(net.minecraft.world.entity.EntityType<?>)` — 判断 ——【我们未用】
- **public** `static com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type availableType(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们未用】
- **public** `static boolean hasType(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type)` — 判断是否有 ——【我们未用】
- **public** `static net.minecraft.world.phys.Vec3 getLaunchPosition(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 读取 ——【我们未用】
- **public** `static net.minecraft.world.phys.Vec3 getLaunchDirection(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 读取 ——【我们未用】
- **public** `static double spawnDistanceSqr(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef, net.minecraft.world.entity.Entity)` — 调用 ——【我们已用】
- **public** `static boolean fire(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef, com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type, net.minecraft.world.phys.Vec3)` — 调用 ——【我们已用】
- **public** `static void writeNativeTarget(net.minecraft.world.entity.Entity, com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **public** `static void runNativeFlight(net.minecraft.world.entity.Entity, com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type)` — 调用 ——【我们未用】
- **public** `static void synchronizeNativeFlightAge(net.minecraft.world.entity.Entity, com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type, int)` — 调用 ——【我们未用】
- **public** `static void refreshNativeFlightOrigin(net.minecraft.world.entity.Entity)` — 刷新 ——【我们未用】
- **private** `static com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$NativeFlightOriginFields resolveNativeFlightOriginFields(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static void detonate(net.minecraft.world.entity.Entity)` — 调用 ——【我们已用】
- **public** `static void detonate(net.minecraft.world.entity.Entity, net.minecraft.world.phys.Vec3)` — 调用 ——【我们已用】
- **package** `static boolean playNativeNuclearEffects(net.minecraft.server.level.ServerLevel, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **package** `static boolean startNativeNuclearTerrain(net.minecraft.server.level.ServerLevel, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **package** `static java.lang.Boolean isNativeNuclearTerrainActive(net.minecraft.server.level.ServerLevel, net.minecraft.world.phys.Vec3)` — 判断 ——【我们未用】
- **private** `static void logNativeNuclearTerrainFailure(java.lang.String, java.lang.Throwable)` — 调用 ——【我们未用】
- **public** `static float visualStrength(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static void loadUnsupportedSiloMissile(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent$RightClickBlock)` — 调用 ——【我们未用】
- **private** `static boolean fireBlock(com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$LauncherContext, com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type)` — 调用 ——【我们未用】
- **private** `static boolean fireSilo(com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$LauncherContext, com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `static boolean spawnCustomSiloMissile(com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$LauncherContext, com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `static boolean spawnAndConsume(com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$LauncherContext, com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `static void playLaunchSound(com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$LauncherContext, net.minecraft.server.level.ServerLevel, com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type, net.minecraft.world.phys.Vec3)` — 调用 ——【我们已用】
- **package** `static void playMathematicalIgnition(net.minecraft.world.entity.Entity, com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type, double, double)` — 调用 ——【我们未用】
- **package** `static void clearSiloAmmo(net.minecraft.world.level.block.entity.BlockEntity, com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type)` — 清空 ——【我们未用】
- **private** `static void writeNativeTarget(net.minecraft.world.level.block.entity.BlockEntity, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **package** `static com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type loadedSiloType(net.minecraft.world.level.block.entity.BlockEntity)` — 调用 ——【我们未用】
- **package** `static boolean nativeSlotsEmpty(net.minecraft.world.level.block.entity.BlockEntity)` — 调用 ——【我们未用】
- **private** `static com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$Type itemType(net.minecraft.world.item.Item)` — 调用 ——【我们未用】
- **private** `static com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$LauncherContext resolve(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef)` — 调用 ——【我们已用】
- **private** `static com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$LaunchProfile launchProfile(com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat$LauncherContext)` — 调用 ——【我们未用】
- **private** `static net.minecraft.core.Direction siloLaunchDirection(net.minecraft.world.level.Level, net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState)` — 调用 ——【我们未用】
- **private** `static boolean hasDirectionalSilo(net.minecraft.world.level.Level, net.minecraft.core.BlockPos, net.minecraft.core.Direction)` — 判断是否有 ——【我们未用】
- **private** `static boolean hasLegacyVerticalSilo(net.minecraft.world.level.Level, net.minecraft.core.BlockPos)` — 判断是否有 ——【我们未用】
- **private** `static net.minecraft.core.Direction facing(net.minecraft.world.level.block.state.BlockState, net.minecraft.core.Direction)` — 调用 ——【我们已用】
- **private** `static java.util.Optional<java.lang.reflect.Method> findExecute(java.lang.String, int)` — 查找 ——【我们未用】
- **private** `static java.util.Optional<java.lang.reflect.Method> findMethod(java.lang.String, java.lang.String, int)` — 查找 ——【我们未用】
- **private** `static net.minecraft.resources.ResourceLocation id(java.lang.String)` — 调用 ——【我们已用】
- **private** `com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat()` — 调用 ——【我们未用】

**坑位提醒**：· `fireOne` 有三个重载，**必须写全描述符**才能注入到想要的那个。
· `MianbaoAirDefenseCompat` 的弹药计数是“雷达弹药”，与挂架弹药不是同一本账。
· 面包学方块 id 用 `mianbaos_modernwarfare:*`，不要拼错命名空间。

## ⑧ 显示器 / 界面

### ConnectedDisplayConsoleScreen

- **public** `com.hooya.stabilizedturret.client.ConnectedDisplayConsoleScreen(com.hooya.stabilizedturret.network.OpenConnectedDisplayConsolePayload)` — 调用 ——【我们未用】
- **public** `boolean matches(com.hooya.stabilizedturret.network.OpenConnectedDisplayConsolePayload)` — 调用 ——【我们已用】
- **public** `void acceptState(com.hooya.stabilizedturret.network.OpenConnectedDisplayConsolePayload)` — 调用 ——【我们未用】
- **public** `void tick()` — 调用 ——【我们已用】
- **public** `void render(net.minecraft.client.gui.GuiGraphics, int, int, float)` — 雷达 HUD 渲染入口 ——【我们已用】
- **private** `void renderMapOverlay(net.minecraft.client.gui.GuiGraphics, float, float, float, double, double)` — 调用 ——【我们未用】
- **private** `static void drawRedCross(net.minecraft.client.gui.GuiGraphics, com.hooya.stabilizedturret.client.ConnectedDisplayConsoleScreen$Point)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.client.ConnectedDisplayConsoleScreen$Point mapPoint(double, double, float, float, float, double, double)` — 调用 ——【我们未用】
- **private** `void renderPanel(net.minecraft.client.gui.GuiGraphics, float, float)` — 调用 ——【我们未用】
- **private** `void drawSlider(net.minecraft.client.gui.GuiGraphics, com.hooya.stabilizedturret.client.ConnectedDisplayConsoleScreen$Slider, net.minecraft.network.chat.Component, net.minecraft.network.chat.Component, double, int, int, int, float, float)` — 调用 ——【我们未用】
- **private** `void drawButton(net.minecraft.client.gui.GuiGraphics, int, int, int, int, net.minecraft.network.chat.Component, boolean, float, float, boolean)` — 调用 ——【我们未用】
- **private** `static void roundedFill(net.minecraft.client.gui.GuiGraphics, int, int, int, int, int, int)` — 调用 ——【我们未用】
- **private** `static void roundedOutline(net.minecraft.client.gui.GuiGraphics, int, int, int, int, int, int)` — 调用 ——【我们未用】
- **public** `boolean mouseClicked(double, double, int)` — 调用 ——【我们已用】
- **public** `boolean mouseDragged(double, double, int, double, double)` — 调用 ——【我们已用】
- **public** `boolean mouseReleased(double, double, int)` — 调用 ——【我们已用】
- **public** `boolean mouseScrolled(double, double, double, double)` — 调用 ——【我们已用】
- **private** `void selectMapPoint(double, double)` — 调用 ——【我们未用】
- **private** `void cancelMapPoint(double, double)` — 判断能否 ——【我们未用】
- **private** `static double squaredDistance(com.hooya.stabilizedturret.client.ConnectedDisplayConsoleScreen$Point, double, double)` — 调用 ——【我们未用】
- **private** `void setSlider(com.hooya.stabilizedturret.client.ConnectedDisplayConsoleScreen$Slider, double)` — 写入 ——【我们未用】
- **private** `void sendSimple(com.hooya.stabilizedturret.network.ConnectedDisplayConsoleActionPayload$Action)` — 调用 ——【我们未用】
- **private** `double visibleHalfSpanX()` — 调用 ——【我们未用】
- **private** `void animateMapView()` — 调用 ——【我们未用】
- **private** `float panelScale()` — 调用 ——【我们未用】
- **private** `net.minecraft.network.chat.Component fireText()` — 调用 ——【我们未用】
- **private** `net.minecraft.network.chat.Component targetSummary()` — 调用 ——【我们未用】
- **private** `static net.minecraft.network.chat.Component cruiseName(java.lang.String)` — 调用 ——【我们未用】
- **private** `static net.minecraft.network.chat.Component ballisticName(java.lang.String)` — 调用 ——【我们未用】
- **private** `static net.minecraft.network.chat.Component availableMissileName(net.minecraft.network.chat.Component)` — 调用 ——【我们未用】
- **private** `static net.minecraft.network.chat.Component targetName(boolean, boolean)` — 调用 ——【我们未用】
- **private** `static net.minecraft.network.chat.Component toggle(boolean)` — 反辐射模式开/关 ——【我们已用】
- **private** `static net.minecraft.network.chat.Component formatRange(double)` — 调用 ——【我们未用】
- **private** `static net.minecraft.network.chat.Component formatDefenseRange(double)` — 调用 ——【我们未用】
- **private** `static java.lang.String decimal(java.lang.String, double)` — 调用 ——【我们未用】
- **private** `static boolean inside(double, double, double, double, double, double)` — 调用 ——【我们已用】
- **private** `static void texturedOpaque(org.joml.Matrix4f, float, float, float, float, int)` — 调用 ——【我们未用】
- **public** `void renderBackground(net.minecraft.client.gui.GuiGraphics, int, int, float)` — 调用 ——【我们已用】
- **public** `boolean isPauseScreen()` — 判断 ——【我们已用】
- **public** `boolean keyPressed(int, int, int)` — 调用 ——【我们已用】
- **public** `void removed()` — 移除 ——【我们已用】

### TargetLockFrame

- **package** `static int halfSide(int)` — 调用 ——【我们未用】
- **package** `static void renderRadarContact(net.minecraft.client.gui.GuiGraphics, int, int, int, int)` — 调用 ——【我们已用】
- **package** `static void render(net.minecraft.client.gui.GuiGraphics, net.minecraft.client.Minecraft, int, int, int, com.hooya.stabilizedturret.client.TargetLockFrame$Style, int, net.minecraft.world.phys.Vec3, com.hooya.stabilizedturret.network.TargetLockTelemetry)` — 雷达 HUD 渲染入口 ——【我们已用】
- **package** `static com.hooya.stabilizedturret.client.TargetLockFrame$MotionIndicator motionIndicator(net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3)` — 调用 ——【我们未用】
- **private** `static java.lang.String kilometres(double)` — 调用 ——【我们未用】
- **private** `static void text(net.minecraft.client.gui.GuiGraphics, java.lang.String, int, int, boolean, boolean, float)` — 调用 ——【我们已用】
- **private** `static void line(net.minecraft.client.gui.GuiGraphics, double, double, double, double, int, boolean, float)` — 调用 ——【我们已用】
- **private** `static void sprite(net.minecraft.client.gui.GuiGraphics, net.minecraft.resources.ResourceLocation, float, float, int, int, float)` — 调用 ——【我们已用】
- **private** `static net.minecraft.resources.ResourceLocation texture(java.lang.String)` — 调用 ——【我们已用】
- **private** `static void opticalOutline(net.minecraft.client.gui.GuiGraphics, float)` — 调用 ——【我们未用】
- **private** `static void aircraftTrackOutline(net.minecraft.client.gui.GuiGraphics, float)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.client.TargetLockFrame()` — 调用 ——【我们未用】

### BindingCandidateHighlighter

- **public** `static void onClientTick(net.neoforged.neoforge.client.event.ClientTickEvent$Post)` — 调用 ——【我们已用】
- **private** `static void renderCandidate(com.hooya.stabilizedturret.network.BindingSessionPayload$Candidate, dev.ryanhcode.sable.api.sublevel.SubLevelContainer)` — 调用 ——【我们未用】
- **private** `static void renderScopeBox()` — 调用 ——【我们未用】
- **private** `static net.minecraft.world.phys.Vec3 inspectionScopePosition(dev.ryanhcode.sable.api.sublevel.SubLevelContainer)` — 调用 ——【我们未用】
- **private** `static net.minecraft.world.phys.Vec3 candidatePoint(com.hooya.stabilizedturret.network.BindingSessionPayload$Candidate, net.minecraft.world.phys.Vec3, dev.ryanhcode.sable.api.sublevel.SubLevelContainer)` — 判断能否 ——【我们未用】
- **private** `static net.minecraft.world.phys.Vec3[] candidateCorners(com.hooya.stabilizedturret.network.BindingSessionPayload$Candidate, dev.ryanhcode.sable.api.sublevel.SubLevelContainer)` — 判断能否 ——【我们未用】
- **private** `com.hooya.stabilizedturret.client.BindingCandidateHighlighter()` — 调用 ——【我们未用】

**坑位提醒**：· 这三个都是客户端类；服务端类加载会崩（Dist 隔离）。
· `BindingCandidateHighlighter` 吃的是 `BindingSessionPayload.Candidate`（pos + subLevelId + bound），
  不是裸坐标。

## ⑨ 配置 / 设置 / IFF

### MissileSettings

- **private** `static java.util.Map<java.lang.String, com.hooya.stabilizedturret.config.MissileSettings$Defaults> defaults()` — 调用 ——【我们未用】
- **private** `static void add(java.util.Map<java.lang.String, com.hooya.stabilizedturret.config.MissileSettings$Defaults>, double, double, double, boolean, java.lang.String...)` — 调用 ——【我们已用】
- **public** `static void register(net.neoforged.neoforge.common.ModConfigSpec$Builder)` — 调用 ——【我们已用】
- **public** `static java.util.Map<java.lang.String, com.hooya.stabilizedturret.config.MissileSettings$Defaults> defaultsByModel()` — 调用 ——【我们未用】
- **public** `static java.lang.String model(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static boolean adopted(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static void acceptVisualAge(net.minecraft.world.entity.Entity, int)` — 调用 ——【我们未用】
- **public** `static int visualPacketAge(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static boolean emitting(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static int configuredExhaustTicks(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **private** `static int customExhaustTicks(java.lang.String)` — 调用 ——【我们未用】
- **private** `static int exhaustIgnitionTick(java.lang.String)` — 调用 ——【我们未用】
- **public** `static int lifetimeTicks(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static int lifetimeTicks(java.lang.String)` — 调用 ——【我们未用】
- **public** `static boolean supported(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static boolean speedCustomized(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static boolean lifetimeCustomized(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static int poweredTicks(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static int poweredTicks(java.lang.String)` — 调用 ——【我们未用】
- **public** `static double speedBlocksPerTick(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static double speedBlocksPerTick(java.lang.String)` — 调用 ——【我们未用】
- **public** `static double speedScale(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static double speedScale(java.lang.String)` — 调用 ——【我们未用】
- **public** `static double poweredScale(net.minecraft.world.entity.Entity)` — 调用 ——【我们未用】
- **public** `static double poweredScale(java.lang.String)` — 调用 ——【我们未用】
- **public** `static int accelerationTicks(net.minecraft.world.entity.Entity, int)` — 调用 ——【我们未用】
- **private** `static com.hooya.stabilizedturret.config.MissileSettings$Defaults defaultsFor(java.lang.String)` — 调用 ——【我们未用】
- **private** `static double read(java.lang.String, int)` — 调用 ——【我们已用】
- **private** `static int ticks(double)` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.config.MissileSettings()` — 调用 ——【我们未用】

### FireControlWeaponInputs

- **public** `static int action(com.hooya.stabilizedturret.content.controller.FireControlWeaponInputs$GroundWeapon)` — 调用 ——【我们已用】
- **public** `static int action(com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType)` — 调用 ——【我们已用】
- **public** `static com.hooya.stabilizedturret.content.controller.FireControlWeaponInputs$GroundWeapon groundWeapon(int)` — 调用 ——【我们已用】
- **public** `static com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat$WeaponType aircraftWeapon(int)` — 调用 ——【我们已用】
- **public** `static boolean isSelection(int)` — 判断 ——【我们未用】
- **public** `static net.minecraft.network.chat.Component label(int)` — 调用 ——【我们已用】
- **public** `static void migrateGroundFireKeys(java.lang.String[])` — 调用 ——【我们未用】
- **private** `com.hooya.stabilizedturret.content.controller.FireControlWeaponInputs()` — 调用 ——【我们未用】

### FireControlMissileOwnership

- **public** `static void markController(net.minecraft.world.entity.Entity, com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity)` — 调用 ——【我们已用】
- **public** `static void markDisplay(net.minecraft.world.entity.Entity, com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity)` — 调用 ——【我们未用】
- **public** `static boolean isFriendly(net.minecraft.world.level.Level, java.util.Set<java.lang.String>, net.minecraft.world.entity.Entity)` — 判断 ——【我们已用】
- **public** `static boolean isManaged(net.minecraft.world.entity.Entity)` — 判断 ——【我们未用】
- **public** `static boolean isExcludedFromAircraftRadar(com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity, java.util.Set<java.util.UUID>, java.util.Set<java.lang.String>, net.minecraft.world.entity.Entity)` — 判断 ——【我们未用】
- **private** `static java.util.Set<java.util.UUID> ownerStructure(net.minecraft.world.level.Level, com.hooya.stabilizedturret.content.controller.BindingRef, java.lang.String)` — 调用 ——【我们未用】
- **private** `static boolean sameWorld(net.minecraft.world.level.Level, net.minecraft.world.level.Level)` — 调用 ——【我们已用】
- **private** `com.hooya.stabilizedturret.content.iff.FireControlMissileOwnership()` — 调用 ——【我们未用】

### IffIdentification

- **public** `static java.util.Set<java.lang.String> channelsForStructure(net.minecraft.world.level.Level, java.util.Set<java.util.UUID>)` — 调用 ——【我们已用】
- **public** `static boolean sharesEnabledChannel(net.minecraft.world.level.Level, java.util.Set<java.lang.String>, java.util.Set<java.util.UUID>)` — 调用 ——【我们未用】
- **public** `static boolean isFriendlyPlayerContact(net.minecraft.world.level.Level, java.util.Set<java.lang.String>, net.minecraft.world.entity.player.Player, java.util.UUID, net.minecraft.world.phys.AABB)` — 判断 ——【我们未用】
- **private** `static boolean touchesOrOverlaps(net.minecraft.world.phys.AABB, net.minecraft.world.phys.AABB, double)` — 调用 ——【我们未用】
- **private** `static boolean horizontalTouchesOrOverlaps(net.minecraft.world.phys.AABB, net.minecraft.world.phys.AABB, double)` — 调用 ——【我们未用】
- **private** `static void collect(net.minecraft.world.level.Level, java.lang.Iterable<com.hooya.stabilizedturret.content.controller.BindingRef>, java.util.Set<java.lang.String>)` — 收集 RWR 威胁（按接收者） ——【我们已用】
- **private** `static boolean sameWorld(net.minecraft.world.level.Level, net.minecraft.world.level.Level)` — 调用 ——【我们已用】
- **private** `static boolean intersects(java.util.Set<java.util.UUID>, java.util.Set<java.util.UUID>)` — 调用 ——【我们已用】
- **private** `com.hooya.stabilizedturret.content.iff.IffIdentification()` — 调用 ——【我们未用】

### IffStructureTopology

- **public** `static java.util.Set<java.util.UUID> expand(net.minecraft.world.level.Level, java.util.Set<java.util.UUID>)` — 调用 ——【我们未用】
- **public** `static java.util.Set<java.util.UUID> physicallyConnected(net.minecraft.world.level.Level, java.util.UUID)` — 调用 ——【我们未用】
- **private** `static com.hooya.stabilizedturret.content.iff.IffStructureTopology$CachedTopology topology(net.minecraft.world.level.Level)` — 调用 ——【我们未用】
- **private** `static boolean overlaps(net.minecraft.world.phys.AABB, net.minecraft.world.phys.AABB)` — 调用 ——【我们未用】
- **private** `static boolean finite(net.minecraft.world.phys.AABB)` — 调用 ——【我们已用】
- **private** `com.hooya.stabilizedturret.content.iff.IffStructureTopology()` — 调用 ——【我们未用】

**坑位提醒**：· `MissileSettings` 是 NeoForge `ModConfigSpec` 包装，**读值要在配置加载之后**（构造期读会拿到默认值）。
· IFF 三个类都按**结构 uuid** 记归属；地面单机（无结构）走另一条通道，别混用。

## 我们踩过的坑

1. **`updateRadarScan` 两个重载**：无参版本只有 7 行（直接委派），`updateRadarScan(Z)` 才是 612 行的主体。`@Inject` 不写描述符时会匹配到第一个（7 行那个），于是“注入了但什么也没发生”。
2. **`isAircraftRadarMode()` 是“机载雷达是否在工作”，不是种类**：1.0.5.1 字节码里它就是 `isAircraftRadarActive()`（= `aircraftRadarPowered && hasAircraftRadar()`）。判种类要用 `hasAircraftRadar()` + 地面 `RADAR_BEARING` 绑定。我们曾用它判“机载/地面”，结果一台地面雷达被当成机载、整套开关失效。
3. **无线红石的“通电沿”在 `SonarSelectWireless.setReceivedStrength`**：Create 的 `IRedstoneLinkable` 只给写不给读，上升沿（`receivedStrength == 0 && strength > 0`）由这个接收器自己判，回调里再触发动作；外部不要另造边沿检测。
4. **`RemoteInputTracker` 只有“按 player 写”，没有“按 player 读”**：`update(player,…)` 是写，查询只有`isPressed(controller,type,key)`。所以“坐着按键”这条路上游永远收不到，只能由模组自己把客户端按键送进服务端。
5. **`signalForKeyboardKey` 三支不同**：NORMAL→`keyUp` 体系；ADVANCED→`buttonA` 体系；WIRELESS→`ControllerInput.channel(false,keyCode)` 的 `key_82` 原始键码。三套名字互不相等，读写两侧必须用同一支。
6. **身份键要按“控制器自己的 level”算**：`RadarNameStore.keyOf` 在没有子层时把 `level.dimension()` 拼进键；写入方传玩家 level、读取方传控制器 level 时就是两个键（“写进去、读不出来”）。
7. **子层坐标陷阱**：控制器的 `getBlockPos()` 是子层内坐标，与世界坐标比较必须用 `SubLevelPositions.worldCenter` 投影。
8. **客户端类不能在服务端碰**：`ControllerKeyMappingCompat` / `*Screen` / `*Renderer` / `ClientRadarState` 都标了 Dist.CLIENT。

---

共 31 个类 / 702 条方法签名 / 9 个功能域；统计口径：javap 实读 + 源码检索。

## 1.0.6 差异（2026-12 玩家崩溃取证）

1.0.6 的 `ConnectedDisplayBlockEntity` 不再有 `aimTurretGroups(Lnet/minecraft/world/phys/Vec3;)V`。
1.0.5.1 里它的签名是 `private void aimTurretGroups(net.minecraft.world.phys.Vec3)`（另有两个同名的重载
`aimTurretGroups(Contact, boolean)` 与 `aimTurretGroups(Contact, Vec3, boolean)`），`returnBearingsToNeutral()V` 也存在。
1.0.6 上 Maven 织入时 `@Invoker("aimTurretGroups")` 抛 `InvalidAccessorException`，整包无法启动。

处理（1.801+）：
- `FireControlCompatMixinPlugin` 增加"上游成员存在性保护"表（`UPSTREAM_MEMBERS`）：在 `shouldApplyMixin` 里按名字检查
  目标类上的方法与字段（沿父类/接口查找）。缺任一个 ⇒ **跳过整个 mixin**，只打一行
  `compat: upstream-missing api=<成员> version=<上游版本> disabled=<Mixin 简单名>`（同一成员只打一次）。
- 被保护的对象：`ConnectedDisplayManualAimMixin`（aimTurretGroups / returnBearingsToNeutral / manualAimPoint）、
  `ConnectedDisplayScanMixin`（radarRange / radarVelocity / radarOrigin / updateTrackedContacts）、
  `AutoDefenseGuidanceMixin`（findEntity）、`FireControlTrailPathMixin`（particle）、
  `MaidFireControlAccessMixin`（radarLockedSubLevelId / applyAimDirection）、
  `OpticalLockCompatMixin`（13 个 @Accessor 字段 + 7 个 @Invoker 方法）、
  `RwrCallsignMixin`（drawScaledCenteredString）、`StabilizerBindingCandidatesInvoker`（findBindingCandidates）。
- 其余 `@Inject/@Redirect` 仍为 `require = 0`（`mixins.json` 里 `injectors.defaultRequire=0`），找不到目标注入点只跳过不报错。
- 结论：在 1.0.6 上不再崩溃；对应功能在没有该 API 的上游版本上自动停用。

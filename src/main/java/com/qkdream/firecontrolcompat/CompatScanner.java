package com.qkdream.firecontrolcompat;

// 1.80 恢复说明：本文件 2026-12-06 一次错误的文本编辑截断了尾部，事后由构建产物
// （兼容包内的 CompatScanner.class 及其 6 个内部类）用 Vineflower 反编译恢复，行为与
// 截断前最后成功构建一致，但<b>原有中文注释与 Javadoc 全部丢失</b>（局部变量名也变成 var0/var1…）。
// 后续改动请就地补注释；不要把这里的缺失当成"从来就没人写过"。

import com.hooya.stabilizedturret.content.controller.AircraftRadarAngles;
import com.hooya.stabilizedturret.content.controller.MathematicalMissileManager;
import com.hooya.stabilizedturret.content.controller.MianbaoAirDefenseCompat;
import com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat;
import com.hooya.stabilizedturret.content.controller.MianbaoCruiseMissileCompat;
import com.hooya.stabilizedturret.content.controller.MianbaoMissileCompat;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity.RadarContact;
import com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity;
import com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity.Contact;
import com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity.TargetKey;
import com.qkdream.firecontrolcompat.RadarTerrain.Spot;
import com.qkdream.firecontrolcompat.RadarTerrain.Verdict;
import com.qkdream.firecontrolcompat.SubLevelPositions.BlockSpace;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;

public final class CompatScanner {
   private static final ResourceLocation CRUISE_MISSILE = ResourceLocation.fromNamespaceAndPath("mianbaos_modernwarfare", "cruisemissiletanshe");
   private static final ResourceLocation CRUISE_LOW_MISSILE = ResourceLocation.fromNamespaceAndPath("mianbaos_modernwarfare", "cruisemissilelowtanshe");
   private static final double CRUISE_STEALTH_RANGE = 1000.0;
   private static final int SCAN_REFRESH_TICKS = 4;
   private static final Map<StabilizerControllerBlockEntity, CompatScanner.CachedScan> SCAN_CACHE = Collections.synchronizedMap(new WeakHashMap<>());
   private static final int MATH_CONTACT_LOG_TICKS = 40;
   private static long mathContactLogAt;
   private static final int RADAR_APPEND_LOG_TICKS = 40;
   private static long radarAppendLogAt;
   private static final int PROBE_CONTACTS = 2;
   private static final int MARCH_SAMPLE_BUDGET = 2400;
   private static final double MARCH_STEP = 1.5;
   private static final double DOWNSAMPLE_MIN_SPAN = 256.0;
   private static final double COARSE_STEP = 8.0;
   private static final double REFINE_STEP = 1.0;
   private static final double END_FINE_BLOCKS = 4.0;
   private static final int MAX_SAMPLES_PER_RAY = 384;
   private static final long SWEEP_BUDGET_NANOS = 4000000L;
   private static final double FAST_TARGET_SPEED = 8.0;
   private static long sweepDeadline;
   private static final Map<Object, String> SWEEP_MEMO = new HashMap<>();
   private static final int SWEEP_MEMO_MAX = 512;
   private static final double SIGHT_EARLY_LIMIT = 512.0;
   private static Level rootMemoIn;
   private static BlockSpace rootMemoOut;
   private static long rootMemoAt;
   private static final int ROOT_MEMO_TICKS = 20;
   private static Level dimensionMemoIn;
   private static String dimensionMemoOut;
   private static long dimensionMemoAt;
   private static final int DIMENSION_MEMO_TICKS = 40;
   private static volatile int spaceMode;
   private static volatile BlockSpace spacePlot;
   private static long spaceProbeAt;
   private static final int SPACE_PROBE_TICKS = 200;
   private static final int SPACE_ROOT = 1;
   private static final int SPACE_PLOT = 2;
   private static final double NEAR_SKIP = 2.5;
   private static long upstreamLogAt;
   private static long skipOffLogAtController;
   private static long skipOffLogAtDisplay;
   private static final int OCCLUSION_LOG_TICKS = 40;
   private static long occlusionLogAt;
   private static long enterLogAt;
   private static volatile boolean terrainBlind;

   private CompatScanner() {
   }

   private static boolean isStealthCruiseMissile(Entity var0) {
      if (var0 == null) {
         return false;
      } else {
         ResourceLocation var1 = BuiltInRegistries.ENTITY_TYPE.getKey(var0.getType());
         return CRUISE_MISSILE.equals(var1) || CRUISE_LOW_MISSILE.equals(var1);
      }
   }

   private static boolean outsideCruiseStealth(Vec3 var0, Vec3 var1, Entity var2) {
      return isStealthCruiseMissile(var2) && var0.distanceTo(var1) > 1000.0;
   }

   public static void stripStealthCruiseContactsRadar(Level var0, List<RadarContact> var1, Vec3 var2) {
      if (var0 != null && var2 != null && var1 != null && !var1.isEmpty()) {
         var1.removeIf(var2x -> {
            Entity var3 = var2x == null ? null : firecontrolcompat$entityById(var0, var2x.subLevelId());
            return outsideCruiseStealth(var3, var2);
         });
      }
   }

   public static void stripStealthCruiseContactsDisplay(Level var0, List<Contact> var1, Vec3 var2) {
      if (var0 != null && var2 != null && var1 != null && !var1.isEmpty()) {
         var1.removeIf(var2x -> {
            Entity var3 = var2x != null && var2x.key() != null ? firecontrolcompat$entityById(var0, var2x.key().id()) : null;
            return outsideCruiseStealth(var3, var2);
         });
      }
   }

   private static Entity firecontrolcompat$entityById(Level var0, UUID var1) {
      if (var0 == null || var1 == null) {
         return null;
      } else {
         return var0 instanceof ServerLevel var2 ? var2.getEntity(var1) : null;
      }
   }

   private static boolean outsideCruiseStealth(Entity var0, Vec3 var1) {
      if (var0 != null && isStealthCruiseMissile(var0)) {
         Vec3 var2 = MianbaoMissileCompat.getWorldPosition(var0);
         return var2 != null && var2.distanceTo(var1) > 1000.0;
      } else {
         return false;
      }
   }

   public static void appendDisplayContacts(ConnectedDisplayBlockEntity var0, List<Contact> var1, Vec3 var2, double var3, Vec3 var5) {
      Level var6 = var0.getLevel();
      if (var6 != null) {
         HashSet var7 = new HashSet();

         for (Contact var9 : var1) {
            var7.add(var9.key().id());
         }

         HashSet var10 = new HashSet();
         scanEntities(
            var6,
            var2,
            var3,
            var7x -> {
               if (var10.add(var7x.getUUID()) && !var7.contains(var7x.getUUID())) {
                  if (!isOwnFireControlOrdnance(var7x)) {
                     boolean var8 = TargetClassifier.isCompatMissile(var7x);
                     if (var8
                        || !MianbaoAirDefenseCompat.isMissile(var7x)
                           && !MianbaoMissileCompat.isGuidedMissile(var7x)
                           && !MianbaoCruiseMissileCompat.isRadarMissile(var7x)
                           && !MianbaoAircraftCompat.isAirToGroundMissile(var7x)) {
                        if (var8) {
                           Vec3 var9x = MianbaoMissileCompat.getWorldPosition(var7x);
                           Vec3 var10x = MianbaoMissileCompat.getWorldVelocity(var7x);
                           double var11 = var9x.distanceTo(var2);
                           if (!(var11 > var3) && !(var11 < 1.0) && (!isStealthCruiseMissile(var7x) || !(var11 > 1000.0))) {
                              Vec3 var13 = var9x.subtract(var2).normalize();
                              double var14 = -var10x.subtract(var5).dot(var13) * 20.0;
                              var1.add(new Contact(new TargetKey(var7x.getUUID(), false), Set.of(), var9x, var10x, var7x.getBoundingBox(), var11, var14, true));
                           }
                        }
                     }
                  }
               }
            }
         );
         appendShaolibDisplayContacts(var6, var1, var2, var3, var5, var7);
         appendMathDisplayContacts(var6, var1, var7, var2, var3, var5);
         stripTerrainBlockedDisplay(var6, var2, var3, var1, firecontrolcompat$own(var0), var0);
      }
   }

   private static void appendMathDisplayContacts(Level var0, List<Contact> var1, Set<UUID> var2, Vec3 var3, double var4, Vec3 var6) {
      try {
         if (rootLevel(var0) instanceof ServerLevel var8 && var3 != null) {
            Vec3 var9 = var6 == null ? Vec3.ZERO : var6;
            double var10 = var4 * var4;

            for (Entity var13 : MathematicalMissileManager.missiles(var8)) {
               if (var13 != null && !var13.isRemoved()) {
                  UUID var14 = var13.getUUID();
                  if (var14 != null && !var2.contains(var14)) {
                     Vec3 var15 = var13.position();
                     if (var15 != null) {
                        double var16 = var15.distanceTo(var3);
                        if (!(var16 > var4) && !(var16 < 1.0)) {
                           Vec3 var18 = var13.getDeltaMovement() == null ? Vec3.ZERO : var13.getDeltaMovement();
                           Vec3 var19 = var15.subtract(var3).normalize();
                           double var20 = -var18.subtract(var9).dot(var19) * 20.0;
                           var1.add(new Contact(new TargetKey(var14, false), Set.of(), var15, var18, new AABB(var15, var15).inflate(1.5), var16, var20, true));
                           var2.add(var14);
                        }
                     }
                  }
               }
            }
         }
      } catch (Throwable var22) {
      }
   }

   public static void appendRadarContacts(StabilizerControllerBlockEntity var0, List<RadarContact> var1) {
      Level var2 = var0.getLevel();
      if (var2 != null) {
         Vec3 var3 = var0.getRadarOrigin();
         boolean var4 = var0.isAircraftRadarMode();
         double var5 = var4 ? var0.getAircraftRadarRange() : var0.getRadarRange();
         HashSet var7 = new HashSet();

         for (RadarContact var9 : var1) {
            var7.add(var9.subLevelId());
         }

         HashSet var24 = new HashSet();
         int var25 = 0;
         int var10 = 0;
         int var11 = 0;
         int var12 = 0;
         int var13 = 0;
         int var14 = 0;

         for (Entity var16 : firecontrolcompat$candidates(var2, var0, var3, var5)) {
            var25++;
            if (!var24.add(var16.getUUID()) || var7.contains(var16.getUUID())) {
               var14++;
            } else if (isOwnFireControlOrdnance(var16)) {
               var10++;
            } else if (!isOrdnance(var16) && !MathematicalMissileManager.contains(var16)) {
               var11++;
            } else {
               Vec3 var17 = MianbaoMissileCompat.getWorldPosition(var16);
               AABB var18 = var16.getBoundingBox();
               if (var17 == null || var18 == null) {
                  var11++;
               } else if (outsideCruiseStealth(var17, var3, var16)) {
                  var12++;
               } else if (!inRadarVolume(var0, var4, var3, var17, var18, var5)) {
                  var12++;
               } else {
                  var1.add(new RadarContact(var16.getUUID(), var17, MianbaoMissileCompat.getWorldVelocity(var16), var18, Set.of(), true));
                  var13++;
               }
            }
         }

         int var26 = var1.size();
         appendShaolibRadarContacts(var2, var1, var7, var0, var4, var3, var5);
         int var27 = var1.size() - var26;
         int var28 = var1.size();
         appendMathRadarContacts(var2, var1, var7, var3, var5);
         int var29 = var1.size() - var28;
         int var19 = var13 + var27 + var29;
         CompatScanner.TerrainReport var20 = stripTerrainBlocked(var2, var3, var5, var1, firecontrolcompat$own(var0), var0);
         int var21 = var20.occluded();
         long var22 = var2.getGameTime();
         if (var19 > 0 || radarAppendLogAt == 0L || var22 - radarAppendLogAt >= 40L) {
            radarAppendLogAt = var22;
            FireControlCompat.LOGGER
               .info(
                  "radar append: scope=controller entities={} iffallowed={} occluded={} added={} already={} friendly={} notordnance={} terrain={} contacts={} range={} total={} kind=entity:{},shaolib:{},math:{}",
                  new Object[]{var25, var25 - var10 - var11 - var14, var12, var13, var14, var10, var11, var21, var1.size(), var5, var19, var13, var27, var29}
               );
         }
      }
   }

   public static void appendMathRadarContacts(Level var0, List<RadarContact> var1, Set<UUID> var2, Vec3 var3, double var4) {
      int var6 = 0;
      int var7 = 0;
      int var8 = 0;
      int var9 = 0;
      String var10 = "none";

      try {
         if (!(rootLevel(var0) instanceof ServerLevel var12)) {
            var10 = "no-level";
            reportMathRadar(null, 0, 0, 0, 0, var10, var1.size());
            return;
         }

         double var13 = var4 * var4;

         for (Entity var16 : MathematicalMissileManager.missiles(var12)) {
            var6++;
            if (var16 != null && !var16.isRemoved()) {
               boolean owned;
               try {
                  owned = MathematicalMissileManager.contains(var16);
               } catch (Throwable ignored) {
                  owned = true;
               }
               if (!owned) {
                  FireControlCompat.LOGGER.info(
                        "math contact: round={} alive={} injected=false reason=not-owned",
                        var16.getUUID(), var16.isAlive());
                  continue;
               }
               UUID var17 = var16.getUUID();
               if (var17 != null) {
                  Vec3 var18 = var16.position();
                  if (var18 != null) {
                     if (var2.contains(var17)) {
                        var8++;
                     } else if (var3 != null && var18.distanceToSqr(var3) > var13) {
                        var9++;
                     } else {
                        AABB var19 = new AABB(var18, var18).inflate(1.5);
                        Vec3 var20 = var16.getDeltaMovement() == null ? Vec3.ZERO : var16.getDeltaMovement();
                        var1.add(new RadarContact(var17, var18, var20, var19, Set.of(), true));
                        var2.add(var17);
                        var7++;
                        FireControlCompat.LOGGER.info("math contact: round={} alive={} injected=true",
                              var17, var16.isAlive());
                     }
                  }
               }
            }
         }

         if (var6 == 0) {
            var10 = "mirror-empty";
         } else if (var7 == 0) {
            var10 = var8 > 0 ? "dedup" : (var9 > 0 ? "out-of-range" : "none");
         }

         reportMathRadar(var12, var6, var7, var8, var9, var10, var1.size());
         // 判据（1.80）：上游在控制器侧也把同一张数学弹表扫进雷达（RadarMissileTarget.isRadarMissile，
          // 含 FireControlMissileOwnership.isManaged），显示器侧只认它自己的雷达弹/空地弹 —— 所以本段
          // 注入不能整体删；这一行给出"上游 + 我们"最终共几个接触、有没有重复符号。
          try {
             int var24 = 0;
             Set<UUID> var25 = new HashSet<>();
             for (RadarContact var26 : var1) {
                if (var26 != null && var26.subLevelId() != null && !var25.add(var26.subLevelId())) {
                   var24++;
                }
             }
             FireControlCompat.LOGGER.info(
                   "radar contact: math rounds={} source=ours+upstream injected={} dup={} total={}",
                   var6, var7, var24, var1.size());
          } catch (Throwable var27) {
          }
         if (var7 > 0) {
            RadarContact var23 = (RadarContact)var1.get(var1.size() - 1);
            long var24 = var12.getGameTime();
            if (mathContactLogAt == 0L || var24 - mathContactLogAt >= 40L) {
               mathContactLogAt = var24;
               FireControlCompat.LOGGER
                  .info(
                     "math contact injected: id={} pos={} speed={} count={} total={}",
                     new Object[]{
                        var23.subLevelId(),
                        var23.center(),
                        String.format(Locale.ROOT, "%.3f", var23.velocity() == null ? 0.0 : var23.velocity().length()),
                        var7,
                        var1.size()
                     }
                  );
            }
         }
      } catch (Throwable var21) {
         FireControlCompat.LOGGER.info("math contact injection skipped: {}", var21.toString());
      }
   }

   private static void reportMathRadar(ServerLevel var0, int var1, int var2, int var3, int var4, String var5, int var6) {
      long var7 = var0 == null ? 0L : var0.getGameTime();
      if (var2 != 0 || radarAppendLogAt == 0L || var7 - radarAppendLogAt >= 40L) {
         radarAppendLogAt = var7;
         FireControlCompat.LOGGER
            .info("math radar: mirror={} added={} dedup={} out-of-range={} reason={} contacts={}", new Object[]{var1, var2, var3, var4, var5, var6});
      }
   }

   private static double submergedPart(Level var0, AABB var1) {
      int var2 = 0;
      int var3 = 0;

      for (int var4 = 0; var4 <= 2; var4++) {
         double var5 = var1.minX + (var1.maxX - var1.minX) * var4 / 2.0;

         for (int var7 = 0; var7 <= 2; var7++) {
            double var8 = var1.minY + (var1.maxY - var1.minY) * var7 / 2.0;

            for (int var10 = 0; var10 <= 2; var10++) {
               double var11 = var1.minZ + (var1.maxZ - var1.minZ) * var10 / 2.0;
               var3++;
               if (!var0.getFluidState(BlockPos.containing(var5, var8, var11)).isEmpty()) {
                  var2++;
               }
            }
         }
      }

      return var3 == 0 ? 0.0 : (double)var2 / var3;
   }

   public static CompatScanner.TerrainReport stripTerrainBlocked(Level var0, Vec3 var1, double var2, List<RadarContact> var4) {
      return stripTerrainBlocked(var0, var1, var2, var4, Set.of(), var0);
   }

   public static CompatScanner.TerrainReport stripTerrainBlocked(Level var0, Vec3 var1, double var2, List<RadarContact> var4, Set<UUID> var5, Object var6) {
      if (var0 == null || var1 == null || var4 == null || var4.isEmpty()) {
         CompatScanner.TerrainReport var37 = new CompatScanner.TerrainReport(var4 == null ? 0 : var4.size(), 0, 0, 0, 0, 0, 0, "disabled");
         reportOcclusion(var0, var37);
         return var37;
      } else if (!OcclusionSwitch.enabled()) {
         CompatScanner.TerrainReport var36 = new CompatScanner.TerrainReport(var4.size(), var4.size(), 0, 0, 0, 0, 0, "disabled");
         reportOcclusion(var0, var36);
         firecontrolcompat$logSkipOff("controller", var0);
         return var36;
      } else {
         CompatScanner.TerrainReport var7 = firecontrolcompat$stripUpstream(
            "radar",
            var0,
            var1,
            var2,
            var4,
            var0x -> var0x == null ? null : new Spot(var0x.subLevelId(), var0x.center(), var0x.bounds(), var0x.memberIds()),
            var5,
            var6
         );
         if (var7 != null) {
            return var7;
         } else {
            long var8 = firecontrolcompat$tick(var0);
            String var10 = firecontrolcompat$dimension(var0);
            OcclusionPerf.beginSweep();
            firecontrolcompat$beginSweepBudget();
            BlockSpace var11 = firecontrolcompat$space(var0, var1, var8);
            double var12 = var2 * 1.5;
            double var14 = var12 * var12;
            double var16 = firecontrolcompat$sightLimit(var2);
            double var18 = var16 * var16;
            int var20 = var4.size();
            int[] var21 = new int[3];
            int[] var22 = new int[1];
            boolean var23 = firecontrolcompat$enter(var0, var11, var1, var2, var20);
            int[] var25 = new int[]{var23 ? 2 : 0};
            int[] var26 = new int[]{2400};
            long[] var27 = new long[1];
            long[] var28 = new long[1];
            int[] var29 = new int[1];
            var4.removeIf(var17 -> {
               Vec3 var18x = var17 == null ? null : var17.center();
               if (var18x == null) {
                  return false;
               } else {
                  double var19 = var18x.distanceToSqr(var1);
                  if (var19 > var14) {
                     return false;
                  } else if (var19 > var18) {
                     OcclusionPerf.skipRange();
                     return false;
                  } else if (firecontrolcompat$tooFast(var17)) {
                     OcclusionPerf.skipFast();
                     return false;
                  } else {
                     Object var21x = firecontrolcompat$memoKey(var17, var1, var18x);
                     if (SWEEP_MEMO.containsKey(var21x)) {
                        String var26x = SWEEP_MEMO.get(var21x);
                        if (var26x != null && !var26x.isEmpty()) {
                           switch (var26x) {
                              case "fluid":
                                 var21[0]++;
                                 break;
                              case "submerged":
                                 var21[2]++;
                                 break;
                              default:
                                 var21[1]++;
                           }

                           return true;
                        } else {
                           OcclusionPerf.skipCache();
                           return false;
                        }
                     } else if (firecontrolcompat$outOfBudget()) {
                        OcclusionPerf.skipBudget();
                        return false;
                     } else {
                        CompatScanner.Sight var22x = new CompatScanner.Sight();
                        boolean var23x = firecontrolcompat$sightCached(var10, var8, var11, var1, var18x, var17.bounds(), var22, var22x, var26, var27, var28);
                        if (var23x) {
                           if (SWEEP_MEMO.size() < 512) {
                              SWEEP_MEMO.put(var21x, "");
                           }

                           return false;
                        } else {
                           if (SWEEP_MEMO.size() < 512) {
                              SWEEP_MEMO.put(var21x, var22x.reason == null ? "" : var22x.reason);
                           }

                           if (var25[0] > 0) {
                              var25[0]--;
                              firecontrolcompat$reportRay(var0, var1, var18x, var19, var22x);
                           }

                           if (var22x.reason == null) {
                              return false;
                           } else {
                              if ("march".equals(var22x.method)) {
                                 var29[0]++;
                              }

                              String var24 = var22x.reason;
                              switch (var24) {
                                 case "fluid":
                                    var21[0]++;
                                    break;
                                 case "submerged":
                                    var21[2]++;
                                    break;
                                 default:
                                    var21[1]++;
                              }

                              return true;
                           }
                        }
                     }
                  }
               }
            });
            firecontrolcompat$endSweepBudget();
            int var30 = var21[0];
            int var31 = var21[1];
            int var32 = var21[2];
            int var33 = var30 + var32 + var31;
            String var34 = var22[0] > 0 ? "raycast-fail" : (var11 != null && var11.isPlot() ? "plot" : "none");
            CompatScanner.TerrainReport var35 = new CompatScanner.TerrainReport(var20, var20 - var33, var33, var30, var31, var32, var22[0], var34);
            reportOcclusion(var0, var35);
            firecontrolcompat$reportPerf(var8);
            if (var23 && (var29[0] > 0 || var28[0] > 0L || var20 > 0)) {
               FireControlCompat.LOGGER
                  .info(
                     "occlusion scope=radar: called=true total={} occluded={} visible={} march={} marched-samples={} marched-solid={} budget={} space={}",
                     new Object[]{var20, var33, var20 - var33, var29[0], var27[0], var28[0], var26[0], var11 == null ? "-" : var11.id()}
                  );
            }

            return var35;
         }
      }
   }

   private static Object firecontrolcompat$memoKey(RadarContact var0, Vec3 var1, Vec3 var2) {
      try {
         UUID var3 = var0.subLevelId();
         if (var3 != null) {
            return var3;
         }
      } catch (Throwable var4) {
      }

      return new CompatScanner.SweepCells(cell(var1.x), cell(var1.y), cell(var1.z), cell(var2.x), cell(var2.y), cell(var2.z));
   }

   private static int cell(double var0) {
      return Double.isFinite(var0) ? (int)Math.floor(var0) / 4 : Integer.MIN_VALUE;
   }

   private static void firecontrolcompat$beginSweepBudget() {
      sweepDeadline = System.nanoTime() + 4000000L;
      if (!SWEEP_MEMO.isEmpty()) {
         SWEEP_MEMO.clear();
      }
   }

   private static void firecontrolcompat$endSweepBudget() {
      sweepDeadline = 0L;
   }

   private static boolean firecontrolcompat$outOfBudget() {
      return sweepDeadline != 0L && System.nanoTime() > sweepDeadline;
   }

   private static boolean firecontrolcompat$tooFast(RadarContact var0) {
      try {
         Vec3 var1 = var0 == null ? null : var0.velocity();
         return var1 != null && var1.lengthSqr() > 64.0;
      } catch (Throwable var2) {
         return false;
      }
   }

   @Deprecated
   private static double firecontrolcompat$downsampledBlocked(Level var0, Vec3 var1, Vec3 var2, double var3) {
      if (var0 != null && var1 != null && var2 != null && var3 > 256.0) {
         long var5 = PerfProbe.OCCLUSION_SAMPLE.begin();

         try {
            MutableBlockPos var7 = new MutableBlockPos();
            double var8 = var3 - 2.0;

            for (double var10 = Math.max(2.5, var3 - 4.0); var10 < var8; var10++) {
               OcclusionPerf.refinedStep();
               if (firecontrolcompat$solidAt(var0, var1, var2, var10, var3, var7)) {
                  return var10;
               }
            }

            double var26 = var3 - 4.0;
            double var27 = Math.max(8.0, var3 / 384.0);
            int var14 = 0;

            for (double var15 = 2.5; var15 < var26; var15 += var27) {
               OcclusionPerf.coarseStep();
               if (++var14 >= 16) {
                  var14 = 0;
                  if (firecontrolcompat$outOfBudget()) {
                     OcclusionPerf.skipBudget();
                     return -1.0;
                  }
               }

               if (firecontrolcompat$solidAt(var0, var1, var2, var15, var3, var7)) {
                  double var17 = Math.max(2.5, var15 - var27);

                  for (double var19 = var17; var19 <= var15 + 1.0E-9; var19++) {
                     OcclusionPerf.refinedStep();
                     if (firecontrolcompat$solidAt(var0, var1, var2, var19, var3, var7)) {
                        return var19;
                     }
                  }

                  return var15;
               }
            }

            return -1.0;
         } finally {
            PerfProbe.OCCLUSION_SAMPLE.record(var5);
         }
      } else {
         return -1.0;
      }
   }

   private static boolean firecontrolcompat$solidAt(Level var0, Vec3 var1, Vec3 var2, double var3, double var5, MutableBlockPos var7) {
      double var8 = var3 / var5;
      if (var8 > 0.0 && var8 < 1.0) {
         Vec3 var10 = var1.lerp(var2, var8);
         var7.set(var10.x, var10.y, var10.z);

         BlockState var11;
         try {
            var11 = var0.getBlockState(var7);
         } catch (RuntimeException var14) {
            return false;
         }

         if (!var11.isAir() && var11.getFluidState().isEmpty()) {
            try {
               return !var11.getCollisionShape(var0, var7).isEmpty();
            } catch (RuntimeException var13) {
               return false;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static double firecontrolcompat$sightLimit(double var0) {
      return Math.min(var0 * 1.5, Math.max(512.0, var0));
   }

   private static long firecontrolcompat$tick(Level var0) {
      try {
         return var0 == null ? 0L : var0.getGameTime();
      } catch (Throwable var2) {
         return 0L;
      }
   }

   private static void firecontrolcompat$reportPerf(long var0) {
      try {
         String var2 = OcclusionPerf.reportIfDue(var0);
         if (var2 != null) {
            FireControlCompat.LOGGER.info(var2);
         }

         String var3 = OcclusionPerf.downsampleIfDue(var0);
         if (var3 != null) {
            FireControlCompat.LOGGER.info(var3);
         }
      } catch (RuntimeException var4) {
      }
   }

   private static BlockSpace firecontrolcompat$root(Level var0, long var1) {
      if (rootMemoOut != null && rootMemoIn == var0 && var1 - rootMemoAt < 20L) {
         return rootMemoOut;
      } else {
         BlockSpace var3 = SubLevelPositions.rootSpace(var0);
         rootMemoIn = var0;
         rootMemoOut = var3;
         rootMemoAt = var1;
         return var3;
      }
   }

   private static String firecontrolcompat$dimension(Level var0) {
      long var1 = firecontrolcompat$tick(var0);
      if (dimensionMemoOut != null && dimensionMemoIn == var0 && var1 - dimensionMemoAt < 40L) {
         return dimensionMemoOut;
      } else {
         String var3 = "-";

         try {
            var3 = var0 == null ? "-" : var0.dimension().location().toString();
         } catch (Throwable var5) {
         }

         dimensionMemoIn = var0;
         dimensionMemoOut = var3;
         dimensionMemoAt = var1;
         return var3;
      }
   }

   @Deprecated
   private static boolean firecontrolcompat$sightCached(
      String var0, long var1, BlockSpace var3, Vec3 var4, Vec3 var5, AABB var6, int[] var7, CompatScanner.Sight var8, int[] var9, long[] var10, long[] var11
   ) {
      if (var4 == null || var5 == null) {
         return false;
      } else if (OcclusionCache.isClear(var0, var4.x, var4.y, var4.z, var5.x, var5.y, var5.z, var1)) {
         OcclusionPerf.skipCache();
         return true;
      } else {
         int var12 = var7 == null ? 0 : var7[0];
         firecontrolcompat$sight(var3, var4, var5, var6, var7, var8, var9, var10, var11);
         if (var8 != null && var8.reason == null && (var7 == null || var7[0] == var12)) {
            OcclusionCache.rememberClear(var0, var4.x, var4.y, var4.z, var5.x, var5.y, var5.z, var1);
         }

         return false;
      }
   }

   private static boolean firecontrolcompat$enter(Level var0, BlockSpace var1, Vec3 var2, double var3, int var5) {
      long var6 = 0L;

      try {
         var6 = var0.getGameTime();
      } catch (Throwable var12) {
      }

      boolean var8 = enterLogAt == 0L || var6 - enterLogAt >= 40L;
      if (!var8) {
         return false;
      } else {
         enterLogAt = var6;
         String var9 = firecontrolcompat$dimension(var0);
         boolean var10 = false;

         try {
            var10 = var1 != null && var1.level != null && var1.level.hasChunkAt(BlockPos.containing(var2));
         } catch (Throwable var13) {
         }

         FireControlCompat.LOGGER
            .info(
               "occlusion enter: total={} reason={} origin={} range={} level={} clip={} root={} sublevel={} chunk={} mode={} space={}",
               new Object[]{
                  var5,
                  var5 <= 0 ? "no-contacts" : "sweep",
                  var2,
                  var3,
                  var9,
                  var1 == null ? "-" : var1.id(),
                  var1 != null && !var1.isPlot(),
                  var1 != null && var1.isPlot(),
                  var10,
                  firecontrolcompat$modeName(),
                  var1 == null ? "-" : var1.id()
               }
            );
         return true;
      }
   }

   private static String firecontrolcompat$modeName() {
      return switch (spaceMode) {
         case 1 -> "root";
         case 2 -> "plot";
         default -> "unknown";
      };
   }

   private static BlockSpace firecontrolcompat$space(Level var0, Vec3 var1, long var2) {
      boolean var4 = spaceMode == 0 || spaceProbeAt == 0L || var2 - spaceProbeAt >= 200L;
      if (!var4) {
         if (spaceMode == 2) {
            BlockSpace var14 = spacePlot;
            if (var14 != null) {
               return var14;
            }
         }

         return firecontrolcompat$root(var0, var2);
      } else {
         spaceProbeAt = var2;
         BlockSpace var5 = firecontrolcompat$root(var0, var2);
         BlockSpace var6 = var1 == null ? null : SubLevelPositions.plotSpace(var0, var1, var5 == null ? null : var5.level);
         CompatScanner.Probe var7 = firecontrolcompat$probe(var5, var1, "root");
         CompatScanner.Probe var8 = var6 == null ? null : firecontrolcompat$probe(var6, var1, "plot");
         boolean var9 = var7 != null && var7.healthy();
         boolean var10 = var8 != null && var8.healthy();
         int var11 = spaceMode;
         String var12;
         BlockSpace var13;
         if (var9) {
            var13 = var5;
            spaceMode = 1;
            var12 = var6 == null ? "root-only" : "root-healthy";
         } else if (var10) {
            var13 = var6;
            spaceMode = 2;
            var12 = "root-blind";
         } else if (var6 != null) {
            var13 = var5;
            spaceMode = 1;
            var12 = "both-blind";
         } else {
            var13 = var5;
            spaceMode = 1;
            var12 = "root-blind-no-sublevel";
         }

         spacePlot = spaceMode == 2 ? var6 : null;
         terrainBlind = spaceMode == 2 ? !var10 : !var9;
         if (var11 != 0 && var11 != spaceMode) {
            OcclusionCache.invalidate();
         }

         FireControlCompat.LOGGER
            .info(
               "occlusion: mode={} reason={} space={} root-down={} root-solid={} plot-down={} plot-solid={} changed={}",
               new Object[]{
                  firecontrolcompat$modeName(),
                  var12,
                  var13 == null ? "-" : var13.id(),
                  var7 == null ? "-" : var7.down(),
                  var7 == null ? 0 : var7.solid(),
                  var8 == null ? "-" : var8.down(),
                  var8 == null ? 0 : var8.solid(),
                  var11 != 0 && var11 != spaceMode
               }
            );
         return var13;
      }
   }

   private static CompatScanner.Probe firecontrolcompat$probe(BlockSpace var0, Vec3 var1, String var2) {
      if (var0 != null && var0.level != null && var1 != null) {
         try {
            Vec3 var3 = var1.add(0.0, 96.0, 0.0);
            Vec3 var4 = var1.add(0.0, -32.0, 0.0);
            CompatScanner.Sight var5 = new CompatScanner.Sight();
            int[] var6 = new int[]{600};
            long[] var7 = new long[1];
            long[] var8 = new long[1];
            int[] var9 = new int[1];
            firecontrolcompat$sight(var0, var3, var4, null, var9, var5, var6, var7, var8);
            CompatScanner.Probe var10 = new CompatScanner.Probe(
               var0.id(), var5.reason == null ? "clear" : var5.reason, (int)var8[0], var5.method, var5.block, var5.hit
            );
            FireControlCompat.LOGGER
               .info(
                  "occlusion selftest: space={} level={} from={} to={} span={} down={} solid={} method={} block={} at={} samples={} blind={}",
                  new Object[]{
                     var2,
                     var0.id(),
                     var3,
                     var4,
                     (int)Math.round(var3.distanceTo(var4)),
                     var10.down(),
                     var10.solid(),
                     var10.method(),
                     var10.block(),
                     var10.hit() < 0.0 ? "-" : String.format(Locale.ROOT, "%.1f", var10.hit()),
                     var7[0],
                     !var10.healthy()
                  }
               );
            return var10;
         } catch (Throwable var11) {
            FireControlCompat.LOGGER.info("occlusion selftest failed: space={} {}", var2, var11.toString());
            return null;
         }
      } else {
         return null;
      }
   }

   private static void firecontrolcompat$reportRay(Level var0, Vec3 var1, Vec3 var2, double var3, CompatScanner.Sight var5) {
      try {
         double var6 = Math.sqrt(Math.max(0.0, var3));
         FireControlCompat.LOGGER
            .info(
               "occlusion ray: from={} to={} span={} hit={} method={} block={} at={} verdict={} space={} span-ok={}",
               new Object[]{
                  var1,
                  var2,
                  String.format(Locale.ROOT, "%.1f", var6),
                  var5.hit < 0.0 ? "miss" : String.format(Locale.ROOT, "%.1f", var5.hit),
                  var5.method,
                  var5.block,
                  var5.hit < 0.0 ? "-" : String.format(Locale.ROOT, "%.1f", var5.hit),
                  var5.reason == null ? "visible" : "occluded:" + var5.reason,
                  var5.space,
                  var6 < 1000000.0
               }
            );
      } catch (Throwable var8) {
      }
   }

   public static boolean overlooks(Level var0, Vec3 var1, double var2, Vec3 var4, AABB var5) {
      if (var0 != null && var1 != null && var4 != null && OcclusionSwitch.enabled()) {
         if (RadarTerrain.available()) {
            try {
               UUID var6 = RadarTerrain.syntheticId(var0, var4);
               Boolean var7 = RadarTerrain.clearNow(var0, var1, var0, Set.of(), new Spot(var6, var4, var5, Set.of()));
               if (var7 != null) {
                  return !var7;
               }
            } catch (Throwable var16) {
            }
         }

         double var17 = var2 * 1.5;
         double var8 = var4.distanceToSqr(var1);
         if (var8 > var17 * var17) {
            return false;
         } else {
            double var10 = firecontrolcompat$sightLimit(var2);
            if (var8 > var10 * var10) {
               OcclusionPerf.skipRange();
               return false;
            } else {
               long var12 = firecontrolcompat$tick(var0);
               CompatScanner.Sight var14 = new CompatScanner.Sight();
               boolean var15 = firecontrolcompat$sightCached(
                  firecontrolcompat$dimension(var0),
                  var12,
                  firecontrolcompat$space(var0, var1, var12),
                  var1,
                  var4,
                  var5,
                  new int[1],
                  var14,
                  new int[]{2400},
                  new long[1],
                  new long[1]
               );
               firecontrolcompat$reportPerf(var12);
               return !var15 && var14.reason != null;
            }
         }
      } else {
         return false;
      }
   }

   @Deprecated
   private static String blockedReason(String var0, long var1, BlockSpace var3, Vec3 var4, Vec3 var5, AABB var6, int[] var7) {
      CompatScanner.Sight var8 = new CompatScanner.Sight();
      firecontrolcompat$sightCached(var0, var1, var3, var4, var5, var6, var7, var8, new int[]{2400}, new long[1], new long[1]);
      return var8.reason;
   }

   @Deprecated
   private static void firecontrolcompat$sight(
      BlockSpace var0, Vec3 var1, Vec3 var2, AABB var3, int[] var4, CompatScanner.Sight var5, int[] var6, long[] var7, long[] var8
   ) {
      long var9 = System.nanoTime();
      boolean var11 = false;

      try {
         firecontrolcompat$sightOnce(var0, var1, var2, var3, var4, var5, var6, var7, var8);
         var11 = var5 != null && var5.reason != null;
      } finally {
         OcclusionPerf.record(System.nanoTime() - var9, var11);
      }
   }

   @Deprecated
   private static void firecontrolcompat$sightOnce(
      BlockSpace var0, Vec3 var1, Vec3 var2, AABB var3, int[] var4, CompatScanner.Sight var5, int[] var6, long[] var7, long[] var8
   ) {
      if (var0 != null && var0.level != null && var1 != null && var2 != null && var5 != null) {
         var5.space = var0.name;
         Vec3 var9 = var0.toLocal(var1);
         Vec3 var10 = var0.toLocal(var2);
         if (var9 != null && var10 != null) {
            double var11 = var9.distanceTo(var10);
            double var13 = var1.distanceTo(var2);
            if (var11 > 1.0E-6 && Double.isFinite(var11)) {
               try {
                  BlockPos var15 = BlockPos.containing(var10);
                  if (!var0.level.getFluidState(var15).isEmpty()) {
                     var5.reason = "fluid";
                     var5.method = "fluid";
                     return;
                  }

                  if (var3 != null && submergedPart(var0.level, firecontrolcompat$localBox(var0, var3)) > 0.1) {
                     var5.reason = "submerged";
                     var5.method = "fluid";
                     return;
                  }
               } catch (LinkageError | RuntimeException var31) {
                  var4[0]++;
               }

               if (var11 > 256.0) {
                  double var33 = firecontrolcompat$downsampledBlocked(var0.level, var9, var10, var11);
                  if (var33 >= 0.0) {
                     var5.reason = "terrain";
                     var5.method = "downsample";
                     var5.hit = var11 > 1.0E-9 ? var33 * (var13 / var11) : var33;
                     var5.block = "downsample";
                  }
               } else {
                  boolean var32 = false;

                  try {
                     long var16 = PerfProbe.OCCLUSION_CLIP.begin();

                     BlockHitResult var18;
                     try {
                        var18 = SubLevelPositions.clipIn(var0.level, var9, var10);
                     } finally {
                        PerfProbe.OCCLUSION_CLIP.record(var16);
                     }

                     if (var18 != null && var18.getType() == Type.BLOCK) {
                        double var19 = var18.getLocation().distanceTo(var9);
                        var5.method = "clip";
                        var5.hit = var11 > 1.0E-9 ? var19 * (var13 / var11) : var19;

                        try {
                           var5.block = String.valueOf(BuiltInRegistries.BLOCK.getKey(var0.level.getBlockState(var18.getBlockPos()).getBlock()));
                        } catch (RuntimeException var28) {
                           var5.block = "?";
                        }

                        if (var19 >= 2.5 && var19 < var11 - 2.0) {
                           var5.reason = "terrain";
                           return;
                        }

                        var32 = var19 >= 2.5;
                     }
                  } catch (LinkageError | RuntimeException var30) {
                     var4[0]++;
                  }

                  if (!var32) {
                     try {
                        double var34 = firecontrolcompat$march(var0.level, var9, var10, var6, var7);
                        if (var34 >= 0.0 && var34 * var11 < var11 - 2.0) {
                           if (var8 != null) {
                              var8[0]++;
                           }

                           var5.reason = "terrain";
                           var5.method = "march";
                           var5.hit = var34 * var13;
                           var5.block = "march";
                        }
                     } catch (LinkageError | RuntimeException var27) {
                        var4[0]++;
                     }
                  }
               }
            }
         }
      }
   }

   private static AABB firecontrolcompat$localBox(BlockSpace var0, AABB var1) {
      if (var0 != null && var0.isPlot() && var1 != null) {
         try {
            Vec3 var2 = var1.getCenter();
            Vec3 var3 = var0.toLocal(var2);
            return var3 != null && Double.isFinite(var3.x) ? var1.move(var3.x - var2.x, var3.y - var2.y, var3.z - var2.z) : var1;
         } catch (RuntimeException var4) {
            return var1;
         }
      } else {
         return var1;
      }
   }

   @Deprecated
   private static double firecontrolcompat$march(Level var0, Vec3 var1, Vec3 var2, int[] var3, long[] var4) {
      if (var0 != null && var1 != null && var2 != null && var3 != null && var3[0] > 0) {
         double var5 = var1.distanceTo(var2);
         if (!(var5 > 2.0)) {
            return -1.0;
         } else {
            int var7 = (int)Math.ceil(var5 / firecontrolcompat$marchStep(var5));
            int var8 = var5 <= 96.0 ? 1200 : 384;
            int var9 = Math.min(Math.min(var7, var8), var3[0]);
            if (var9 <= 2) {
               return -1.0;
            } else {
               var3[0] -= var9;
               MutableBlockPos var10 = new MutableBlockPos();

               for (int var11 = 1; var11 < var9; var11++) {
                  double var12 = (double)var11 / var9;
                  double var14 = var5 * var12;
                  if (var14 > var5 - 2.0) {
                     return -1.0;
                  }

                  Vec3 var16 = var1.lerp(var2, var12);
                  var10.set(var16.x, var16.y, var16.z);
                  if (var4 != null) {
                     var4[0]++;
                  }

                  BlockState var17;
                  try {
                     var17 = var0.getBlockState(var10);
                  } catch (RuntimeException var19) {
                     return -1.0;
                  }

                  if (!var17.isAir() && var17.getFluidState().isEmpty()) {
                     try {
                        if (var17.getCollisionShape(var0, var10).isEmpty()) {
                           continue;
                        }
                     } catch (RuntimeException var20) {
                        continue;
                     }

                     if (!(var14 < 2.5)) {
                        return var12;
                     }
                  }
               }

               return -1.0;
            }
         }
      } else {
         return -1.0;
      }
   }

   private static double firecontrolcompat$marchStep(double var0) {
      if (!(var0 > 0.0) || !Double.isFinite(var0)) {
         return 1.5;
      } else if (var0 <= 24.0) {
         return 1.0;
      } else if (var0 <= 96.0) {
         return 1.5;
      } else {
         return var0 <= 256.0 ? 3.0 : 6.0;
      }
   }

   public static CompatScanner.TerrainReport stripTerrainBlockedDisplay(Level var0, Vec3 var1, double var2, List<Contact> var4) {
      return stripTerrainBlockedDisplay(var0, var1, var2, var4, Set.of(), var0);
   }

   public static CompatScanner.TerrainReport stripTerrainBlockedDisplay(Level var0, Vec3 var1, double var2, List<Contact> var4, Set<UUID> var5, Object var6) {
      if (var0 == null || var1 == null || var4 == null || var4.isEmpty()) {
         return new CompatScanner.TerrainReport(var4 == null ? 0 : var4.size(), 0, 0, 0, 0, 0, 0, "disabled");
      } else if (!OcclusionSwitch.enabled()) {
         firecontrolcompat$logSkipOff("display", var0);
         return new CompatScanner.TerrainReport(var4.size(), var4.size(), 0, 0, 0, 0, 0, "disabled");
      } else {
         CompatScanner.TerrainReport var7 = firecontrolcompat$stripUpstream(
            "display",
            var0,
            var1,
            var2,
            var4,
            var0x -> var0x == null ? null : new Spot(var0x.key() == null ? null : var0x.key().id(), var0x.center(), var0x.bounds(), var0x.members()),
            var5,
            var6
         );
         if (var7 != null) {
            return var7;
         } else {
            long var8 = firecontrolcompat$tick(var0);
            String var10 = firecontrolcompat$dimension(var0);
            OcclusionPerf.beginSweep();
            BlockSpace var11 = firecontrolcompat$space(var0, var1, var8);
            double var12 = var2 * 1.5 * var2 * 1.5;
            double var14 = firecontrolcompat$sightLimit(var2);
            double var16 = var14 * var14;
            int var18 = var4.size();
            int[] var19 = new int[1];
            var4.removeIf(var10x -> {
               Vec3 var11x = var10x == null ? null : var10x.center();
               if (var11x == null) {
                  return false;
               } else {
                  double var12x = var11x.distanceToSqr(var1);
                  if (var12x > var12) {
                     return false;
                  } else if (var12x > var16) {
                     OcclusionPerf.skipRange();
                     return false;
                  } else {
                     return blockedReason(var10, var8, var11, var1, var11x, var10x.bounds(), var19) != null;
                  }
               }
            });
            int var20 = Math.max(0, var18 - var4.size());
            CompatScanner.TerrainReport var21 = new CompatScanner.TerrainReport(
               var18, var18 - var20, var20, 0, var20, 0, var19[0], var19[0] > 0 ? "raycast-fail" : (var11 != null && var11.isPlot() ? "plot" : "none")
            );
            reportOcclusion(var0, var21);
            firecontrolcompat$reportPerf(var8);
            return var21;
         }
      }
   }

   private static <T> CompatScanner.TerrainReport firecontrolcompat$stripUpstream(
      String var0, Level var1, Vec3 var2, double var3, List<T> var5, Function<T, Spot> var6, Set<UUID> var7, Object var8
   ) {
      if (!RadarTerrain.available()) {
         return null;
      } else {
         double var9 = var3 * 1.5;
         double var11 = var9 * var9;
         ArrayList var13 = new ArrayList(var5.size());

         for (Object var15 : var5) {
            Spot var16;
            try {
               var16 = var6.apply((T)var15);
            } catch (Throwable var20) {
               continue;
            }

            if (var16 != null && var16.id() != null && var16.center() != null && !(var16.center().distanceToSqr(var2) > var11)) {
               var13.add(var16);
            }
         }

         Verdict var21;
         try {
            var21 = RadarTerrain.inspect(var1, var2, var8, var7, var13);
         } catch (Throwable var19) {
            return null;
         }

         if (var21 == null) {
            return null;
         } else {
            int var22 = var5.size();
            Set var23 = var21.hidden();
            if (!var23.isEmpty()) {
               var5.removeIf(var2x -> {
                  try {
                     Spot var3x = (Spot)var6.apply(var2x);
                     return var3x != null && var3x.id() != null && var23.contains(var3x.id());
                  } catch (Throwable var4) {
                     return false;
                  }
               });
            }

            int var17 = var22 - var5.size();
            CompatScanner.TerrainReport var18 = new CompatScanner.TerrainReport(var22, var5.size(), var17, 0, var17, 0, 0, "upstream");
            reportOcclusion(var1, var18);
            firecontrolcompat$logUpstream(var0, var1, var21, var17, var3);
            return var18;
         }
      }
   }

   private static Set<UUID> firecontrolcompat$own(StabilizerControllerBlockEntity var0) {
      try {
         Set var1 = var0 == null ? null : var0.getOwnControlledSubLevelIds();
         return var1 == null ? Set.of() : var1;
      } catch (Throwable var2) {
         return Set.of();
      }
   }

   private static Set<UUID> firecontrolcompat$own(ConnectedDisplayBlockEntity var0) {
      try {
         Set var1 = var0 == null ? null : var0.getOwnStructureIdsForIff();
         return var1 == null ? Set.of() : var1;
      } catch (Throwable var2) {
         return Set.of();
      }
   }

   private static void firecontrolcompat$logUpstream(String var0, Level var1, Verdict var2, int var3, double var4) {
      long var6 = firecontrolcompat$tick(var1);
      if (var3 > 0 || upstreamLogAt == 0L || var6 - upstreamLogAt >= 40L) {
         upstreamLogAt = var6;
         FireControlCompat.LOGGER
            .info(
               "occlusion: engine=upstream scope={} judged={} visible={} pending={} hidden={} own={} range={}",
               new Object[]{var0, var2.total(), var2.visible(), var2.pending(), var3, var2.own(), var4}
            );
      }
   }

   private static void firecontrolcompat$logSkipOff(String var0, Level var1) {
      long var2 = firecontrolcompat$tick(var1);
      if ("display".equals(var0)) {
         if (skipOffLogAtDisplay != 0L && var2 - skipOffLogAtDisplay < 40L) {
            return;
         }

         skipOffLogAtDisplay = var2;
      } else {
         if (skipOffLogAtController != 0L && var2 - skipOffLogAtController < 40L) {
            return;
         }

         skipOffLogAtController = var2;
      }

      FireControlCompat.LOGGER.info("occlusion: skip-off scope={} judged=0 reads=0", var0);
   }

   private static void reportOcclusion(Level var0, CompatScanner.TerrainReport var1) {
      long var2 = 0L;

      try {
         var2 = var0 == null ? 0L : var0.getGameTime();
      } catch (Throwable var5) {
      }

      boolean var4 = var1.occluded() > 0 || "raycast-fail".equals(var1.reason());
      if (var4 || occlusionLogAt == 0L || var2 - occlusionLogAt >= 40L) {
         occlusionLogAt = var2;
         FireControlCompat.LOGGER
            .info(
               "occlusion: total={} visible={} occluded={} fluid={} terrain={} submerged={} raycastfail={} reason={} blind={} mode={}",
               new Object[]{
                  var1.total(),
                  var1.visible(),
                  var1.occluded(),
                  var1.fluid(),
                  var1.terrain(),
                  var1.submerged(),
                  var1.raycastFailures(),
                  var1.reason(),
                  terrainBlind,
                  firecontrolcompat$modeName()
               }
            );
      }
   }

   public static void appendOverheadContacts(StabilizerControllerBlockEntity var0, List<RadarContact> var1) {
      Level var2 = var0.getLevel();
      if (var2 != null && !var0.isAircraftRadarMode()) {
         Vec3 var3 = var0.getRadarOrigin();
         if (var3 != null) {
            double var4 = var0.getRadarRange();
            double var6 = var0.getRadarElevation();
            HashSet var8 = new HashSet();

            for (RadarContact var10 : var1) {
               var8.add(var10.subLevelId());
            }

            HashSet var16 = new HashSet();
            int var17 = 0;
            int var11 = 0;

            for (Entity var13 : firecontrolcompat$candidates(var2, var0, var3, var4)) {
               if (var16.add(var13.getUUID()) && !var8.contains(var13.getUUID()) && !isOwnFireControlOrdnance(var13) && isOrdnance(var13)) {
                  Vec3 var14 = MianbaoMissileCompat.getWorldPosition(var13);
                  AABB var15 = var13.getBoundingBox();
                  if (var14 != null
                     && var15 != null
                     && !(var14.distanceTo(var3) > var4)
                     && !outsideCruiseStealth(var14, var3, var13)
                     && !elevationWindowHolds(var0, var3, var15)) {
                     var17++;
                     if (overlooks(var2, var3, var4, var14, var15)) {
                        var11++;
                     } else {
                        var1.add(new RadarContact(var13.getUUID(), var14, MianbaoMissileCompat.getWorldVelocity(var13), var15, Set.of(), true));
                     }
                  }
               }
            }

            if (var17 > 0) {
               FireControlCompat.LOGGER
                  .info("occlusion: scope=overhead total={} visible={} occluded={} reason={}", new Object[]{var17, var17 - var11, var11, "none"});
            }
         }
      }
   }

   private static boolean isOrdnance(Entity var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            return TargetClassifier.isCompatMissile(var0)
               || MianbaoAirDefenseCompat.isMissile(var0)
               || MianbaoMissileCompat.isGuidedMissile(var0)
               || MianbaoCruiseMissileCompat.isRadarMissile(var0)
               || MianbaoAircraftCompat.isAirToGroundMissile(var0);
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   private static double lowestElevationDegrees(Vec3 var0, AABB var1) {
      double var2 = Math.max(var1.minX, Math.min(var1.maxX, var0.x));
      double var4 = Math.max(var1.minZ, Math.min(var1.maxZ, var0.z));
      double var6 = Math.sqrt((var2 - var0.x) * (var2 - var0.x) + (var4 - var0.z) * (var4 - var0.z));
      double var8 = 0.0;

      for (double var13 : new double[]{var1.minX, var1.maxX}) {
         for (double var18 : new double[]{var1.minZ, var1.maxZ}) {
            var8 = Math.max(var8, Math.sqrt((var13 - var0.x) * (var13 - var0.x) + (var18 - var0.z) * (var18 - var0.z)));
         }
      }

      double var20 = var1.minY - var0.y;
      return Math.toDegrees(Math.atan2(var20, Math.max(1.0E-6, var20 <= 0.0 ? var6 : var8)));
   }

   private static boolean isOwnFireControlOrdnance(Entity var0) {
      boolean var1 = var0.getPersistentData().getBoolean("CreateFireControlDisplayGuided")
         || var0.getPersistentData().getBoolean("CreateFireControlAaGuided")
         || var0.getPersistentData().getBoolean("CreateFireControlIntercepted");
      return !var1 ? false : !TargetClassifier.isHeavyAaMissile(var0);
   }

   private static List<Entity> firecontrolcompat$candidates(Level var0, StabilizerControllerBlockEntity var1, Vec3 var2, double var3) {
      long var5 = var0.getGameTime();
      CompatScanner.CachedScan var7 = SCAN_CACHE.get(var1);
      ArrayList var8 = new ArrayList();
      if (var7 != null && var5 - var7.tick() < 4L) {
         for (Entity var10 : var7.candidates()) {
            if (var10.isAlive() && !var10.isRemoved()) {
               var8.add(var10);
            }
         }

         return var8;
      } else {
         HashSet var9 = new HashSet();
         scanEntities(var0, var2, var3, var2x -> {
            if (!isOwnFireControlOrdnance(var2x) && !var9.contains(var2x.getUUID())) {
               if (isOrdnance(var2x)) {
                  var9.add(var2x.getUUID());
                  var8.add(var2x);
               }
            }
         });
         SCAN_CACHE.put(var1, new CompatScanner.CachedScan(var5, List.copyOf(var8)));
         return var8;
      }
   }

   private static void scanEntities(Level var0, Vec3 var1, double var2, CompatScanner.EntityConsumer var4) {
      AABB var5 = new AABB(var1, var1).inflate(var2);
      Level var6 = rootLevel(var0);
      if (var6 != null && var6 != var0) {
         for (Entity var8 : var6.getEntitiesOfClass(Entity.class, var5, var0x -> var0x.isAlive() && !var0x.isRemoved())) {
            var4.accept(var8);
         }
      }

      for (Entity var10 : var0.getEntitiesOfClass(Entity.class, var5, var0x -> var0x.isAlive() && !var0x.isRemoved())) {
         var4.accept(var10);
      }
   }

   private static Level rootLevel(Level var0) {
      try {
         return SubLevelContainer.getContainer(var0).getLevel();
      } catch (Throwable var2) {
         return var0;
      }
   }

   private static boolean inRadarVolume(StabilizerControllerBlockEntity var0, boolean var1, Vec3 var2, Vec3 var3, AABB var4, double var5) {
      if (var3.distanceToSqr(var2) > var5 * var5) {
         return false;
      } else if (var1) {
         Vec3 var25 = var0.getAircraftRadarForward();
         Vec3 var8 = var0.getAircraftRadarUp();
         Vec3 var26 = var25.cross(var8).normalize();
         Vec3 var10 = var25.subtract(var8.scale(var25.dot(var8))).normalize();
         Vec3 var27 = var3.subtract(var2);
         double var12 = var27.dot(var10);
         if (var12 <= 0.0) {
            return false;
         } else {
            double var14 = Math.toDegrees(Math.atan2(var27.dot(var26), var12));
            double var28 = Math.toDegrees(Math.atan2(var27.dot(var8), Math.sqrt(var12 * var12 + Math.pow(var27.dot(var26), 2.0))));
            AircraftRadarAngles var29 = var0.getAircraftRadarSettingsAngles();
            double var19 = var29 == null ? 180.0 : var29.maxAzimuth();
            double var30 = var29 == null ? 180.0 : var29.maxElevation();
            return Math.abs(var14) <= var19 * 0.5 && Math.abs(var28) <= var30 * 0.5;
         }
      } else {
         double var7 = Math.max(var4.minX, Math.min(var4.maxX, var2.x));
         double var9 = Math.max(var4.minZ, Math.min(var4.maxZ, var2.z));
         double var11 = Math.sqrt((var7 - var2.x) * (var7 - var2.x) + (var9 - var2.z) * (var9 - var2.z));
         double var13 = 0.0;

         for (double var18 : new double[]{var4.minX, var4.maxX}) {
            for (double var23 : new double[]{var4.minZ, var4.maxZ}) {
               var13 = Math.max(var13, Math.sqrt((var18 - var2.x) * (var18 - var2.x) + (var23 - var2.z) * (var23 - var2.z)));
            }
         }

         return elevationWindowHolds(var0, var2, var4, var11, var13);
      }
   }

   private static boolean elevationWindowHolds(StabilizerControllerBlockEntity var0, Vec3 var1, AABB var2) {
      double var3 = Math.max(var2.minX, Math.min(var2.maxX, var1.x));
      double var5 = Math.max(var2.minZ, Math.min(var2.maxZ, var1.z));
      double var7 = Math.sqrt((var3 - var1.x) * (var3 - var1.x) + (var5 - var1.z) * (var5 - var1.z));
      double var9 = 0.0;

      for (double var14 : new double[]{var2.minX, var2.maxX}) {
         for (double var19 : new double[]{var2.minZ, var2.maxZ}) {
            var9 = Math.max(var9, Math.sqrt((var14 - var1.x) * (var14 - var1.x) + (var19 - var1.z) * (var19 - var1.z)));
         }
      }

      return elevationWindowHolds(var0, var1, var2, var7, var9);
   }

   private static boolean elevationWindowHolds(StabilizerControllerBlockEntity var0, Vec3 var1, AABB var2, double var3, double var5) {
      double var7 = var2.minY - var1.y;
      double var9 = var2.maxY - var1.y;
      double var11 = Math.toDegrees(Math.atan2(var7, Math.max(1.0E-6, var7 <= 0.0 ? var3 : var5)));
      double var13 = Math.toDegrees(Math.atan2(var9, Math.max(1.0E-6, var9 >= 0.0 ? var3 : var5)));
      return var13 >= -var0.getRadarDepression() && var11 <= var0.getRadarElevation();
   }

   private static void appendShaolibDisplayContacts(Level var0, List<Contact> var1, Vec3 var2, double var3, Vec3 var5, Set<UUID> var6) {
      if (ShaolibBridge.available()) {
         if (rootLevel(var0) instanceof ServerLevel var8) {
            String var9 = var8.dimension().location().toString();

            for (Object var11 : ShaolibBridge.activeInstances()) {
               if (var11 != null && ShaolibBridge.isTauOrHellfire(var11) && ShaolibBridge.isAlive(var11) && var9.equals(ShaolibBridge.dimensionId(var11))) {
                  UUID var12 = ShaolibBridge.uuidFor(var11);
                  if (!var6.contains(var12)) {
                     Vec3 var13 = ShaolibBridge.position(var11);
                     if (var13 != null) {
                        double var14 = var13.distanceTo(var2);
                        if (!(var14 > var3) && !(var14 < 1.0)) {
                           Vec3 var16 = ShaolibBridge.velocity(var11);
                           Vec3 var17 = var13.subtract(var2).normalize();
                           double var18 = -var16.subtract(var5).dot(var17) * 20.0;
                           var1.add(new Contact(new TargetKey(var12, false), Set.of(), var13, var16, new AABB(var13, var13).inflate(0.75), var14, var18, true));
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private static void appendShaolibRadarContacts(
      Level var0, List<RadarContact> var1, Set<UUID> var2, StabilizerControllerBlockEntity var3, boolean var4, Vec3 var5, double var6
   ) {
      if (ShaolibBridge.available()) {
         if (rootLevel(var0) instanceof ServerLevel var9) {
            String var10 = var9.dimension().location().toString();

            for (Object var12 : ShaolibBridge.activeInstances()) {
               if (var12 != null && ShaolibBridge.isTauOrHellfire(var12) && ShaolibBridge.isAlive(var12) && var10.equals(ShaolibBridge.dimensionId(var12))) {
                  UUID var13 = ShaolibBridge.uuidFor(var12);
                  if (!var2.contains(var13)) {
                     Vec3 var14 = ShaolibBridge.position(var12);
                     if (var14 != null) {
                        AABB var15 = new AABB(var14, var14).inflate(0.75);
                        if (inRadarVolume(var3, var4, var5, var14, var15, var6)) {
                           var1.add(new RadarContact(var13, var14, ShaolibBridge.velocity(var12), var15, Set.of(), true));
                        }
                     }
                  }
               }
            }
         }
      }
   }

   static {
      StartupProbe.staticBegin("CompatScanner");
      StartupProbe.staticEnd("CompatScanner");
   }

   private record CachedScan(long tick, List<Entity> candidates) {
   }

   private interface EntityConsumer {
      void accept(Entity var1);
   }

   private record Probe(String space, String down, int solid, String method, String block, double hit) {
      boolean healthy() {
         return this.solid > 0 || !"clear".equals(this.down);
      }
   }

   @Deprecated
   private static final class Sight {
      String reason;
      String method = "-";
      double hit = -1.0;
      String block = "-";
      String space = "-";
   }

   private record SweepCells(int ox, int oy, int oz, int tx, int ty, int tz) {
   }

   public record TerrainReport(int total, int visible, int occluded, int fluid, int terrain, int submerged, int raycastFailures, String reason) {
   }
}

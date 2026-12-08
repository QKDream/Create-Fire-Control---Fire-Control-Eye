package com.hooya.stabilizedturret.content.controller;

import com.hooya.stabilizedturret.client.ClientBindingState;
import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat.Type;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity.BoundDevice;
import com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity;
import com.hooya.stabilizedturret.content.iff.IffTransponderBlockEntity;
import com.hooya.stabilizedturret.content.loader.CannonAutoLoader;
import com.hooya.stabilizedturret.content.loader.MzLoaderAutomation;
import com.hooya.stabilizedturret.network.BindingSessionPayload;
import com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock;
import net.neoforged.neoforge.event.level.BlockEvent.BreakEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent.Post;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

@EventBusSubscriber(
   modid = "create_fire_control"
)
public final class StabilizerBindingHandler {

    // FCC: 我们新增的两个槽位在替换版 BindingSlot 里的下标（对着上游 jar 编译时不能写符号）
    private static final int FCC_DATALINK = 25;
    private static final int FCC_EW = 26;

    private static BindingSlot firecontrolcompat$slot(int ordinal) {
        try {
            BindingSlot[] all = BindingSlot.values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 1 = datalink pod, 2 = EW pod, 0 = not ours (matched by registry name only). */
    private static int firecontrolcompat$slotKind(Level level, BlockPos pos) {
        try {
            if (level == null || pos == null) {
                return 0;
            }
            String id = String.valueOf(net.minecraft.core.registries.BuiltInRegistries.BLOCK
                    .getKey(level.getBlockState(pos).getBlock()));
            if ("firecontrolcompat:datalink_pod".equals(id)
                    || "firecontrolcompat:datalink_antenna".equals(id)) {
                return 1;
            }
            if ("mianbaos_modernwarfare:electronic_jaming_pod".equals(id)) {
                return 2;
            }
        } catch (Throwable ignored) {
            return 0;
        }
        return 0;
    }
   private static final long BINDING_TIMEOUT_TICKS = 1200L;
   private static final Map<UUID, StabilizerBindingHandler.PendingBinding> PENDING = new HashMap<>();

   @SubscribeEvent
   public static void onPlayerTick(Post event) {
      if (event.getEntity() instanceof ServerPlayer player && PENDING.containsKey(player.getUUID())) {
         StabilizerBindingHandler.PendingBinding pending = PENDING.get(player.getUUID());
         if (pending != null) {
            if (pending.expiresAt() < player.level().getGameTime()
               || !pending.source().isInDimension(player.level())
               || !AllItems.WRENCH.isIn(player.getMainHandItem()) && !AllItems.WRENCH.isIn(player.getOffhandItem())) {
               cancelBinding(player, false);
            }
         }
      }
   }

   @SubscribeEvent
   public static void onPlayerLoggedOut(PlayerLoggedOutEvent event) {
      if (event.getEntity() instanceof ServerPlayer player) {
         PENDING.remove(player.getUUID());
      }
   }

   @SubscribeEvent(
      priority = EventPriority.LOWEST
   )
   public static void onBlockBroken(BreakEvent event) {
      if (event.getLevel() instanceof Level level && !level.isClientSide) {
         ControllerTracker.invalidateBindingsAt(level, event.getPos());
         ConnectedDisplayBlockEntity.invalidateBindingsAt(level, event.getPos());
      }
   }

   @SubscribeEvent(
      priority = EventPriority.HIGHEST
   )
   public static void onRightClickBlock(RightClickBlock event) {
      Level level = event.getLevel();
      BlockPos clickedPos = event.getPos();
      boolean wrench = AllItems.WRENCH.isIn(event.getItemStack());
      if (level.isClientSide) {
         if (!wrench
            || !(level.getBlockEntity(clickedPos) instanceof StabilizerControllerBlockEntity)
               && !(level.getBlockEntity(clickedPos) instanceof CannonAutoLoader)
               && !ClientBindingState.isActive()) {
            if (isBearingPart(level, clickedPos)) {
               if (event.getItemStack().getItem() instanceof BlockItem) {
                  return;
               }

               boolean boundBearing = ControllerTracker.isBoundBearingFast(level, clickedPos);
               boolean emptyHand = event.getItemStack().isEmpty();
               boolean sneak = event.getEntity() != null && event.getEntity().isShiftKeyDown();
               if (!emptyHand && !wrench) {
                  return;
               }

               if (boundBearing && (!wrench || !sneak)) {
                  consume(event);
               }
            }
         } else {
            consume(event);
         }
      } else if (event.getEntity() instanceof ServerPlayer player) {
         StabilizerBindingHandler.PendingBinding var12 = PENDING.get(player.getUUID());
         if (wrench && level.getBlockEntity(clickedPos) instanceof StabilizerControllerBlockEntity controller) {
            BindingRef controllerRef = BindingRef.capture(level, clickedPos);
            if (var12 != null && var12.kind() == StabilizerBindingHandler.BindingKind.FIRE_CONTROL && var12.source().equals(controllerRef)) {
               cancelBinding(player, false);
               player.displayClientMessage(Component.translatable("message.create_fire_control.binding.cancelled"), true);
            } else {
               PENDING.put(
                  player.getUUID(),
                  new StabilizerBindingHandler.PendingBinding(StabilizerBindingHandler.BindingKind.FIRE_CONTROL, controllerRef, level.getGameTime() + 1200L)
               );
               PacketDistributor.sendToPlayer(player, bindingPayload(controller), new CustomPacketPayload[0]);
               player.displayClientMessage(Component.translatable("message.create_fire_control.binding.select_module"), true);
            }

            consume(event);
         } else if (wrench && level.getBlockEntity(clickedPos) instanceof CannonAutoLoader loader) {
            BindingRef loaderRef = BindingRef.capture(level, clickedPos);
            if (var12 != null && var12.kind() == StabilizerBindingHandler.BindingKind.CANNON_LOADER && var12.source().equals(loaderRef)) {
               cancelBinding(player, false);
               player.displayClientMessage(Component.translatable("message.create_fire_control.binding.cancelled"), true);
            } else {
               PENDING.put(
                  player.getUUID(),
                  new StabilizerBindingHandler.PendingBinding(StabilizerBindingHandler.BindingKind.CANNON_LOADER, loaderRef, level.getGameTime() + 1200L)
               );
               PacketDistributor.sendToPlayer(player, bindingPayload(loader), new CustomPacketPayload[0]);
               player.displayClientMessage(Component.translatable("message.create_fire_control.loader_binding.select_mount"), true);
            }

            consume(event);
         } else if (wrench && var12 != null) {
            consume(event);
            if (var12.expiresAt() < level.getGameTime()) {
               cancelBinding(player, false);
               player.displayClientMessage(Component.translatable("message.create_fire_control.binding.cancelled"), true);
            } else if (var12.kind() == StabilizerBindingHandler.BindingKind.CANNON_LOADER) {
               if (var12.source().resolve(level) instanceof CannonAutoLoader loader) {
                  if (!MzLoaderAutomation.isSupportedMount(level, clickedPos)) {
                     PacketDistributor.sendToPlayer(player, bindingPayload(loader), new CustomPacketPayload[0]);
                     player.displayClientMessage(Component.translatable("message.create_fire_control.loader_binding.invalid_mount"), true);
                  } else {
                     loader.bindCannonMount(BindingRef.capture(level, clickedPos));
                     PacketDistributor.sendToPlayer(player, bindingPayload(loader), new CustomPacketPayload[0]);
                     player.displayClientMessage(Component.translatable("message.create_fire_control.loader_binding.success"), true);
                  }
               } else {
                  cancelBinding(player, false);
                  player.displayClientMessage(Component.translatable("message.create_fire_control.binding.cancelled"), true);
               }
            } else if (var12.source().resolve(level) instanceof StabilizerControllerBlockEntity controller) {
               BindingSlot detected = detectBindingSlot(level, clickedPos);
               if (detected == null) {
                  PacketDistributor.sendToPlayer(player, bindingPayload(controller), new CustomPacketPayload[0]);
                  player.displayClientMessage(Component.translatable("message.create_fire_control.binding.invalid_auto"), true);
               } else {
                  BindingRef target = BindingRef.capture(level, clickedPos);
                  if (detected == BindingSlot.BEARING && level.getBlockState(clickedPos).getBlock() instanceof SwivelBearingBlock bearingBlock) {
                     BindingSlot defaultRole = bearingBlock.getRotationAxis(level.getBlockState(clickedPos)) == Axis.Y ? BindingSlot.YAW : BindingSlot.PITCH;
                     detected = defaultRole;
                  }

                  controller.bind(detected, target);
                  PacketDistributor.sendToPlayer(player, bindingPayload(controller), new CustomPacketPayload[0]);
                  player.displayClientMessage(Component.translatable("message.create_fire_control.binding.success", new Object[]{detected.displayName()}), true);
               }
            } else {
               cancelBinding(player, false);
               player.displayClientMessage(Component.translatable("message.create_fire_control.binding.cancelled"), true);
            }
         } else if (isBearingPart(level, clickedPos)) {
            if (!(event.getItemStack().getItem() instanceof BlockItem) && (event.getItemStack().isEmpty() || wrench)) {
               SwivelBearingBlockEntity bearing = protectedBearing(level, clickedPos);
               if (bearing != null) {
                  consume(event);
                  if (wrench && player.isShiftKeyDown()) {
                     bearing.disassemble();
                     player.displayClientMessage(Component.translatable("message.create_fire_control.bearing.disassembled"), true);
                  } else {
                     player.displayClientMessage(Component.translatable("message.create_fire_control.bearing.disassemble_requires_wrench"), true);
                  }
               }
            }
         }
      }
   }

   private static SwivelBearingBlockEntity protectedBearing(Level level, BlockPos pos) {
      return ControllerTracker.findBoundAssembledBearing(level, pos);
   }

   private static boolean isBearingPart(Level level, BlockPos pos) {
      BlockEntity blockEntity = level.getBlockEntity(pos);
      return blockEntity instanceof SwivelBearingBlockEntity
         || blockEntity instanceof SwivelBearingPlateBlockEntity
         || level.getBlockState(pos).getBlock() instanceof SwivelBearingPlateBlock;
   }

   static BindingSlot detectBindingSlot(Level level, BlockPos pos) {
        // FCC: 数据链吊舱 / 电子战吊舱 -> 我们新增的槽位（下标 25/26，见 BindingSlot 替换）
        try {
            int fccKind = firecontrolcompat$slotKind(level, pos);
            if (fccKind != 0) {
                BindingSlot fcc = firecontrolcompat$slot(fccKind == 1 ? FCC_DATALINK : FCC_EW);
                if (fcc != null) {
                    return fcc;
                }
            }
        } catch (Throwable ignored) {
            // FCC: 判定出错就继续走上游原逻辑
        }
      if (level.getBlockEntity(pos) instanceof SwivelBearingBlockEntity) {
         return BindingSlot.BEARING;
      } else if (ElectroOpticalPodCompat.isPod(level, pos)) {
         return BindingSlot.POD;
      } else {
         BlockState state = level.getBlockState(pos);
         if (!(state.getBlock() instanceof SeatBlock)
            && !"interiors".equals(state.getBlockHolder().unwrapKey().map(key -> key.location().getNamespace()).orElse(""))) {
            BlockEntity blockEntity = level.getBlockEntity(pos);
            if (blockEntity != null && CannonMountCompat.isCannonMount(blockEntity)) {
               return BindingSlot.CANNON_MOUNT;
            } else {
               ResourceLocation id = level.registryAccess().registryOrThrow(Registries.BLOCK).getKey(state.getBlock());
               if (id != null) {
                  String namespace = id.getNamespace();
                  String path = id.getPath();
                  if ("create_flight_control".equals(namespace) && "forward_indicator".equals(path)) {
                     return BindingSlot.FORWARD_INDICATOR;
                  }

                  if ("createbigcannons".equals(namespace) && path.contains("mount")) {
                     return BindingSlot.CANNON_MOUNT;
                  }
               }

               if (MianbaoBallisticMissileCompat.isBindingTarget(state)) {
                  return BindingSlot.BALLISTIC_MISSILE_LAUNCHER;
               } else if (MianbaoMissileCompat.isLauncher(state)) {
                  return BindingSlot.MISSILE_LAUNCHER;
               } else if (blockEntity instanceof MechanicalBearingBlockEntity) {
                  return BindingSlot.RADAR_BEARING;
               } else if (MianbaoAirDefenseCompat.isLauncher(state)) {
                  return BindingSlot.AA_MISSILE_LAUNCHER;
               } else if (MianbaoAircraftCompat.isRack(state)) {
                  return BindingSlot.AIRCRAFT_MISSILE_RACK;
               } else if (MianbaoRocketPodCompat.isPod(state)) {
                  return BindingSlot.AIRCRAFT_ROCKET_POD;
               } else if (MianbaoCannonTurretPodCompat.isCannonTurret(level, pos)) {
                  return BindingSlot.CANNON_TURRET_POD;
               } else if (MianbaoCountermeasureCompat.isLauncher(state)) {
                  return BindingSlot.COUNTERMEASURE_LAUNCHER;
               } else if (MianbaoRemoteWeaponStationCompat.isStation(level, pos)) {
                  return BindingSlot.REMOTE_WEAPON_STATION;
               } else if (MianbaoAircraftCompat.isRadar(state)) {
                  return BindingSlot.AIRCRAFT_RADAR;
               } else if (blockEntity instanceof IffTransponderBlockEntity) {
                  return BindingSlot.IFF_TRANSPONDER;
               } else if (RemoteControllerCompat.isTerminal(level, pos, Type.WIRELESS)) {
                  return BindingSlot.WIRELESS_CONTROLLER_HUB;
               } else if (RemoteControllerCompat.isTerminal(level, pos, Type.NORMAL)) {
                  return BindingSlot.REMOTE_CONTROLLER_HUB;
               } else {
                  return RemoteControllerCompat.isTerminal(level, pos, Type.ADVANCED) ? BindingSlot.TWEAKED_CONTROLLER_HUB : null;
               }
            }
         } else {
            return BindingSlot.SEAT;
         }
      }
   }

   private static BindingSessionPayload bindingPayload(StabilizerControllerBlockEntity controller) {
      return new BindingSessionPayload(true, findBindingCandidates(controller));
   }

   private static BindingSessionPayload bindingPayload(CannonAutoLoader loader) {
      return new BindingSessionPayload(true, findBindingCandidates(loader));
   }

   private static List<Candidate> findBindingCandidates(StabilizerControllerBlockEntity controller) {
      Level level = controller.getLevel();
      if (level == null) {
         return List.of();
      } else {
         Set<StabilizerBindingHandler.BoundTarget> boundTargets = new HashSet<>();

         for (BoundDevice device : controller.getBoundDevices()) {
            BindingRef ref = device.ref();
            boundTargets.add(new StabilizerBindingHandler.BoundTarget(ref.pos(), ref.subLevelId()));
         }

         return findBindingCandidates(level, controller.getBlockPos(), boundTargets, false);
      }
   }

   private static List<Candidate> findBindingCandidates(CannonAutoLoader loader) {
      Level level = loader.getLevel();
      if (level == null) {
         return List.of();
      } else {
         Set<StabilizerBindingHandler.BoundTarget> boundTargets = new HashSet<>();
         BindingRef binding = loader.getCannonMountBinding();
         if (binding != null) {
            boundTargets.add(new StabilizerBindingHandler.BoundTarget(binding.pos(), binding.subLevelId()));
         }

         return findBindingCandidates(level, loader.getBlockPos(), boundTargets, true);
      }
   }

   private static List<Candidate> findBindingCandidates(
      Level level, BlockPos sourcePos, Set<StabilizerBindingHandler.BoundTarget> boundTargets, boolean cannonMountsOnly
   ) {
      LinkedHashSet<Candidate> candidates = new LinkedHashSet<>();
      Vec3 controllerWorld = Sable.HELPER.projectOutOfSubLevel(level, Vec3.atCenterOf(sourcePos));
      BlockPos center = BlockPos.containing(controllerWorld);
      scanBox(level, center.offset(-24, -24, -24), center.offset(24, 24, 24), controllerWorld, null, boundTargets, candidates, 180000, cannonMountsOnly);
      SubLevelContainer container = SubLevelContainer.getContainer(level);
      if (container != null) {
         for (SubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel != null && !subLevel.isRemoved() && candidates.size() < 1024) {
               BoundingBox3dc worldBounds = subLevel.boundingBox();
               double closestX = Math.max(worldBounds.minX(), Math.min(worldBounds.maxX(), controllerWorld.x));
               double closestY = Math.max(worldBounds.minY(), Math.min(worldBounds.maxY(), controllerWorld.y));
               double closestZ = Math.max(worldBounds.minZ(), Math.min(worldBounds.maxZ(), controllerWorld.z));
               if (!(controllerWorld.distanceToSqr(closestX, closestY, closestZ) > 9216.0)) {
                  Vector3d localMin = new Vector3d(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
                  Vector3d localMax = new Vector3d(Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY);

                  for (int corner = 0; corner < 8; corner++) {
                     Vector3d point = new Vector3d(
                        (corner & 1) == 0 ? worldBounds.minX() : worldBounds.maxX(),
                        (corner & 2) == 0 ? worldBounds.minY() : worldBounds.maxY(),
                        (corner & 4) == 0 ? worldBounds.minZ() : worldBounds.maxZ()
                     );
                     subLevel.logicalPose().transformPositionInverse(point);
                     localMin.min(point);
                     localMax.max(point);
                  }

                  BlockPos min = BlockPos.containing(Math.floor(localMin.x) - 1.0, Math.floor(localMin.y) - 1.0, Math.floor(localMin.z) - 1.0);
                  BlockPos max = BlockPos.containing(Math.ceil(localMax.x) + 1.0, Math.ceil(localMax.y) + 1.0, Math.ceil(localMax.z) + 1.0);
                  scanBox(subLevel.getLevel(), min, max, controllerWorld, subLevel.getUniqueId(), boundTargets, candidates, 300000, cannonMountsOnly);
               }
            }
         }
      }

      return List.copyOf(candidates);
   }

   private static void scanBox(
      Level level,
      BlockPos min,
      BlockPos max,
      Vec3 controllerWorld,
      UUID subLevelId,
      Set<StabilizerBindingHandler.BoundTarget> boundTargets,
      Set<Candidate> candidates,
      int maximumChecks,
      boolean cannonMountsOnly
   ) {
      long sizeX = (long)max.getX() - min.getX() + 1L;
      long sizeY = (long)max.getY() - min.getY() + 1L;
      long sizeZ = (long)max.getZ() - min.getZ() + 1L;
      if (sizeX > 0L && sizeY > 0L && sizeZ > 0L && sizeX * sizeY * sizeZ <= maximumChecks) {
         MutableBlockPos cursor = new MutableBlockPos();

         for (int y = min.getY(); y <= max.getY() && candidates.size() < 1024; y++) {
            for (int z = min.getZ(); z <= max.getZ() && candidates.size() < 1024; z++) {
               for (int x = min.getX(); x <= max.getX() && candidates.size() < 1024; x++) {
                  cursor.set(x, y, z);
                  if (!level.getBlockState(cursor).isAir()
                     && (cannonMountsOnly ? MzLoaderAutomation.isSupportedMount(level, cursor) : detectBindingSlot(level, cursor) != null)) {
                     Vec3 world = Sable.HELPER.projectOutOfSubLevel(level, Vec3.atCenterOf(cursor));
                     if (world.distanceToSqr(controllerWorld) <= 9216.0) {
                        candidates.add(
                           new Candidate(
                              cursor.immutable(), subLevelId, boundTargets.contains(new StabilizerBindingHandler.BoundTarget(cursor.immutable(), subLevelId))
                           )
                        );
                     }
                  }
               }
            }
         }
      }
   }

   private static void consume(RightClickBlock event) {
      event.setCanceled(true);
      event.setCancellationResult(InteractionResult.SUCCESS);
   }

   private static void cancelBinding(ServerPlayer player, boolean notify) {
      PENDING.remove(player.getUUID());
      PacketDistributor.sendToPlayer(player, BindingSessionPayload.inactive(), new CustomPacketPayload[0]);
      if (notify) {
         player.displayClientMessage(Component.translatable("message.create_fire_control.binding.cancelled"), true);
      }
   }

   private StabilizerBindingHandler() {
   }

   private static enum BindingKind {
      FIRE_CONTROL,
      CANNON_LOADER;
   }

   private record BoundTarget(BlockPos pos, UUID subLevelId) {
      private BoundTarget(BlockPos pos, UUID subLevelId) {
         pos = pos.immutable();
         this.pos = pos;
         this.subLevelId = subLevelId;
      }
   }

   private record PendingBinding(StabilizerBindingHandler.BindingKind kind, BindingRef source, long expiresAt) {
   }
}

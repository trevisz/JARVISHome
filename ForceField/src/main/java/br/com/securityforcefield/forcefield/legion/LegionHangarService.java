package br.com.securityforcefield.forcefield.legion;

import br.com.securityforcefield.forcefield.ForceFieldMod;
import br.com.securityforcefield.forcefield.item.ItemLegionBracelet;
import br.com.securityforcefield.forcefield.model.LegionHangarData;
import br.com.securityforcefield.forcefield.network.ForceFieldNetwork;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.GameRegistry;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.common.util.ForgeDirection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Server-authoritative hangar controller. The client only sends the key press and plays spatialized MP3s. */
public final class LegionHangarService {
    public static final String[] SUIT_IDS = {
            "sind:ironlegiondrone", "sind:mark7", "sind:mark32", "sind:mark39", "sind:mark42",
            "sind:mark46", "sind:mark47", "sind:warmachine_mk2", "sind:warmachine_mk3", "sind:warmachine_mk4"
    };
    private static final int CALL_COOLDOWN = 20 * 12;
    private static final int MAX_ACTIVE_LEGIONS = 2;
    private static final int TARGET_SCAN_INTERVAL = 10;
    private static final int FULL_ROSTER_MASK = (1 << SUIT_IDS.length) - 1;
    private static final ConcurrentLinkedQueue<ToggleRequest> TOGGLES = new ConcurrentLinkedQueue<ToggleRequest>();
    private static final Set<String> TOGGLE_QUEUED = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private static final Map<String, Mission> MISSIONS = new HashMap<String, Mission>();
    private static final Map<String, AttackedTarget> OWNER_TARGETS = new HashMap<String, AttackedTarget>();
    private static final Map<Integer, Long> LAST_ORPHAN_SCAN = new HashMap<Integer, Long>();

    private LegionHangarService() { }

    public static void queueToggle(EntityPlayerMP player, boolean solo) {
        String queueKey = player == null ? "" : player.getUniqueID().toString() + (solo ? ":solo" : ":legion");
        if (player != null && TOGGLE_QUEUED.add(queueKey)) TOGGLES.add(new ToggleRequest(player, solo, queueKey));
    }

    public static void processQueuedToggles() {
        ToggleRequest request;
        while ((request = TOGGLES.poll()) != null) {
            TOGGLE_QUEUED.remove(request.queueKey);
            toggle(request.player, request.solo);
        }
    }

    private static void toggle(EntityPlayerMP player, boolean solo) {
        if (player.worldObj == null || player.isDead || !Loader.isModLoaded("fiskheroes")) return;
        ItemStack bracelet = braceletInInventory(player);
        if (bracelet == null) return;
        NBTTagCompound itemTag = bracelet.getTagCompound();
        String hangarId = itemTag == null ? "" : itemTag.getString(ItemLegionBracelet.HANGAR_TAG);
        if (hangarId.isEmpty()) {
            tell(player, "O bracelete ainda não está vinculado. Clique com ele no topo do piso para registrar o hangar.");
            return;
        }
        World world = player.worldObj;
        LegionHangarData data = LegionHangarData.get(world);
        LegionHangarData.Hangar hangar = data.get(hangarId);
        if (hangar == null || !hangar.ownerUuid.equalsIgnoreCase(player.getUniqueID().toString())) {
            tell(player, "Bracelete sem autorização para este hangar.");
            return;
        }
        if (hangar.dimension != world.provider.dimensionId) {
            tell(player, "Chamada indisponível: o hangar está em outra dimensão.");
            return;
        }
        String key = key(hangar);
        if (solo) {
            toggleSolo(world, data, hangar, player);
            return;
        }
        Mission mission = MISSIONS.get(key);
        if (mission != null) {
            if (mission.state != State.RETURNING) beginReturn(world, data, hangar, mission, player);
            else tell(player, "A Legião já está retornando ao hangar.");
            return;
        }
        if (hangar.active && !MISSIONS.containsKey(soloKey(hangar))) {
            recoverInterrupted(world, data, hangar);
            tell(player, "Protocolo reiniciado com segurança. Pressione a tecla novamente para chamar a Legião.");
            return;
        }
        long now = world.getTotalWorldTime();
        if (hangar.lastActionTick > 0L && now - hangar.lastActionTick < CALL_COOLDOWN) {
            tell(player, "Aguarde o resfriamento dos propulsores antes de chamar a Legião novamente.");
            return;
        }
        if (activeMissionCount() >= MAX_ACTIVE_LEGIONS) {
            tell(player, "O limite de duas unidades J.A.R.V.I.S. simultâneas já foi atingido no servidor.");
            return;
        }
        if (!Loader.isModLoaded("fiskheroes")) {
            tell(player, "Fisk's Superheroes não está carregado no servidor.");
            return;
        }
        if (!hasArrivalClearance(world, player)) {
            tell(player, "Chamada indisponível: não há nenhum ponto livre com 2 blocos de altura sobre um piso num raio de 8 blocos de você. Saia de túneis estreitos, água ou lava e tente novamente.");
            return;
        }
        int mask = FULL_ROSTER_MASK & ~hangar.activeMask;
        if (mask == 0) {
            tell(player, "Nenhuma armadura está disponível no hangar.");
            return;
        }
        call(world, data, hangar, player, mask);
    }

    private static void call(World world, LegionHangarData data, LegionHangarData.Hangar hangar,
                             EntityPlayerMP owner, int rosterMask) {
        Mission mission = new Mission(key(hangar), hangar, owner.getUniqueID().toString(), rosterMask, false);
        mission.heading = mission.targetHeading = yawHeading(owner.rotationYaw);
        List<EntityLiving> spawned = new ArrayList<EntityLiving>(Integer.bitCount(rosterMask));
        MISSIONS.put(mission.key, mission);
        try {
            for (int i = 0; i < SUIT_IDS.length; i++) {
                if ((rosterMask & (1 << i)) == 0) continue;
                double angle = mission.angles[i] + mission.heading;
                EntityLiving unit = IronLegionResponse.createHangarUnit(world, owner, SUIT_IDS[i], hangar.id, i,
                        owner.posX, owner.posY, owner.posZ);
                int bit = 1 << i;
                if (unit == null) throw new IllegalStateException("não foi possível inicializar " + SUIT_IDS[i]);
                // Out in the open the suit arrives from the sky; under a roof,
                // inside a building or underground it lands next to the owner.
                double[] spot = findArrivalSpot(world, unit, owner, angle, true);
                if (spot == null) {
                    unit.setDead();
                    throw new IllegalStateException("sem espaço livre ao seu redor para " + SUIT_IDS[i]);
                }
                unit.setLocationAndAngles(spot[0], spot[1], spot[2], unit.rotationYaw, 0.0F);
                if (spot[3] > 0.0D) mission.deployMask |= bit;
                mission.units.set(i, unit);
                boolean accepted = world.spawnEntityInWorld(unit);
                if (!accepted || unit.isDead || (mission.rosterMask & bit) == 0) {
                    unit.setDead();
                    throw new IllegalStateException("não foi possível inicializar " + SUIT_IDS[i]);
                }
                unit.getEntityData().setBoolean("jarvis_legion_unit", true);
                IronLegionResponse.takeOverNativeAI(unit);
                spawned.add(unit);
                mission.units.set(i, unit);
            }
        } catch (Exception error) {
            for (EntityLiving unit : spawned) unit.setDead();
            MISSIONS.remove(mission.key);
            restoreLoadedStands(world, data, hangar);
            tell(owner, "Não foi possível lançar a Legião: " + clean(error) + ". Nenhum traje foi consumido.");
            return;
        }
        hangar.lastActionTick = world.getTotalWorldTime();
        mission.startedAt = world.getTotalWorldTime();
        if (mission.deployMask == 0) mission.state = State.ESCORT;
        if ((mission.deployMask & (1 << mission.leaderIndex)) == 0) mission.arrivalSoundPlayed = true;
        int launchedMask = mission.rosterMask;
        data.setActiveMask(hangar, hangar.activeMask | launchedMask);
        data.setRestoreMask(hangar, hangar.restoreMask & ~launchedMask);
        data.setActive(hangar, true);
        clearStandMask(world, hangar, launchedMask);
        data.markDirty();
        ForceFieldNetwork.playLegionAudio(world, owner.posX, owner.posY + owner.getEyeHeight(), owner.posZ, 0);
        tell(owner, "Comando recebido. " + Integer.bitCount(launchedMask) + " unidades estão a caminho, Senhor.");
    }

    private static void toggleSolo(World world, LegionHangarData data, LegionHangarData.Hangar hangar,
                                   EntityPlayerMP owner) {
        String soloKey = soloKey(hangar);
        Mission soloMission = MISSIONS.get(soloKey);
        if (soloMission != null) {
            if (soloMission.state != State.RETURNING) beginReturn(world, data, hangar, soloMission, owner);
            else tell(owner, "A armadura solo já está retornando ao hangar.");
            return;
        }
        if (hangar.soloIndex >= 0) {
            recoverInterrupted(world, data, hangar);
            tell(owner, "Armadura solo recuperada com segurança. Pressione H novamente para chamá-la.");
            return;
        }
        if (!hasArrivalClearance(world, owner)) {
            tell(owner, "Chamada indisponível: não há nenhum ponto livre com 2 blocos de altura sobre um piso num raio de 8 blocos de você. Saia de túneis estreitos, água ou lava e tente novamente.");
            return;
        }
        if (activeMissionCount() >= MAX_ACTIVE_LEGIONS) {
            tell(owner, "O limite de duas unidades J.A.R.V.I.S. simultâneas já foi atingido no servidor.");
            return;
        }
        long now = world.getTotalWorldTime();
        if (hangar.lastActionTick > 0L && now - hangar.lastActionTick < CALL_COOLDOWN) {
            tell(owner, "Aguarde o resfriamento dos propulsores antes de chamar outra unidade.");
            return;
        }
        Mission legion = MISSIONS.get(key(hangar));
        int index = -1;
        EntityLiving detached = null;
        boolean detachedSlot = false;
        if (legion != null && legion.state != State.RETURNING) {
            int available = legion.rosterMask & ~legion.pilotedMask;
            List<Integer> choices = new ArrayList<Integer>();
            for (int i = 0; i < SUIT_IDS.length; i++) if ((available & (1 << i)) != 0) choices.add(i);
            if (choices.isEmpty()) { tell(owner, "Nenhuma armadura pode ser separada da Legião agora."); return; }
            index = choices.get(new Random().nextInt(choices.size()));
            detached = legion.units.get(index);
            detachedSlot = true;
            legion.rosterMask &= ~(1 << index);
            legion.units.set(index, null);
            hangar.activeMask &= ~(1 << index);
            if (detached != null) {
                detached.setAttackTarget(null);
                detached.getNavigator().clearPathEntity();
                IronLegionResponse.setFlying(detached, true);
            }
        } else {
            List<Integer> choices = new ArrayList<Integer>();
            int available = FULL_ROSTER_MASK & ~hangar.activeMask;
            for (int i = 0; i < SUIT_IDS.length; i++) if ((available & (1 << i)) != 0) choices.add(i);
            if (choices.isEmpty()) { tell(owner, "Todas as armaduras já estão fora do hangar."); return; }
            index = choices.get(new Random().nextInt(choices.size()));
        }
        Mission mission = new Mission(soloKey, hangar, owner.getUniqueID().toString(), 1 << index, true);
        mission.soloDockYaw = owner.rotationYaw;
        mission.heading = mission.targetHeading = yawHeading(owner.rotationYaw);
        mission.soloNeedsRedock = true;
        EntityLiving unit = detached;
        mission.units.set(index, unit);
        MISSIONS.put(soloKey, mission);
        try {
            if (unit == null) {
                unit = IronLegionResponse.createHangarUnit(world, owner, SUIT_IDS[index], hangar.id, index,
                        owner.posX, owner.posY, owner.posZ);
                if (unit == null) throw new IllegalStateException("armadura indisponível");
                // Arrive from the front: from the sky when it is open, otherwise
                // from the nearest free spot at the owner's level.
                double[] spot = findArrivalSpot(world, unit, owner, mission.heading, true);
                if (spot == null) throw new IllegalStateException("sem espaço livre ao seu redor");
                unit.setLocationAndAngles(spot[0], spot[1], spot[2], owner.rotationYaw, 0.0F);
                mission.units.set(index, unit);
                IronLegionResponse.setFlying(unit, spot[3] > 0.0D);
                if (!world.spawnEntityInWorld(unit) || unit.isDead || (mission.rosterMask & (1 << index)) == 0)
                    throw new IllegalStateException("armadura indisponível");
            }
        } catch (Exception error) {
            MISSIONS.remove(soloKey);
            if (unit != null && detached == null && !unit.isDead) unit.setDead();
            if (detachedSlot && legion != null) {
                legion.rosterMask |= 1 << index;
                legion.units.set(index, detached);
                hangar.activeMask |= 1 << index;
            }
            if (detached == null && unit != null && !unit.isDead) unit.setDead();
            tell(owner, "Não foi possível chamar a armadura: " + clean(error) + ".");
            return;
        }
        unit.getEntityData().setString("jarvis_hangar_role", "solo");
        IronLegionResponse.takeOverNativeAI(unit);
        mission.units.set(index, unit);
        mission.soloIndex = index;
        mission.startedAt = now;
        hangar.soloIndex = index;
        hangar.activeMask |= 1 << index;
        hangar.active = true;
        hangar.lastActionTick = now;
        data.addRestoreMask(hangar, 1 << index);
        clearStandMask(world, hangar, 1 << index);
        data.markDirty();
        ForceFieldNetwork.playLegionAudio(world, owner.posX, owner.posY + owner.getEyeHeight(), owner.posZ, 4);
        ForceFieldNetwork.playLegionAudio(world, unit.posX, unit.posY + unit.getEyeHeight(), unit.posZ, 5);
        tell(owner, "Unidade " + (index + 1) + " a caminho. A armadura pousará à sua frente.");
    }

    public static void tick(World world) {
        if (world == null || world.isRemote) return;
        LegionHangarData data = LegionHangarData.get(world);
        cleanupOrphanEntities(world, data);
        List<Mission> current = new ArrayList<Mission>(MISSIONS.values());
        for (Mission mission : current) {
            if (mission.hangar.dimension != world.provider.dimensionId) continue;
            EntityPlayerMP owner = findOnlineOwner(world, mission.ownerUuid);
            if (owner == null || owner.isDead) {
                resetMission(world, data, mission, false);
                continue;
            }
            if (mission.state == State.RETURNING) {
                tickReturn(world, data, mission, owner);
                continue;
            }
            long now = world.getTotalWorldTime();
            boolean ownerFlying = stableOwnerFlight(mission, ownerIsFlying(owner));
            updateHeading(mission, owner);
            boolean soloWaitingForEntry = mission.solo
                    && (mission.wasPilotedMask == 0 || mission.soloNeedsRedock || mission.soloDocked);
            if (!soloWaitingForEntry && now >= mission.nextTargetScan) {
                if (mission.target == null || targetFinishedOrChangedDimension(mission.target, world)) {
                    mission.target = selectTarget(world, owner);
                }
                mission.nextTargetScan = now + TARGET_SCAN_INTERVAL;
            }
            boolean refreshFollowPaths = now >= mission.nextFollowUpdate;
            boolean targetLoaded = mission.target != null && targetChunkLoaded(mission.target, world)
                    && world.getEntityByID(mission.target.getEntityId()) == mission.target;
            if (mission.target != null && targetChunkLoaded(mission.target, world) && !targetLoaded)
                mission.target = null;
            EntityLivingBase target = targetLoaded && validTarget(mission.target, world) ? mission.target : null;
            int activeTargetId = target == null ? -1 : target.getEntityId();
            if (mission.assignedTargetId != activeTargetId) {
                mission.assignedTargetId = activeTargetId;
                mission.attackMask = target == null ? 0 : chooseAttackers(mission, target);
            }
            boolean wantsGroupFlight = ownerFlying || owner.isInWater() || target != null
                    && target.posY > owner.posY + (mission.groupFlightMode ? 2.0D : 6.0D);
            boolean groupFlying = stableGroupFlight(mission, wantsGroupFlight);
            for (int i = 0; i < mission.units.size(); i++) {
                if ((mission.rosterMask & (1 << i)) == 0) continue;
                int unitBit = 1 << i;
                EntityLiving unit = mission.units.get(i);
                if (unit == null || unit.isDead || unit.worldObj != world) {
                    if (playerWearingRosterPiece(owner, mission.hangar.id, i)) {
                        mission.pilotedMask |= 1 << i;
                        mission.wasPilotedMask |= 1 << i;
                        mission.entryFreezeMask &= ~unitBit;
                        continue;
                    }
                    if ((mission.entryFreezeMask & unitBit) != 0 && now < mission.pilotAttachDeadline[i]) continue;
                    if ((mission.entryFreezeMask & unitBit) != 0) {
                        stripTaggedArmor(owner, mission.hangar.id, i);
                        mission.entryFreezeMask &= ~unitBit;
                        mission.pilotedMask &= ~unitBit;
                    }
                    if ((mission.pilotedMask & (1 << i)) != 0) {
                        int bit = 1 << i;
                        stripTaggedArmor(owner, mission.hangar.id, i);
                        mission.pilotedMask &= ~bit;
                        mission.wasPilotedMask &= ~bit;
                        mission.rosterMask &= ~bit;
                        data.addRestoreMask(mission.hangar, bit);
                        data.setActiveMask(mission.hangar, mission.hangar.activeMask & ~bit);
                        if (mission.hangar.soloIndex == i) data.setSoloIndex(mission.hangar, -1);
                        data.setActive(mission.hangar, mission.hangar.activeMask != 0);
                        restoreLoadedStands(world, data, mission.hangar);
                        tell(owner, "Peças de armadura removidas detectadas. Unidade apagada e reinicializada no expositor.");
                        if (mission.rosterMask == 0) MISSIONS.remove(mission.key);
                        continue;
                    }
                    if (mission.solo) {
                        resetMission(world, data, mission, true);
                        break;
                    }
                    if (now >= mission.respawnAt[i]) {
                        mission.respawnAt[i] = now + 40L;
                        respawnLostUnit(world, mission, owner, i);
                    }
                    continue;
                }
                if ((mission.entryFreezeMask & unitBit) != 0) {
                    if (playerWearingRosterPiece(owner, mission.hangar.id, i)) {
                        mission.pilotedMask |= unitBit;
                        mission.wasPilotedMask |= unitBit;
                        mission.entryFreezeMask &= ~unitBit;
                        continue;
                    }
                    if (now < mission.pilotAttachDeadline[i]) {
                        holdForPilotEntry(unit);
                        continue;
                    }
                    stripTaggedArmor(owner, mission.hangar.id, i);
                    mission.entryFreezeMask &= ~unitBit;
                    mission.pilotedMask &= ~unitBit;
                }
                if ((mission.pilotedMask & unitBit) != 0) {
                    if (playerWearingRosterPiece(owner, mission.hangar.id, i)) {
                        mission.wasPilotedMask |= unitBit;
                        continue;
                    }
                    if ((mission.wasPilotedMask & unitBit) != 0) mission.pilotedMask &= ~unitBit;
                }
                if (soloWaitingForEntry) {
                    moveSoloToEntry(unit, owner, mission, i, ownerFlying);
                    continue;
                } else if (mission.target != null && !targetLoaded) {
                    if (unit.getAttackTarget() != null) {
                        unit.setAttackTarget(null);
                        unit.getNavigator().clearPathEntity();
                    }
                    followOwner(world, unit, owner, mission, i, ownerFlying, now);
                } else if (target != null && (mission.deployMask & unitBit) == 0
                        && (mission.attackMask & unitBit) != 0) {
                    engageTarget(world, unit, target, mission, i, groupFlying, refreshFollowPaths, now);
                } else {
                    if (unit.getAttackTarget() != null) {
                        unit.setAttackTarget(null);
                        unit.getNavigator().clearPathEntity();
                    }
                    followOwner(world, unit, owner, mission, i, ownerFlying, now);
                }
                if (!mission.solo && i == mission.leaderIndex && !mission.arrivalSoundPlayed
                        && (mission.deployMask & unitBit) == 0) {
                    mission.arrivalSoundPlayed = true;
                    ForceFieldNetwork.playLegionAudio(world, unit.posX, unit.posY + unit.getEyeHeight(), unit.posZ, 1);
                }
            }
            if (!MISSIONS.containsKey(mission.key)) continue;
            if (refreshFollowPaths) mission.nextFollowUpdate = now + 10L;
            if (!mission.solo && mission.state == State.DEPLOYING && now - mission.startedAt > 20L * 25L)
                mission.deployMask = 0;
            if (!mission.solo && mission.state == State.DEPLOYING && (mission.deployMask & mission.rosterMask) == 0)
                mission.state = State.ESCORT;
        }
        Iterator<Map.Entry<String, AttackedTarget>> it = OWNER_TARGETS.entrySet().iterator();
        while (it.hasNext()) if (it.next().getValue().expiresAt < world.getTotalWorldTime()) it.remove();
    }

    private static void beginReturn(World world, LegionHangarData data, LegionHangarData.Hangar hangar,
                                    Mission mission, EntityPlayerMP owner) {
        if (hasPilotInRoster(owner, hangar.id, mission.rosterMask)) {
            tell(owner, "Saia do controle da armadura antes de recolher esta unidade.");
            return;
        }
        mission.state = State.RETURNING;
        mission.returnStartedAt = world.getTotalWorldTime();
        mission.returnReachedMask = 0;
        for (int i = 0; i < mission.units.size(); i++) {
            EntityLiving unit = mission.units.get(i);
            if (unit == null || unit.isDead) {
                mission.returnReachedMask |= 1 << i;
                continue;
            }
            double dx = unit.posX - owner.posX, dz = unit.posZ - owner.posZ;
            double angle = dx * dx + dz * dz > 0.25D
                    ? Math.atan2(dz, dx) : mission.angles[i];
            mission.departureAngles[i] = angle + (i - (mission.units.size() - 1) * 0.5D) * 0.12D;
            unit.setAttackTarget(null);
            unit.getNavigator().clearPathEntity();
            // Return movement is scripted; keep the native follow task from
            // competing with the upward departure path.
            IronLegionResponse.setFlying(unit, true);
            unit.noClip = true;
        }
        data.addRestoreMask(hangar, mission.rosterMask);
        EntityLiving speaker = nearestAlive(mission, owner);
        if (!mission.solo)
            ForceFieldNetwork.playLegionAudio(world, owner.posX, owner.posY + owner.getEyeHeight(), owner.posZ, 2);
        tell(owner, mission.solo ? "Recolhendo a unidade solo." : "Dispensando a Legião. Unidades retornando ao hangar.");
        if (!mission.solo && speaker != null) {
            mission.returnSpeakerIndex = mission.units.indexOf(speaker);
            mission.returnVoiceAt = world.getTotalWorldTime() + 18L;
        }
        hangar.lastActionTick = world.getTotalWorldTime();
        data.markDirty();
    }

    private static void tickReturn(World world, LegionHangarData data, Mission mission, EntityPlayerMP owner) {
        long now = world.getTotalWorldTime();
        if (!mission.returnVoicePlayed && now >= mission.returnVoiceAt) {
            EntityLiving speaker = mission.returnSpeakerIndex >= 0 && mission.returnSpeakerIndex < mission.units.size()
                    ? mission.units.get(mission.returnSpeakerIndex) : null;
            if (!mission.solo && speaker != null && !speaker.isDead) {
                ForceFieldNetwork.playLegionAudio(world, speaker.posX, speaker.posY + speaker.getEyeHeight(), speaker.posZ, 3);
                mission.returnVoicePlayed = true;
            } else mission.returnVoicePlayed = true;
        }
        for (int i = 0; i < mission.units.size(); i++) {
            if ((mission.rosterMask & (1 << i)) == 0) continue;
            EntityLiving unit = mission.units.get(i);
            if (unit == null || unit.isDead) {
                mission.returnReachedMask |= 1 << i;
                continue;
            }
            unit.setAttackTarget(null);
            unit.getNavigator().clearPathEntity();
            unit.noClip = true;
            IronLegionResponse.setFlying(unit, true);
            unit.motionX = unit.motionY = unit.motionZ = 0.0D;
            long elapsed = now - mission.returnStartedAt;
            double horizontalStep = Math.min(0.78D, 0.09D + elapsed * 0.014D);
            double verticalStep = Math.min(0.86D, 0.06D + elapsed * 0.014D);
            double angle = mission.departureAngles[i];
            faceOwner(unit, owner);
            unit.moveEntity(Math.cos(angle) * horizontalStep, verticalStep, Math.sin(angle) * horizontalStep);
            unit.motionX = unit.motionY = unit.motionZ = 0.0D;
            if (elapsed >= 90L || unit.posY >= 245.0D) {
                unit.setDead();
                mission.returnReachedMask |= 1 << i;
            }
        }
        int returnMask = mission.rosterMask;
        if ((mission.returnReachedMask & returnMask) == returnMask || now - mission.returnStartedAt >= 20L * 8L)
            resetMission(world, data, mission, true);
    }

    private static void resetMission(World world, LegionHangarData data, Mission mission, boolean notify) {
        for (EntityLiving unit : mission.units) if (unit != null && !unit.isDead) unit.setDead();
        data.addRestoreMask(mission.hangar, mission.rosterMask);
        data.setActiveMask(mission.hangar, mission.hangar.activeMask & ~mission.rosterMask);
        if (mission.solo && mission.hangar.soloIndex == mission.soloIndex)
            data.setSoloIndex(mission.hangar, -1);
        data.setActive(mission.hangar, mission.hangar.activeMask != 0);
        restoreLoadedStands(world, data, mission.hangar);
        mission.hangar.lastActionTick = world.getTotalWorldTime();
        data.markDirty();
        MISSIONS.remove(mission.key);
        if (notify) {
            EntityPlayerMP owner = findOnlineOwner(world, mission.ownerUuid);
            if (owner != null) tell(owner, mission.solo ? "Armadura solo recolhida e pronta no expositor."
                    : "Legião recolhida. Armaduras disponíveis no hangar.");
        }
    }

    private static void recoverInterrupted(World world, LegionHangarData data, LegionHangarData.Hangar hangar) {
        removeTaggedUnits(world, hangar.id);
        clearTaggedArmorForHangar(world, hangar.id);
        int occupiedMask = hangar.activeMask;
        data.addRestoreMask(hangar, occupiedMask);
        for (Mission mission : new ArrayList<Mission>(MISSIONS.values()))
            if (mission.hangar.id.equals(hangar.id)) MISSIONS.remove(mission.key);
        data.setActive(hangar, false);
        data.setActiveMask(hangar, 0);
        data.setSoloIndex(hangar, -1);
        restoreLoadedStands(world, data, hangar);
    }

    public static void onChunkLoad(World world, int chunkX, int chunkZ) {
        if (world == null || world.isRemote || !Loader.isModLoaded("fiskheroes")) return;
        LegionHangarData data = LegionHangarData.get(world);
        for (LegionHangarData.Hangar hangar : data.all()) {
            if (hangar.dimension != world.provider.dimensionId) continue;
            boolean intersects = false;
            for (int i = 0; i < SUIT_IDS.length; i++) {
                if ((hangar.standX(i) >> 4) == chunkX && (hangar.standZ(i) >> 4) == chunkZ) { intersects = true; break; }
            }
            if (!intersects) continue;
            if (hangar.active && !hasMission(hangar)) {
                recoverInterrupted(world, data, hangar);
                restoreLoadedStands(world, data, hangar, chunkX, chunkZ);
            } else {
                restoreLoadedStands(world, data, hangar, chunkX, chunkZ);
                ensureAvailableStands(world, hangar, chunkX, chunkZ);
            }
        }
    }

    public static void onPlayerLogout(EntityPlayer player) {
        if (player == null || player.worldObj == null || player.worldObj.isRemote) return;
        World world = player.worldObj;
        LegionHangarData data = LegionHangarData.get(world);
        for (LegionHangarData.Hangar hangar : data.all()) {
            if (!hangar.ownerUuid.equalsIgnoreCase(player.getUniqueID().toString())) continue;
            stripTaggedArmor(player, hangar.id);
            for (Mission mission : new ArrayList<Mission>(MISSIONS.values()))
                if (mission.hangar.id.equals(hangar.id)) resetMission(world, data, mission, false);
        }
    }

    public static void onWorldUnload(World world) {
        if (world == null || world.isRemote) return;
        LAST_ORPHAN_SCAN.remove(world.provider.dimensionId);
        LegionHangarData data = LegionHangarData.get(world);
        for (Mission mission : new ArrayList<Mission>(MISSIONS.values())) {
            if (mission.hangar.dimension != world.provider.dimensionId) continue;
            for (EntityLiving unit : mission.units) if (unit != null && !unit.isDead) unit.setDead();
            data.addRestoreMask(mission.hangar, mission.rosterMask);
            data.setActiveMask(mission.hangar, mission.hangar.activeMask & ~mission.rosterMask);
            if (mission.solo && mission.hangar.soloIndex == mission.soloIndex)
                data.setSoloIndex(mission.hangar, -1);
            MISSIONS.remove(mission.key);
        }
        for (LegionHangarData.Hangar hangar : data.all()) {
            if (hangar.dimension != world.provider.dimensionId) continue;
            clearTaggedArmorForHangar(world, hangar.id);
            data.setActive(hangar, hangar.activeMask != 0);
            restoreLoadedStands(world, data, hangar);
        }
    }

    public static void onEntityJoin(net.minecraftforge.event.entity.EntityJoinWorldEvent event) {
        if (event == null || event.world == null || event.world.isRemote) return;
        if (event.entity instanceof net.minecraft.entity.item.EntityItem) {
            ItemStack dropped = ((net.minecraft.entity.item.EntityItem) event.entity).getEntityItem();
            NBTTagCompound droppedTag = dropped == null ? null : dropped.getTagCompound();
            if (droppedTag != null && droppedTag.hasKey("jarvis_hangar_id")) event.entity.setDead();
            return;
        }
        if (!Loader.isModLoaded("fiskheroes") || !(event.entity instanceof EntityLiving)) return;
        EntityLiving unit = (EntityLiving) event.entity;
        int rosterIndex = -1;
        String hangarId = "", ownerUuid = "";
        int taggedPieces = 0;
        boolean conflictingTags = false;
        for (int slot = 1; slot <= 4; slot++) {
            ItemStack piece = unit.getEquipmentInSlot(slot);
            NBTTagCompound tag = piece == null ? null : piece.getTagCompound();
            if (tag == null || !tag.hasKey("jarvis_hangar_id")) continue;
            String pieceHangar = tag.getString("jarvis_hangar_id");
            String pieceOwner = tag.getString("jarvis_owner_uuid");
            int pieceIndex = tag.getInteger("jarvis_unit_index");
            if (hangarId.isEmpty()) {
                hangarId = pieceHangar;
                ownerUuid = pieceOwner;
                rosterIndex = pieceIndex;
            } else if (!hangarId.equals(pieceHangar) || !ownerUuid.equalsIgnoreCase(pieceOwner)
                    || rosterIndex != pieceIndex) conflictingTags = true;
            taggedPieces++;
        }
        if (hangarId.isEmpty()) return;
        LegionHangarData data = LegionHangarData.get(event.world);
        LegionHangarData.Hangar hangar = data.get(hangarId);
        if (hangar == null || !hangar.ownerUuid.equalsIgnoreCase(ownerUuid)
                || rosterIndex < 0 || rosterIndex >= SUIT_IDS.length) { unit.setDead(); return; }
        if (conflictingTags || taggedPieces != 4) {
            resetDamagedSuit(event.world, hangar, rosterIndex, unit);
            return;
        }
        Mission mission = MISSIONS.get(key(hangar));
        if (mission == null || (mission.rosterMask & (1 << rosterIndex)) == 0) mission = MISSIONS.get(soloKey(hangar));
        if (mission == null || (mission.rosterMask & (1 << rosterIndex)) == 0) { unit.setDead(); return; }
        unit.getEntityData().setBoolean("jarvis_legion_unit", true);
        unit.getEntityData().setString("jarvis_hangar_id", hangarId);
        unit.getEntityData().setString("jarvis_hangar_owner", ownerUuid);
        unit.getEntityData().setInteger("jarvis_hangar_index", rosterIndex);
        unit.getEntityData().setString("jarvis_hangar_role", mission.solo ? "solo" : "legion");
        IronLegionResponse.preventArmorDrops(unit);
        unit.noClip = false;
        mission.units.set(rosterIndex, unit);
        IronLegionResponse.takeOverNativeAI(unit);
        mission.pilotedMask &= ~(1 << rosterIndex);
        if ((mission.wasPilotedMask & (1 << rosterIndex)) != 0) {
            EntityPlayerMP owner = findOnlineOwner(event.world, ownerUuid);
            if (owner != null) stripTaggedArmor(owner, hangarId, rosterIndex);
            boolean soloRedock = mission.solo && owner != null;
            if (soloRedock) {
                mission.soloDocked = false;
                mission.soloNeedsRedock = true;
                mission.soloApproachYSet = false;
                mission.soloDockYaw = owner.rotationYaw;
                mission.state = State.DEPLOYING;
            }
            IronLegionResponse.setFlying(unit, soloRedock);
            unit.setAttackTarget(null);
            tell(owner, "Armadura " + (rosterIndex + 1) + " retornou ao controle do J.A.R.V.I.S.");
        }
    }

    private static void resetDamagedSuit(World world, LegionHangarData.Hangar hangar, int index, EntityLiving unit) {
        if (unit != null && !unit.isDead) unit.setDead();
        int bit = 1 << index;
        LegionHangarData data = LegionHangarData.get(world);
        EntityPlayerMP owner = findOnlineOwner(world, hangar.ownerUuid);
        if (owner != null) stripTaggedArmor(owner, hangar.id, index);
        data.addRestoreMask(hangar, bit);
        data.setActiveMask(hangar, hangar.activeMask & ~bit);
        if (hangar.soloIndex == index) data.setSoloIndex(hangar, -1);
        data.setActive(hangar, hangar.activeMask != 0);
        removeMissionUnits(hangar, bit);
        restoreLoadedStands(world, data, hangar);
        tell(owner, "Peças incompletas detectadas. Unidade reinicializada no hangar sem drops.");
    }

    public static boolean onEntityInteract(EntityPlayer player, Entity target) {
        if (player == null || player.worldObj == null || player.worldObj.isRemote || target == null
                || !target.getEntityData().getBoolean("jarvis_legion_unit")) return false;
        String hangarId = target.getEntityData().getString("jarvis_hangar_id");
        String ownerUuid = target.getEntityData().getString("jarvis_hangar_owner");
        int index = target.getEntityData().getInteger("jarvis_hangar_index");
        if (!player.getUniqueID().toString().equalsIgnoreCase(ownerUuid)) {
            tell(player, "Acesso negado. Esta armadura está vinculada ao proprietário do hangar.");
            tell(findOnlineOwner(player.worldObj, ownerUuid), "Tentativa de pilotagem não autorizada detectada na armadura "
                    + (index + 1) + ".");
            return true;
        }
        LegionHangarData.Hangar hangar = LegionHangarData.get(player.worldObj).get(hangarId);
        if (hangar == null || index < 0 || index >= SUIT_IDS.length) return true;
        Mission mission = MISSIONS.get(key(hangar));
        if (mission == null || (mission.rosterMask & (1 << index)) == 0) mission = MISSIONS.get(soloKey(hangar));
        if (mission == null || mission.state == State.RETURNING) return true;
        int bit = 1 << index;
        mission.entryFreezeMask |= bit;
        mission.pilotedMask |= bit;
        mission.pilotAttachDeadline[index] = player.worldObj.getTotalWorldTime() + 100L;
        if (mission.solo) {
            mission.soloDocked = true;
            mission.soloNeedsRedock = false;
            mission.state = State.ESCORT;
            mission.soloDockX = target.posX;
            mission.soloDockY = target.posY;
            mission.soloDockZ = target.posZ;
            mission.soloDockYaw = target.rotationYaw;
        }
        if (target instanceof EntityLiving) holdForPilotEntry((EntityLiving) target);
        return false;
    }

    public static void onPilotDeath(EntityPlayer player) {
        if (player == null || player.worldObj == null || player.worldObj.isRemote) return;
        for (LegionHangarData.Hangar hangar : LegionHangarData.get(player.worldObj).all()) {
            int tagged = stripTaggedArmor(player, hangar.id);
            if (tagged == 0) continue;
            LegionHangarData data = LegionHangarData.get(player.worldObj);
            data.addRestoreMask(hangar, tagged);
            data.setActiveMask(hangar, hangar.activeMask & ~tagged);
            if (hangar.soloIndex >= 0 && (tagged & (1 << hangar.soloIndex)) != 0) data.setSoloIndex(hangar, -1);
            data.setActive(hangar, hangar.activeMask != 0);
            removeMissionUnits(hangar, tagged);
            restoreLoadedStands(player.worldObj, data, hangar);
            tell(player, "Armadura danificada reinicializada no hangar. Nenhuma peça foi perdida.");
        }
    }

    public static void onOwnerAttack(EntityPlayer attacker, EntityLivingBase target) {
        if (attacker == null || target == null || attacker.worldObj == null || target == attacker
                || target instanceof EntityPlayer || target.getEntityData().getBoolean("jarvis_legion_unit")) return;
        OWNER_TARGETS.put(attacker.getUniqueID().toString(),
                new AttackedTarget(target, attacker.worldObj.getTotalWorldTime() + 20L * 60L));
    }

    public static boolean handleStandInteraction(World world, EntityPlayer player, ItemStack bracelet,
                                                 int clickedX, int clickedY, int clickedZ) {
        if (world == null || world.isRemote || player == null || bracelet == null) return false;
        LegionHangarData data = LegionHangarData.get(world);
        for (LegionHangarData.Hangar hangar : new ArrayList<LegionHangarData.Hangar>(data.all())) {
            if (hangar.dimension != world.provider.dimensionId) continue;
            int index = standIndex(hangar, clickedX, clickedY, clickedZ);
            if (index < 0 || !isFiskStand(world.getBlock(clickedX, clickedY, clickedZ))) continue;
            if (!hangar.ownerUuid.equalsIgnoreCase(player.getUniqueID().toString())) {
                tell(player, "Acesso negado. Este hangar pertence a outro usuário.");
                return true;
            }
            if (hangar.active || hangar.activeMask != 0 || hangar.soloIndex >= 0 || hasMission(hangar)
                    || anyPilotWearingHangar(world, hangar.id)) {
                tell(player, "Hangar protegido. Recolha a Legião e saia de qualquer armadura antes de removê-lo.");
                return true;
            }
            if (!allStandChunksLoaded(world, hangar)) {
                tell(player, "Aproxime-se do hangar para carregar todos os expositores antes de removê-lo.");
                return true;
            }
            removeTaggedUnits(world, hangar.id);
            for (int i = 0; i < SUIT_IDS.length; i++) clearStandInventory(world, hangar.standX(i), hangar.y, hangar.standZ(i));
            removeHangarStands(world, hangar);
            data.remove(hangar);
            NBTTagCompound tag = bracelet.getTagCompound();
            if (tag != null && hangar.id.equals(tag.getString(ItemLegionBracelet.HANGAR_TAG)))
                tag.setString(ItemLegionBracelet.HANGAR_TAG, "");
            tell(player, "Hangar removido. O bracelete está pronto para registrar um novo local.");
            return true;
        }
        return false;
    }

    public static boolean protectStandBreak(World world, int x, int y, int z, EntityPlayer player) {
        if (world == null || world.isRemote) return false;
        for (LegionHangarData.Hangar hangar : LegionHangarData.get(world).all()) {
            if (hangar.dimension == world.provider.dimensionId && standIndex(hangar, x, y, z) >= 0
                    && isFiskStand(world.getBlock(x, y, z))) {
                tell(player, "Expositor protegido. Use o bracelete J.A.R.V.I.S. para remover o hangar sem perder itens.");
                return true;
            }
        }
        return false;
    }

    public static boolean protectStandInteraction(World world, int x, int y, int z, EntityPlayer player) {
        if (world == null || world.isRemote || player == null) return false;
        for (LegionHangarData.Hangar hangar : LegionHangarData.get(world).all()) {
            if (hangar.dimension != world.provider.dimensionId || standIndex(hangar, x, y, z) < 0
                    || !isFiskStand(world.getBlock(x, y, z))) continue;
            boolean owner = hangar.ownerUuid.equalsIgnoreCase(player.getUniqueID().toString());
            if (owner) return false;
            if (!owner) tell(findOnlineOwner(world, hangar.ownerUuid), "Tentativa de acesso não autorizada ao hangar por "
                    + player.getCommandSenderName() + ".");
            tell(player, "Acesso negado. Este hangar pertence a outro usuário.");
            return true;
        }
        return false;
    }

    public static boolean protectStandFromExplosion(World world, int x, int y, int z) {
        if (world == null || world.isRemote) return false;
        for (LegionHangarData.Hangar hangar : LegionHangarData.get(world).all())
            if (hangar.dimension == world.provider.dimensionId && standIndex(hangar, x, y, z) >= 0
                    && isFiskStand(world.getBlock(x, y, z))) return true;
        return false;
    }

    private static int standIndex(LegionHangarData.Hangar hangar, int x, int y, int z) {
        if (y != hangar.y) return -1;
        for (int i = 0; i < SUIT_IDS.length; i++)
            if (hangar.standX(i) == x && hangar.standZ(i) == z) return i;
        return -1;
    }

    public static boolean isFriendlyFire(LivingHurtEvent event) {
        if (event == null || event.entityLiving == null || event.source == null) return false;
        Entity target = event.entityLiving;
        DamageSource source = event.source;
        Entity direct = source.getSourceOfDamage();
        Entity attacker = source.getEntity();
        // Hangar suits never hurt players: a repulsor blast or punch that
        // misses the mob and hits the owner (or a friend) is cancelled.
        if (target instanceof EntityPlayer)
            return isHangarUnit(direct) || isHangarUnit(attacker);
        if (!target.getEntityData().getBoolean("jarvis_legion_unit")) return false;
        String targetHangar = target.getEntityData().getString("jarvis_hangar_id");
        return !targetHangar.isEmpty() && (sameHangar(targetHangar, direct) || sameHangar(targetHangar, attacker));
    }

    private static boolean isHangarUnit(Entity entity) {
        return entity != null && entity.getEntityData().getBoolean("jarvis_legion_unit")
                && !entity.getEntityData().getString("jarvis_hangar_id").isEmpty();
    }

    /**
     * Fisk's own retaliation task is removed (see IronLegionResponse.takeOverNativeAI),
     * so a mob that hurts a hangar suit becomes the mission's commanded target.
     */
    public static void onUnitHurt(LivingHurtEvent event) {
        if (event == null || event.entityLiving == null || event.source == null
                || event.entityLiving.worldObj == null || event.entityLiving.worldObj.isRemote) return;
        Entity unit = event.entityLiving;
        if (!isHangarUnit(unit)) return;
        Entity attacker = event.source.getEntity();
        if (!(attacker instanceof EntityLivingBase) || attacker instanceof EntityPlayer
                || attacker.getEntityData().getBoolean("jarvis_legion_unit")) return;
        String ownerUuid = unit.getEntityData().getString("jarvis_hangar_owner");
        if (ownerUuid.isEmpty() || OWNER_TARGETS.containsKey(ownerUuid)) return;
        OWNER_TARGETS.put(ownerUuid, new AttackedTarget((EntityLivingBase) attacker,
                unit.worldObj.getTotalWorldTime() + 20L * 30L));
    }

    private static boolean sameHangar(String hangarId, Entity entity) {
        return entity != null && entity.getEntityData().getBoolean("jarvis_legion_unit")
                && hangarId.equals(entity.getEntityData().getString("jarvis_hangar_id"));
    }

    public static boolean configureStand(World world, int x, int y, int z, String heroId, String hangarId,
                                         int index, String ownerUuid) {
        if (world == null || world.isRemote || !isFiskStand(world.getBlock(x, y, z))) return false;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (!(tile instanceof IInventory)) return false;
        IInventory inventory = (IInventory) tile;
        try {
            Item[] armor = IronLegionResponse.armorItems();
            if (armor.length < 4 || inventory.getSizeInventory() < 4) return false;
            for (int slot = 0; slot < 4; slot++) {
                ItemStack piece = new ItemStack(armor[slot], 1, 0);
                NBTTagCompound tag = new NBTTagCompound();
                tag.setString("HeroType", heroId);
                tag.setString("jarvis_hangar_id", hangarId);
                tag.setInteger("jarvis_unit_index", index);
                tag.setString("jarvis_owner_uuid", ownerUuid);
                piece.setTagCompound(tag);
                inventory.setInventorySlotContents(slot, piece);
            }
            inventory.markDirty();
            world.markBlockForUpdate(x, y, z);
            return true;
        } catch (Exception ignored) { return false; }
    }

    public static void clearStandInventory(World world, int x, int y, int z) {
        TileEntity tile = world.getTileEntity(x, y, z);
        if (!(tile instanceof IInventory)) return;
        IInventory inventory = (IInventory) tile;
        for (int slot = 0; slot < inventory.getSizeInventory(); slot++) inventory.setInventorySlotContents(slot, null);
        inventory.markDirty();
        world.markBlockForUpdate(x, y, z);
    }

    private static void restoreLoadedStands(World world, LegionHangarData data, LegionHangarData.Hangar hangar) {
        restoreLoadedStands(world, data, hangar, Integer.MIN_VALUE, Integer.MIN_VALUE);
    }

    private static void restoreLoadedStands(World world, LegionHangarData data, LegionHangarData.Hangar hangar,
                                            int onlyChunkX, int onlyChunkZ) {
        if (!Loader.isModLoaded("fiskheroes")) return;
        Block stand = fiskStandBlock();
        if (stand == null) return;
        int pendingWhileAway = hangar.restoreMask & hangar.activeMask;
        int pendingMask = hangar.restoreMask & ~hangar.activeMask;
        for (int i = 0; i < SUIT_IDS.length; i++) {
            if ((pendingMask & (1 << i)) == 0) continue;
            int x = hangar.standX(i), z = hangar.standZ(i);
            if (onlyChunkX != Integer.MIN_VALUE && ((x >> 4) != onlyChunkX || (z >> 4) != onlyChunkZ)) continue;
            if (!isChunkLoaded(world, x, z)) continue;
            if (world.isAirBlock(x, hangar.y, z)
                    && world.isSideSolid(x, hangar.y - 1, z, ForgeDirection.UP, true))
                world.setBlock(x, hangar.y, z, stand, 0, 3);
            if (isFiskStand(world.getBlock(x, hangar.y, z))
                    && configureStand(world, x, hangar.y, z, SUIT_IDS[i], hangar.id, i, hangar.ownerUuid))
                pendingMask &= ~(1 << i);
        }
        data.setRestoreMask(hangar, pendingMask | pendingWhileAway);
    }

    private static void clearStandMask(World world, LegionHangarData.Hangar hangar, int mask) {
        for (int i = 0; i < SUIT_IDS.length; i++) {
            if ((mask & (1 << i)) == 0) continue;
            int x = hangar.standX(i), z = hangar.standZ(i);
            if (isChunkLoaded(world, x, z) && isFiskStand(world.getBlock(x, hangar.y, z)))
                clearStandInventory(world, x, hangar.y, z);
        }
    }

    private static void removeHangarStands(World world, LegionHangarData.Hangar hangar) {
        for (int i = 0; i < SUIT_IDS.length; i++) {
            int x = hangar.standX(i), z = hangar.standZ(i);
            if (!isChunkLoaded(world, x, z)) continue;
            if (isFiskStand(world.getBlock(x, hangar.y, z))) {
                clearStandInventory(world, x, hangar.y, z);
                world.setBlockToAir(x, hangar.y, z);
            }
        }
    }

    private static void removeHangarStands(World world, LegionHangarData.Hangar hangar, int chunkX, int chunkZ) {
        for (int i = 0; i < SUIT_IDS.length; i++) {
            int x = hangar.standX(i), z = hangar.standZ(i);
            if ((x >> 4) != chunkX || (z >> 4) != chunkZ) continue;
            if (isFiskStand(world.getBlock(x, hangar.y, z))) {
                clearStandInventory(world, x, hangar.y, z);
                world.setBlockToAir(x, hangar.y, z);
            }
        }
    }

    private static void ensureAvailableStands(World world, LegionHangarData.Hangar hangar, int chunkX, int chunkZ) {
        Block stand = fiskStandBlock();
        if (stand == null) return;
        int availableMask = FULL_ROSTER_MASK & ~hangar.activeMask;
        for (int i = 0; i < SUIT_IDS.length; i++) {
            if ((availableMask & (1 << i)) == 0) continue;
            int x = hangar.standX(i), z = hangar.standZ(i);
            if ((x >> 4) != chunkX || (z >> 4) != chunkZ || !isChunkLoaded(world, x, z)) continue;
            boolean createdStand = false;
            if (world.isAirBlock(x, hangar.y, z)
                    && world.isSideSolid(x, hangar.y - 1, z, ForgeDirection.UP, true)) {
                world.setBlock(x, hangar.y, z, stand, 0, 3);
                createdStand = true;
            }
            if (createdStand && isFiskStand(world.getBlock(x, hangar.y, z)))
                configureStand(world, x, hangar.y, z, SUIT_IDS[i], hangar.id, i, hangar.ownerUuid);
        }
    }

    private static boolean isFiskStand(Block block) { return block != null && block == fiskStandBlock(); }

    private static Block fiskStandBlock() {
        Block stand = GameRegistry.findBlock("fiskheroes", "display_hologram");
        return stand == null ? GameRegistry.findBlock("fiskheroes", "display_stand") : stand;
    }

    private static void respawnLostUnit(World world, Mission mission, EntityPlayerMP owner, int index) {
        try {
            EntityLiving unit = IronLegionResponse.createHangarUnit(world, owner, SUIT_IDS[index], mission.hangar.id, index,
                    owner.posX, owner.posY, owner.posZ);
            if (unit == null) return;
            double[] spot = findArrivalSpot(world, unit, owner, mission.angles[index] + mission.heading, false);
            if (spot == null) { unit.setDead(); return; }
            unit.setLocationAndAngles(spot[0], spot[1], spot[2], unit.rotationYaw, 0.0F);
            if (world.spawnEntityInWorld(unit)) {
                IronLegionResponse.takeOverNativeAI(unit);
                IronLegionResponse.setFlying(unit, false);
                mission.units.set(index, unit);
                mission.deployMask &= ~(1 << index);
                tell(owner, "Unidade " + (index + 1) + " reinicializada; protocolo de proteção mantido.");
            } else unit.setDead();
        } catch (Exception ignored) { }
    }

    /**
     * Finds where a suit can appear near the owner without being inside blocks.
     * Returns {x, y, z, airborne}. With allowSky, a point high above the owner's
     * surroundings that sees the sky is preferred so the suit flies in; otherwise
     * (or under a roof, indoors, underground) a free floor spot at the owner's
     * level is used. Never loads chunks.
     */
    private static double[] findArrivalSpot(World world, EntityLiving unit, EntityPlayerMP owner,
                                            double angle, boolean allowSky) {
        // The owner must also be under open sky, or the suit would descend onto
        // the roof of the building the owner is in.
        if (allowSky && world.canBlockSeeTheSky((int) Math.floor(owner.posX),
                (int) Math.floor(owner.posY + owner.height), (int) Math.floor(owner.posZ))) {
            double[] radii = {16.0D, 12.0D, 8.0D};
            for (double radius : radii) {
                for (int attempt = 0; attempt < 8; attempt++) {
                    double a = angle + (attempt % 2 == 0 ? 1 : -1) * ((attempt + 1) / 2) * (Math.PI / 6.0D);
                    double x = Math.floor(owner.posX + Math.cos(a) * radius) + 0.5D;
                    double z = Math.floor(owner.posZ + Math.sin(a) * radius) + 0.5D;
                    double y = Math.min(245.0D, Math.floor(owner.posY) + 9.0D);
                    int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
                    if (!isChunkLoaded(world, bx, bz)) continue;
                    if (!world.canBlockSeeTheSky(bx, (int) Math.floor(y), bz)) continue;
                    if (worldPositionClear(unit, world, x, y, z)) return new double[] {x, y, z, 1.0D};
                }
            }
        }
        double[] radii = {3.0D, 4.5D, 6.0D, 2.0D, 8.0D};
        for (double radius : radii) {
            for (int attempt = 0; attempt < 12; attempt++) {
                double a = angle + (attempt % 2 == 0 ? 1 : -1) * ((attempt + 1) / 2) * (Math.PI / 6.0D);
                double x = Math.floor(owner.posX + Math.cos(a) * radius) + 0.5D;
                double z = Math.floor(owner.posZ + Math.sin(a) * radius) + 0.5D;
                int groundY = findGroundY(world, x, owner.posY, z);
                if (groundY < 0 || Math.abs(groundY - owner.posY) > 4.0D) continue;
                if (worldPositionClear(unit, world, x, groundY, z)) return new double[] {x, groundY, z, 0.0D};
            }
        }
        return null;
    }

    /** Wolf-style recovery: puts a stuck or buried suit back on a free spot near the owner. */
    private static boolean rescueUnit(World world, EntityLiving unit, EntityPlayerMP owner, Mission mission,
                                      int index, boolean airborne) {
        double angle = mission.angles[index] + mission.heading;
        double[] spot = null;
        if (airborne) {
            // Owner in the air: place the suit beside them at flight height.
            double[] radii = {mission.radii[index], 5.0D, 3.0D};
            for (double radius : radii) {
                double x = owner.posX + Math.cos(angle) * radius;
                double y = Math.min(245.0D, owner.posY + mission.heights[index]);
                double z = owner.posZ + Math.sin(angle) * radius;
                if (worldPositionClear(unit, world, x, y, z)) { spot = new double[] {x, y, z, 1.0D}; break; }
            }
        }
        if (spot == null) spot = findArrivalSpot(world, unit, owner, angle, false);
        if (spot == null) return false;
        unit.getNavigator().clearPathEntity();
        unit.setLocationAndAngles(spot[0], spot[1], spot[2], unit.rotationYaw, 0.0F);
        unit.motionX = unit.motionY = unit.motionZ = 0.0D;
        unit.fallDistance = 0.0F;
        IronLegionResponse.setFlying(unit, spot[3] > 0.0D);
        mission.followGoalSet[index] = false;
        mission.stuckTicks[index] = 0;
        mission.approachYSet[index] = false;
        mission.flightAltitude[index] = 0.0D;
        return true;
    }

    private static EntityLivingBase selectTarget(World world, EntityPlayerMP owner) {
        AttackedTarget commanded = OWNER_TARGETS.get(owner.getUniqueID().toString());
        if (commanded != null && commanded.entity != null && !commanded.entity.isDead
                && commanded.entity.worldObj == world && commanded.entity.isEntityAlive())
            return commanded.entity;
        AxisAlignedBB area = owner.boundingBox.expand(24.0D, 16.0D, 24.0D);
        List<?> nearby = world.getEntitiesWithinAABB(EntityLivingBase.class, area);
        EntityLivingBase nearest = null;
        double distance = Double.MAX_VALUE;
        for (Object object : nearby) {
            if (!(object instanceof EntityLivingBase)) continue;
            EntityLivingBase entity = (EntityLivingBase) object;
            if (!(entity instanceof IMob) || entity.isDead || !entity.isEntityAlive()
                    || entity.getEntityData().getBoolean("jarvis_legion_unit")) continue;
            double d = entity.getDistanceSqToEntity(owner);
            if (d < distance) { nearest = entity; distance = d; }
        }
        return nearest;
    }

    private static boolean validTarget(EntityLivingBase entity, World world) {
        return entity != null && !entity.isDead && entity.isEntityAlive() && entity.worldObj == world
                && !(entity instanceof EntityPlayer) && !entity.getEntityData().getBoolean("jarvis_legion_unit");
    }

    private static boolean targetFinishedOrChangedDimension(EntityLivingBase entity, World world) {
        return entity == null || entity.isDead || !entity.isEntityAlive() || entity.worldObj != world;
    }

    private static boolean targetChunkLoaded(Entity entity, World world) {
        return entity != null && world.getChunkProvider().chunkExists(((int) Math.floor(entity.posX)) >> 4,
                ((int) Math.floor(entity.posZ)) >> 4);
    }

    private static int chooseAttackers(Mission mission, EntityLivingBase target) {
        int chosen = 0;
        int limit = Math.min(3, Integer.bitCount(mission.rosterMask));
        for (int count = 0; count < limit; count++) {
            int bestIndex = -1;
            double bestDistance = Double.MAX_VALUE;
            for (int i = 0; i < mission.units.size(); i++) {
                int bit = 1 << i;
                EntityLiving unit = mission.units.get(i);
                if ((mission.rosterMask & bit) == 0 || (chosen & bit) != 0 || unit == null || unit.isDead) continue;
                double distance = unit.getDistanceSqToEntity(target);
                if (distance < bestDistance) { bestDistance = distance; bestIndex = i; }
            }
            if (bestIndex < 0) break;
            chosen |= 1 << bestIndex;
        }
        return chosen;
    }

    private static void holdForPilotEntry(EntityLiving unit) {
        unit.setAttackTarget(null);
        unit.getNavigator().clearPathEntity();
        IronLegionResponse.setFlying(unit, false);
        unit.noClip = false;
        unit.motionX = unit.motionY = unit.motionZ = 0.0D;
    }

    private static void moveSoloToEntry(EntityLiving unit, EntityPlayerMP owner, Mission mission, int index,
                                        boolean ownerFlying) {
        if (mission.soloDocked) {
            double ownerDistance = owner.getDistanceSq(mission.soloDockX, mission.soloDockY, mission.soloDockZ);
            if (ownerDistance > 64.0D) {
                mission.soloDocked = false;
                mission.soloNeedsRedock = true;
                mission.soloApproachY = unit.posY;
                mission.soloApproachYSet = true;
            } else {
                // Docked: stand still and stay interactable. Fisk's follow and
                // wander tasks are removed, so nothing pulls the suit away from
                // the owner any more. Fisk clears FLYING itself on landing; asking
                // for flight while on the ground would make it flicker every tick.
                unit.getNavigator().clearPathEntity();
                IronLegionResponse.setFlying(unit, ownerFlying && !unit.onGround);
                if (ownerFlying) faceOwner(unit, owner);
                return;
            }
        }
        unit.setAttackTarget(null);
        unit.getNavigator().clearPathEntity();
        unit.noClip = false;
        if (!mission.soloApproachYSet) {
            mission.soloApproachY = unit.posY;
            mission.soloApproachYSet = true;
        }
        mission.soloApproachY += Math.max(-0.22D, Math.min(0.22D, owner.posY - mission.soloApproachY));
        double y = mission.soloApproachY;
        double[] dock = findSoloDockPosition(unit, owner, mission, y);
        if (dock == null) {
            // The intermediate height may be blocked (canopy, ceiling): try the
            // owner's own level before declaring the route blocked.
            dock = findSoloDockPosition(unit, owner, mission, owner.posY);
            if (dock != null) {
                y = owner.posY;
                mission.soloApproachY = y;
            }
        }
        if (dock == null) {
            IronLegionResponse.setFlying(unit, false);
            unit.motionX = unit.motionY = unit.motionZ = 0.0D;
            if (!mission.soloRouteWarningSent) {
                mission.soloRouteWarningSent = true;
                tell(owner, "Não há espaço livre de 2 blocos de altura à sua frente ou ao seu lado para a armadura pousar. "
                        + "Afaste-se da parede ou do teto baixo.");
            }
            return;
        }
        mission.soloRouteWarningSent = false;
        double x = dock[0], z = dock[2];
        double dx = x - unit.posX, dy = y - unit.posY, dz = z - unit.posZ;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (distance > 0.45D) {
            IronLegionResponse.setFlying(unit, true);
            double step = Math.min(0.20D, Math.max(0.05D, distance * 0.055D));
            double previousX = unit.posX, previousY = unit.posY, previousZ = unit.posZ;
            unit.moveEntity(dx / distance * step, dy / distance * step, dz / distance * step);
            unit.motionX = unit.motionY = unit.motionZ = 0.0D;
            double moved = square(unit.posX - previousX) + square(unit.posY - previousY) + square(unit.posZ - previousZ);
            // A straight flight line can hit trees, walls or ceilings. Instead
            // of pushing against them forever, land the suit directly on the
            // free spot in front of the owner after 1.5 s without progress.
            if (moved < 0.0004D) {
                if (++mission.soloStuckTicks >= 30) {
                    double[] ground = findSoloDockPosition(unit, owner, mission, owner.posY);
                    if (ground != null) {
                        unit.setPosition(ground[0], ground[1], ground[2]);
                        mission.soloApproachY = ground[1];
                    }
                    mission.soloStuckTicks = 0;
                }
            } else mission.soloStuckTicks = 0;
            unit.rotationYaw = unit.renderYawOffset = unit.rotationYawHead = mission.soloDockYaw;
            unit.rotationPitch = 0.0F;
        } else {
            mission.soloStuckTicks = 0;
            if (!worldPositionClear(unit, owner.worldObj, x, y, z)) return;
            unit.setPosition(x, y, z);
            mission.soloDocked = true;
            mission.soloNeedsRedock = false;
            mission.state = State.ESCORT;
            mission.soloDockX = x;
            mission.soloDockY = y;
            mission.soloDockZ = z;
            unit.motionX = unit.motionY = unit.motionZ = 0.0D;
            IronLegionResponse.setFlying(unit, false);
            faceOwner(unit, owner);
        }
    }

    private static double[] findSoloDockPosition(EntityLiving unit, EntityPlayerMP owner,
                                                  Mission mission, double y) {
        double[] offsets = {0.0D, 45.0D, -45.0D, 90.0D, -90.0D, 135.0D, -135.0D, 180.0D};
        double[] distances = {2.4D, 3.2D};
        for (double offset : offsets) {
            double angle = Math.toRadians(mission.soloDockYaw + offset);
            for (double distance : distances) {
                double x = owner.posX - Math.sin(angle) * distance;
                double z = owner.posZ + Math.cos(angle) * distance;
                if (worldPositionClear(unit, owner.worldObj, x, y, z)) return new double[] {x, y, z};
            }
        }
        return null;
    }

    private static void followOwner(World world, EntityLiving unit, EntityPlayerMP owner, Mission mission, int index,
                                    boolean ownerFlying, long now) {
        unit.noClip = false;
        int bit = 1 << index;
        // Slots are spread over the whole circle (see Mission) and rotate with
        // the direction the owner walks, smoothed in updateHeading. Following
        // the camera yaw instead swung the entire ring around every time the
        // owner looked around, and every unit re-pathed at once.
        double angle = mission.angles[index] + mission.heading;
        double x = owner.posX + Math.cos(angle) * mission.radii[index];
        double z = owner.posZ + Math.sin(angle) * mission.radii[index];
        if ((mission.deployMask & bit) != 0) {
            IronLegionResponse.setFlying(unit, true);
            unit.getNavigator().clearPathEntity();
            double desiredY = ownerFlying ? owner.posY + mission.heights[index] : owner.posY;
            if (!mission.approachYSet[index]) {
                mission.approachY[index] = unit.posY;
                mission.approachYSet[index] = true;
            }
            mission.approachY[index] += Math.max(-0.22D, Math.min(0.22D, desiredY - mission.approachY[index]));
            double y = mission.approachY[index];
            double dx = x - unit.posX, dy = y - unit.posY, dz = z - unit.posZ;
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            boolean arrived = distance <= 1.2D;
            if (!arrived) {
                double step = Math.min(0.30D, Math.max(0.08D, distance * 0.075D));
                double moved = flyStep(unit, dx / distance * step, dy / distance * step, dz / distance * step);
                faceMovement(unit, dx, dz);
                // Blocked by a canopy, wall or roof: stop the scripted descent and
                // let the suit land and walk the rest of the way.
                if (moved < 0.0004D) {
                    if (++mission.stuckTicks[index] >= 40) arrived = true;
                } else mission.stuckTicks[index] = 0;
            } else {
                faceOwner(unit, owner);
            }
            if (arrived) {
                mission.deployMask &= ~bit;
                mission.stuckTicks[index] = 0;
                mission.approachYSet[index] = false;
            }
            return;
        }

        boolean airborne = ownerFlying || owner.isInWater();
        double ownerDistanceSq = unit.getDistanceSqToEntity(owner);
        if (unit.isEntityInsideOpaqueBlock() || ownerDistanceSq > 48.0D * 48.0D) {
            if (rescueUnit(world, unit, owner, mission, index, airborne)) return;
        }
        if (!airborne && now >= mission.nextPatrolAt[index]) {
            mission.patrolAngleOffset[index] = (mission.random.nextDouble() - 0.5D) * 0.46D;
            mission.patrolRadius[index] = 7.0D + mission.random.nextDouble() * 5.0D;
            mission.nextPatrolAt[index] = now + 80L + mission.random.nextInt(61);
        }
        if (!airborne) {
            angle = mission.angles[index] + mission.heading + mission.patrolAngleOffset[index];
            x = owner.posX + Math.cos(angle) * mission.patrolRadius[index];
            z = owner.posZ + Math.sin(angle) * mission.patrolRadius[index];
        }
        if (airborne) {
            IronLegionResponse.setFlying(unit, true);
            unit.getNavigator().clearPathEntity();
            double desiredY = owner.posY + mission.heights[index] + mission.flightAltitude[index];
            if (!mission.approachYSet[index]) {
                mission.approachY[index] = unit.posY;
                mission.approachYSet[index] = true;
            }
            mission.approachY[index] += Math.max(-0.16D,
                    Math.min(0.16D, desiredY - mission.approachY[index]));
            double dx = x - unit.posX;
            double dy = mission.approachY[index] - unit.posY;
            double dz = z - unit.posZ;
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (distance > 1.6D) {
                double step = Math.min(0.32D, Math.max(0.06D, distance * 0.05D));
                double vertical = Math.max(-0.15D, Math.min(0.15D, dy / distance * step));
                double previousX = unit.posX, previousY = unit.posY, previousZ = unit.posZ;
                unit.moveEntity(dx / distance * step, vertical, dz / distance * step);
                double moved = square(unit.posX - previousX) + square(unit.posY - previousY)
                        + square(unit.posZ - previousZ);
                if (moved < 0.0025D) {
                    if (++mission.flightBlockedTicks[index] >= 20) {
                        mission.flightAltitude[index] = Math.min(8.0D, mission.flightAltitude[index] + 2.0D);
                        mission.flightBlockedTicks[index] = 0;
                    }
                    // Climbing did not free it (enclosed, under a ceiling): give
                    // up the impossible route and reposition near the owner.
                    if (++mission.stuckTicks[index] >= 120) rescueUnit(world, unit, owner, mission, index, true);
                } else {
                    mission.stuckTicks[index] = 0;
                    mission.flightBlockedTicks[index] = 0;
                    if (mission.flightAltitude[index] > 0.0D)
                        mission.flightAltitude[index] = Math.max(0.0D, mission.flightAltitude[index] - 0.04D);
                }
                faceMovement(unit, dx, dz);
            } else {
                mission.flightBlockedTicks[index] = 0;
                if (mission.flightAltitude[index] > 0.0D)
                    mission.flightAltitude[index] = Math.max(0.0D, mission.flightAltitude[index] - 0.04D);
                faceOwner(unit, owner);
            }
            unit.motionX = unit.motionY = unit.motionZ = 0.0D;
            return;
        }

        mission.approachYSet[index] = false;
        mission.flightBlockedTicks[index] = 0;
        mission.flightAltitude[index] = Math.max(0.0D, mission.flightAltitude[index] - 0.08D);
        if (landIfAirborne(unit, x, z)) return;
        IronLegionResponse.setFlying(unit, false);
        double slotDistanceSq = unit.getDistanceSq(x, unit.posY, z);
        boolean noPath = unit.getNavigator().noPath();
        // Close enough to its patrol point: hold position and watch outward,
        // like a guard on the perimeter, instead of shuffling to the exact spot.
        if (slotDistanceSq <= 9.0D && noPath) {
            mission.stuckTicks[index] = 0;
            unit.getLookHelper().setLookPosition(unit.posX + Math.cos(angle) * 8.0D,
                    unit.posY + unit.getEyeHeight(), unit.posZ + Math.sin(angle) * 8.0D, 10.0F, 30.0F);
            return;
        }
        // Progress check every second: a unit that makes no headway towards
        // its slot for 4 s (no possible route, stuck on a fence or in a pit)
        // is repositioned near the owner instead of insisting on the route.
        if (now >= mission.progressCheckAt[index]) {
            double travelled = square(unit.posX - mission.lastCheckX[index]) + square(unit.posZ - mission.lastCheckZ[index]);
            // Measured on the unit's own travel, not on the distance to the
            // slot: a unit keeping pace with a walking owner is not stuck.
            if (mission.progressCheckAt[index] > 0L && travelled < 0.25D && slotDistanceSq > 16.0D)
                mission.stuckTicks[index] += 20;
            else mission.stuckTicks[index] = 0;
            mission.lastCheckX[index] = unit.posX;
            mission.lastCheckZ[index] = unit.posZ;
            mission.progressCheckAt[index] = now + 20L;
            if (mission.stuckTicks[index] >= 80 && ownerDistanceSq > 10.0D * 10.0D
                    && rescueUnit(world, unit, owner, mission, index, false)) return;
        }
        if (!isChunkLoaded(world, (int) Math.floor(x), (int) Math.floor(z))) return;
        boolean goalChanged = !mission.followGoalSet[index]
                || square(x - mission.followGoalX[index]) + square(z - mission.followGoalZ[index]) > 6.25D;
        if (now < mission.nextPathAt[index] || (!noPath && !goalChanged)) return;
        int groundY = findGroundY(world, x, owner.posY, z);
        double goalX = x, goalZ = z;
        if (groundY < 0) {
            // Slot over water, lava, a wall or a drop: walk towards the owner.
            goalX = owner.posX;
            goalZ = owner.posZ;
            groundY = (int) Math.floor(owner.posY);
        }
        // Mob speed is attribute * multiplier and the AI applies it twice, so
        // Fisk's 0.275 at 0.85 moved at about half of a walking player and the
        // suits trailed behind in a single file. 1.2 matches walking, 1.45
        // keeps up with sprinting when the unit has fallen behind.
        double speed = slotDistanceSq > 10.0D * 10.0D ? 1.45D : 1.2D;
        unit.getNavigator().tryMoveToXYZ(goalX, groundY, goalZ, speed);
        mission.followGoalX[index] = x;
        mission.followGoalY[index] = groundY;
        mission.followGoalZ[index] = z;
        mission.followGoalSet[index] = true;
        mission.nextPathAt[index] = now + 10L;
    }

    /**
     * Gradual landing when flight ends: Fisk only clears FLYING once the suit
     * touches the ground, so descend under control instead of dropping it.
     * Returns true while the landing is still in progress.
     */
    private static boolean landIfAirborne(EntityLiving unit, double slotX, double slotZ) {
        if (unit.onGround || unit.isInWater() || !IronLegionResponse.isFlying(unit)) return false;
        unit.getNavigator().clearPathEntity();
        double dx = slotX - unit.posX, dz = slotZ - unit.posZ;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        double step = Math.min(0.2D, horizontal * 0.05D);
        double mx = horizontal > 0.01D ? dx / horizontal * step : 0.0D;
        double mz = horizontal > 0.01D ? dz / horizontal * step : 0.0D;
        double previousY = unit.posY;
        flyStep(unit, mx, -0.28D, mz);
        faceMovement(unit, dx, dz);
        if (Math.abs(unit.posY - previousY) < 0.01D && !unit.onGround) {
            // Resting on something that is not "ground" (fence, edge): let
            // normal physics finish the landing.
            IronLegionResponse.setFlying(unit, false);
            return false;
        }
        return true;
    }

    /** Moves a flying suit with block collision and keeps vanilla motion from adding drift. */
    private static double flyStep(EntityLiving unit, double dx, double dy, double dz) {
        double previousX = unit.posX, previousY = unit.posY, previousZ = unit.posZ;
        unit.moveEntity(dx, dy, dz);
        unit.motionX = unit.motionY = unit.motionZ = 0.0D;
        unit.fallDistance = 0.0F;
        return square(unit.posX - previousX) + square(unit.posY - previousY) + square(unit.posZ - previousZ);
    }

    /**
     * Combat for the (at most three) units assigned to the target. Fisk's own
     * ranged and melee attack tasks do the shooting and punching on the attack
     * target set here; this method only positions the unit.
     */
    private static void engageTarget(World world, EntityLiving unit, EntityLivingBase target, Mission mission,
                                     int index, boolean groupFlying, boolean refreshPaths, long now) {
        unit.noClip = false;
        if (unit.getAttackTarget() != target) {
            unit.getNavigator().clearPathEntity();
            unit.setAttackTarget(target);
        }
        double targetDistanceSq = unit.getDistanceSqToEntity(target);
        if (groupFlying) {
            IronLegionResponse.setFlying(unit, true);
            unit.getNavigator().clearPathEntity();
            // Hold a firing position around the target, each unit on its own side.
            double angle = mission.angles[index] + mission.heading;
            double x = target.posX + Math.cos(angle) * 6.0D;
            double y = Math.min(245.0D, target.posY + 2.5D + mission.heights[index]);
            double z = target.posZ + Math.sin(angle) * 6.0D;
            double dx = x - unit.posX, dy = y - unit.posY, dz = z - unit.posZ;
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (distance > 0.8D) {
                double step = Math.min(0.38D, Math.max(0.08D, distance * 0.08D));
                flyStep(unit, dx / distance * step, dy / distance * step, dz / distance * step);
            }
            lookAt(unit, target);
            return;
        }
        if (landIfAirborne(unit, target.posX, target.posZ)) return;
        IronLegionResponse.setFlying(unit, false);
        // Close range belongs to Fisk's attack tasks; only path towards a
        // distant target when navigation has stopped, so the AI is not reset.
        if (targetDistanceSq > 18.0D * 18.0D && refreshPaths && unit.getNavigator().noPath())
            unit.getNavigator().tryMoveToEntityLiving(target, 1.3D);
    }

    /** Smoothly turns the formation towards the owner's walking direction. */
    private static void updateHeading(Mission mission, EntityPlayerMP owner) {
        if (!mission.headingAnchorSet) {
            mission.headingAnchorX = owner.posX;
            mission.headingAnchorZ = owner.posZ;
            mission.headingAnchorSet = true;
        }
        // Server-side prevPos of a player equals pos after each movement packet,
        // so measure travel against an anchor instead of per-tick velocity.
        double dx = owner.posX - mission.headingAnchorX, dz = owner.posZ - mission.headingAnchorZ;
        if (dx * dx + dz * dz >= 2.25D) {
            mission.targetHeading = Math.atan2(dz, dx);
            mission.headingAnchorX = owner.posX;
            mission.headingAnchorZ = owner.posZ;
        }
        double difference = wrapRadians(mission.targetHeading - mission.heading);
        mission.heading = wrapRadians(mission.heading + Math.max(-0.05D, Math.min(0.05D, difference)));
    }

    /** Converts a Minecraft yaw (degrees, 0 = south) to the slot-angle frame used by the formation. */
    private static double yawHeading(float yaw) {
        return wrapRadians(Math.toRadians(yaw) + Math.PI / 2.0D);
    }

    private static double wrapRadians(double angle) {
        while (angle > Math.PI) angle -= Math.PI * 2.0D;
        while (angle < -Math.PI) angle += Math.PI * 2.0D;
        return angle;
    }

    /** A block an entity can stand inside: no collision box and no liquid (tall grass, flowers, snow layer…). */
    private static boolean passable(World world, int x, int y, int z) {
        Block block = world.getBlock(x, y, z);
        return block.getCollisionBoundingBoxFromPool(world, x, y, z) == null && !block.getMaterial().isLiquid();
    }

    private static int findGroundY(World world, double x, double referenceY, double z) {
        int blockX = (int) Math.floor(x), blockZ = (int) Math.floor(z);
        if (!world.getChunkProvider().chunkExists(blockX >> 4, blockZ >> 4)) return -1;
        int baseY = (int) Math.floor(referenceY);
        for (int offset = 0; offset <= 8; offset++) {
            int[] candidates = offset == 0 ? new int[] {baseY} : new int[] {baseY + offset, baseY - offset};
            for (int y : candidates) {
                if (y <= 1 || y + 2 >= world.getActualHeight()) continue;
                // Tall grass, flowers and snow layers are not air but do not block
                // a suit; requiring isAirBlock rejected ordinary open fields.
                if (passable(world, blockX, y, blockZ) && passable(world, blockX, y + 1, blockZ)
                        && !passable(world, blockX, y - 1, blockZ)
                        && !world.getBlock(blockX, y - 1, blockZ).getMaterial().isLiquid()) return y;
            }
        }
        return -1;
    }

    private static double square(double value) { return value * value; }

    private static void faceMovement(EntityLiving unit, double dx, double dz) {
        if (dx * dx + dz * dz < 0.01D) return;
        float yaw = (float) (Math.atan2(dz, dx) * 180.0D / Math.PI) - 90.0F;
        unit.rotationYaw = unit.renderYawOffset = unit.rotationYawHead = yaw;
        unit.rotationPitch = 0.0F;
    }

    private static boolean ownerIsFlying(EntityPlayerMP owner) {
        return owner.capabilities.isFlying || IronLegionResponse.isFlying(owner);
    }

    private static boolean stableOwnerFlight(Mission mission, boolean observed) {
        if (observed == mission.ownerFlightMode) {
            mission.flightCandidateTicks = 0;
            mission.flightCandidate = observed;
            return mission.ownerFlightMode;
        }
        if (observed != mission.flightCandidate) {
            mission.flightCandidate = observed;
            mission.flightCandidateTicks = 1;
        } else if (++mission.flightCandidateTicks >= 4) {
            mission.ownerFlightMode = observed;
            mission.flightCandidateTicks = 0;
        }
        return mission.ownerFlightMode;
    }

    private static boolean stableGroupFlight(Mission mission, boolean observed) {
        if (observed == mission.groupFlightMode) {
            mission.groupFlightCandidateTicks = 0;
            mission.groupFlightCandidate = observed;
            return mission.groupFlightMode;
        }
        if (observed != mission.groupFlightCandidate) {
            mission.groupFlightCandidate = observed;
            mission.groupFlightCandidateTicks = 1;
        } else if (++mission.groupFlightCandidateTicks >= 6) {
            mission.groupFlightMode = observed;
            mission.groupFlightCandidateTicks = 0;
        }
        return mission.groupFlightMode;
    }

    private static boolean worldPositionClear(EntityLiving unit, World world, double x, double y, double z) {
        if (world == null || unit == null) return false;
        AxisAlignedBB target = unit.boundingBox.copy().offset(x - unit.posX, y - unit.posY, z - unit.posZ);
        int minChunkX = ((int) Math.floor(target.minX)) >> 4;
        int maxChunkX = ((int) Math.floor(target.maxX)) >> 4;
        int minChunkZ = ((int) Math.floor(target.minZ)) >> 4;
        int maxChunkZ = ((int) Math.floor(target.maxZ)) >> 4;
        if (!world.getChunkProvider().chunkExists(minChunkX, minChunkZ)
                || !world.getChunkProvider().chunkExists(maxChunkX, minChunkZ)
                || !world.getChunkProvider().chunkExists(minChunkX, maxChunkZ)
                || !world.getChunkProvider().chunkExists(maxChunkX, maxChunkZ)) return false;
        return world.getCollidingBoundingBoxes(unit, target).isEmpty();
    }

    private static void faceOwner(EntityLiving unit, EntityPlayerMP owner) {
        unit.rotationYaw = unit.renderYawOffset = unit.rotationYawHead = owner.rotationYaw;
        unit.rotationPitch = 0.0F;
    }

    private static boolean hasArrivalClearance(World world, EntityPlayerMP owner) {
        if (world == null || owner == null || !world.getChunkProvider().chunkExists(
                ((int) Math.floor(owner.posX)) >> 4, ((int) Math.floor(owner.posZ)) >> 4)) return false;
        // Suits are created around the owner, not flown from the hangar, so a
        // roof, a building or a cave is fine: what matters is a free spot with
        // two passable blocks over a floor within 8 blocks (the same rule
        // findArrivalSpot uses), or open sky for a flying owner. Tall grass and
        // flowers count as free, and no sky is required.
        if (owner.capabilities.isFlying || IronLegionResponse.isFlying(owner)) {
            if (world.canBlockSeeTheSky((int) Math.floor(owner.posX), (int) Math.floor(owner.posY + owner.height),
                    (int) Math.floor(owner.posZ))) return true;
        }
        double[] radii = {2.0D, 3.0D, 4.5D, 6.0D, 8.0D};
        for (double radius : radii) {
            for (int point = 0; point < 12; point++) {
                double angle = Math.PI * 2.0D * point / 12.0D;
                double x = owner.posX + Math.cos(angle) * radius;
                double z = owner.posZ + Math.sin(angle) * radius;
                int groundY = findGroundY(world, x, owner.posY, z);
                if (groundY >= 0 && Math.abs(groundY - owner.posY) <= 4.0D) return true;
            }
        }
        return false;
    }

    private static void lookAt(EntityLiving unit, Entity target) {
        double dx = target.posX - unit.posX;
        double dy = target.posY + target.height * 0.7D - (unit.posY + unit.getEyeHeight());
        double dz = target.posZ - unit.posZ;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Math.atan2(dz, dx) * 180.0D / Math.PI) - 90.0F;
        float pitch = (float) (-(Math.atan2(dy, horizontal) * 180.0D / Math.PI));
        unit.rotationYaw = unit.renderYawOffset = unit.rotationYawHead = yaw;
        unit.rotationPitch = pitch;
    }

    private static EntityLiving nearestAlive(Mission mission, EntityPlayer owner) {
        EntityLiving nearest = null;
        double distance = Double.MAX_VALUE;
        for (EntityLiving unit : mission.units) {
            if (unit == null || unit.isDead) continue;
            double d = unit.getDistanceSqToEntity(owner);
            if (d < distance) { distance = d; nearest = unit; }
        }
        return nearest;
    }

    private static void removeTaggedUnits(World world, String hangarId) {
        for (Object object : new ArrayList<Object>(world.loadedEntityList)) {
            if (!(object instanceof Entity)) continue;
            Entity entity = (Entity) object;
            if (hangarId.equals(entity.getEntityData().getString("jarvis_hangar_id"))) entity.setDead();
        }
    }

    private static boolean hasMission(LegionHangarData.Hangar hangar) {
        for (Mission mission : MISSIONS.values()) if (mission.hangar.id.equals(hangar.id)) return true;
        return false;
    }

    private static boolean playerWearingRosterPiece(EntityPlayer player, String hangarId, int index) {
        if (player == null || player.inventory == null) return false;
        int count = 0;
        for (ItemStack stack : player.inventory.armorInventory) {
            NBTTagCompound tag = stack == null ? null : stack.getTagCompound();
            if (tag != null && hangarId.equals(tag.getString("jarvis_hangar_id"))
                    && tag.getInteger("jarvis_unit_index") == index) count++;
        }
        return count >= 4;
    }

    private static boolean anyPilotWearingHangar(World world, String hangarId) {
        for (Object object : world.playerEntities) {
            if (!(object instanceof EntityPlayer)) continue;
            if (playerHasAnyTaggedHangarPiece((EntityPlayer) object, hangarId)) return true;
        }
        return false;
    }

    private static boolean playerHasAnyTaggedHangarPiece(EntityPlayer player, String hangarId) {
        if (player == null || player.inventory == null) return false;
        for (ItemStack stack : player.inventory.armorInventory) {
            NBTTagCompound tag = stack == null ? null : stack.getTagCompound();
            if (tag != null && hangarId.equals(tag.getString("jarvis_hangar_id"))) return true;
        }
        for (ItemStack stack : player.inventory.mainInventory) {
            NBTTagCompound tag = stack == null ? null : stack.getTagCompound();
            if (tag != null && hangarId.equals(tag.getString("jarvis_hangar_id"))) return true;
        }
        return false;
    }

    private static boolean hasPilotInRoster(EntityPlayer player, String hangarId, int mask) {
        if (player == null || player.inventory == null) return false;
        for (int i = 0; i < SUIT_IDS.length; i++) {
            if ((mask & (1 << i)) == 0) continue;
            for (ItemStack stack : player.inventory.armorInventory) {
                NBTTagCompound tag = stack == null ? null : stack.getTagCompound();
                if (tag != null && hangarId.equals(tag.getString("jarvis_hangar_id"))
                        && tag.getInteger("jarvis_unit_index") == i) return true;
            }
            for (ItemStack stack : player.inventory.mainInventory) {
                NBTTagCompound tag = stack == null ? null : stack.getTagCompound();
                if (tag != null && hangarId.equals(tag.getString("jarvis_hangar_id"))
                        && tag.getInteger("jarvis_unit_index") == i) return true;
            }
        }
        return false;
    }

    private static int stripTaggedArmor(EntityPlayer player, String hangarId) {
        return stripTaggedArmor(player, hangarId, -1);
    }

    private static int stripTaggedArmor(EntityPlayer player, String hangarId, int onlyIndex) {
        if (player == null || player.inventory == null) return 0;
        int mask = 0;
        for (int i = 0; i < player.inventory.armorInventory.length; i++) {
            ItemStack stack = player.inventory.armorInventory[i];
            NBTTagCompound tag = stack == null ? null : stack.getTagCompound();
            if (tag == null || !hangarId.equals(tag.getString("jarvis_hangar_id"))
                    || onlyIndex >= 0 && tag.getInteger("jarvis_unit_index") != onlyIndex) continue;
            int index = tag.getInteger("jarvis_unit_index");
            if (index >= 0 && index < SUIT_IDS.length) mask |= 1 << index;
            player.inventory.armorInventory[i] = null;
        }
        for (int i = 0; i < player.inventory.mainInventory.length; i++) {
            ItemStack stack = player.inventory.mainInventory[i];
            NBTTagCompound tag = stack == null ? null : stack.getTagCompound();
            if (tag == null || !hangarId.equals(tag.getString("jarvis_hangar_id"))
                    || onlyIndex >= 0 && tag.getInteger("jarvis_unit_index") != onlyIndex) continue;
            int index = tag.getInteger("jarvis_unit_index");
            if (index >= 0 && index < SUIT_IDS.length) mask |= 1 << index;
            player.inventory.mainInventory[i] = null;
        }
        return mask;
    }

    private static void removeMissionUnits(LegionHangarData.Hangar hangar, int mask) {
        for (Mission mission : new ArrayList<Mission>(MISSIONS.values())) {
            if (!mission.hangar.id.equals(hangar.id) || (mission.rosterMask & mask) == 0) continue;
            int removed = mission.rosterMask & mask;
            for (int i = 0; i < SUIT_IDS.length; i++) {
                if ((removed & (1 << i)) == 0) continue;
                EntityLiving unit = mission.units.get(i);
                if (unit != null && !unit.isDead) unit.setDead();
                mission.units.set(i, null);
            }
            mission.rosterMask &= ~removed;
            mission.pilotedMask &= ~removed;
            mission.wasPilotedMask &= ~removed;
            if (mission.rosterMask == 0) MISSIONS.remove(mission.key);
        }
    }

    private static void clearTaggedArmorForHangar(World world, String hangarId) {
        for (Object object : world.playerEntities)
            if (object instanceof EntityPlayer) stripTaggedArmor((EntityPlayer) object, hangarId);
    }

    private static void cleanupOrphanEntities(World world, LegionHangarData data) {
        int dimension = world.provider.dimensionId;
        long now = world.getTotalWorldTime();
        Long lastScan = LAST_ORPHAN_SCAN.get(dimension);
        if (lastScan != null && now - lastScan.longValue() < 20L) return;
        LAST_ORPHAN_SCAN.put(dimension, now);
        for (Object object : new ArrayList<Object>(world.loadedEntityList)) {
            if (!(object instanceof Entity)) continue;
            Entity entity = (Entity) object;
            if (entity.isDead || !entity.getEntityData().getBoolean("jarvis_legion_unit")) continue;
            String hangarId = entity.getEntityData().getString("jarvis_hangar_id");
            if (hangarId.isEmpty()) continue;
            LegionHangarData.Hangar hangar = data.get(hangarId);
            if (hangar != null && hangar.active && hasMission(hangar)) continue;
            if (hangar != null && hangar.active) {
                recoverInterrupted(world, data, hangar);
            } else {
                entity.setDead();
            }
        }
    }

    private static boolean isChunkLoaded(World world, int x, int z) {
        return world.getChunkProvider().chunkExists(x >> 4, z >> 4);
    }

    private static boolean allStandChunksLoaded(World world, LegionHangarData.Hangar hangar) {
        for (int i = 0; i < SUIT_IDS.length; i++)
            if (!isChunkLoaded(world, hangar.standX(i), hangar.standZ(i))) return false;
        return true;
    }

    private static int activeMissionCount() {
        int count = 0;
        for (Mission mission : MISSIONS.values()) if (mission.state != State.RETURNING) count++;
        return count;
    }

    private static EntityPlayerMP findOnlineOwner(World world, String ownerUuid) {
        for (Object object : world.playerEntities) {
            if (object instanceof EntityPlayerMP) {
                EntityPlayerMP player = (EntityPlayerMP) object;
                if (ownerUuid.equalsIgnoreCase(player.getUniqueID().toString())) return player;
            }
        }
        return null;
    }

    private static ItemStack braceletInInventory(EntityPlayer player) {
        for (ItemStack stack : player.inventory.mainInventory)
            if (stack != null && stack.getItem() == ForceFieldMod.legionBracelet) return stack;
        return null;
    }

    private static String key(LegionHangarData.Hangar hangar) { return hangar.dimension + ":" + hangar.id; }
    private static String soloKey(LegionHangarData.Hangar hangar) { return key(hangar) + ":solo"; }

    private static void tell(EntityPlayer player, String text) {
        if (player != null) player.addChatMessage(new ChatComponentText("§b[J.A.R.V.I.S.] §f" + text));
    }

    private static String clean(Exception error) {
        String text = error.getMessage();
        if (text == null || text.trim().isEmpty()) text = error.getClass().getSimpleName();
        text = text.replaceAll("[^A-Za-z0-9: _-]", "");
        return text.substring(0, Math.min(96, text.length()));
    }

    private enum State { DEPLOYING, ESCORT, RETURNING }

    private static final class ToggleRequest {
        final EntityPlayerMP player;
        final boolean solo;
        final String queueKey;
        ToggleRequest(EntityPlayerMP player, boolean solo, String queueKey) {
            this.player = player; this.solo = solo; this.queueKey = queueKey;
        }
    }

    private static final class Mission {
        final String key, ownerUuid;
        final LegionHangarData.Hangar hangar;
        final List<EntityLiving> units;
        final double[] angles, radii, heights;
        int rosterMask, pilotedMask, wasPilotedMask, soloIndex = -1, attackMask;
        int assignedTargetId = -1;
        int entryFreezeMask;
        final boolean solo;
        long startedAt;
        long nextTargetScan;
        long nextFollowUpdate;
        EntityLivingBase target;
        final long[] respawnAt;
        final long[] pilotAttachDeadline;
        int returnReachedMask;
        final double[] departureAngles;
        final int leaderIndex;
        State state = State.DEPLOYING;
        boolean arrivalSoundPlayed, returnVoicePlayed;
        int returnSpeakerIndex = -1;
        long returnStartedAt, returnVoiceAt;
        boolean soloDocked;
        boolean soloNeedsRedock;
        boolean soloApproachYSet;
        boolean soloRouteWarningSent;
        boolean ownerFlightMode, flightCandidate;
        boolean groupFlightMode, groupFlightCandidate;
        int flightCandidateTicks;
        int groupFlightCandidateTicks;
        double soloDockX, soloDockY, soloDockZ, soloApproachY;
        final double[] approachY;
        final boolean[] approachYSet;
        final double[] followGoalX, followGoalY, followGoalZ, flightAltitude;
        final long[] nextPathAt;
        final long[] nextPatrolAt;
        final int[] flightBlockedTicks;
        final boolean[] followGoalSet;
        final double[] patrolAngleOffset, patrolRadius;
        final Random random;
        float soloDockYaw;
        // Formation frame (radians) that follows the owner's walking direction.
        double heading, targetHeading, headingAnchorX, headingAnchorZ;
        boolean headingAnchorSet;
        // Units still in the scripted sky arrival; the rest navigate normally.
        int deployMask;
        int soloStuckTicks;
        final int[] stuckTicks;
        final long[] progressCheckAt;
        final double[] lastCheckX, lastCheckZ;
        Mission(String key, LegionHangarData.Hangar hangar, String ownerUuid, int rosterMask, boolean solo) {
            this.key = key; this.hangar = hangar; this.ownerUuid = ownerUuid;
            this.rosterMask = rosterMask; this.solo = solo;
            this.soloIndex = solo ? Integer.numberOfTrailingZeros(rosterMask) : -1;
            this.leaderIndex = Integer.numberOfTrailingZeros(rosterMask);
            this.startedAt = hangar.lastActionTick;
            this.units = new ArrayList<EntityLiving>(Collections.nCopies(SUIT_IDS.length, (EntityLiving) null));
            this.respawnAt = new long[SUIT_IDS.length];
            this.pilotAttachDeadline = new long[SUIT_IDS.length];
            this.departureAngles = new double[SUIT_IDS.length];
            this.approachY = new double[SUIT_IDS.length];
            this.approachYSet = new boolean[SUIT_IDS.length];
            this.followGoalX = new double[SUIT_IDS.length];
            this.followGoalY = new double[SUIT_IDS.length];
            this.followGoalZ = new double[SUIT_IDS.length];
            this.followGoalSet = new boolean[SUIT_IDS.length];
            this.nextPathAt = new long[SUIT_IDS.length];
            this.nextPatrolAt = new long[SUIT_IDS.length];
            this.flightBlockedTicks = new int[SUIT_IDS.length];
            this.flightAltitude = new double[SUIT_IDS.length];
            this.patrolAngleOffset = new double[SUIT_IDS.length];
            this.patrolRadius = new double[SUIT_IDS.length];
            this.angles = new double[SUIT_IDS.length];
            this.radii = new double[SUIT_IDS.length];
            this.heights = new double[SUIT_IDS.length];
            this.stuckTicks = new int[SUIT_IDS.length];
            this.progressCheckAt = new long[SUIT_IDS.length];
            this.lastCheckX = new double[SUIT_IDS.length];
            this.lastCheckZ = new double[SUIT_IDS.length];
            this.random = new Random(System.nanoTime() ^ hangar.id.hashCode());
            // Spread the units that are actually launched over the full circle.
            // Using the roster index out of ten bunched partial rosters (for
            // example three suits at 0°, 36° and 72°) on one side of the owner.
            int launched = Math.max(1, Integer.bitCount(rosterMask));
            int slot = 0;
            for (int i = 0; i < SUIT_IDS.length; i++) {
                boolean inRoster = (rosterMask & (1 << i)) != 0;
                angles[i] = Math.PI * 2.0D * (inRoster ? slot++ : i) / (inRoster ? launched : SUIT_IDS.length)
                        + (this.random.nextDouble() - 0.5D) * 0.18D;
                radii[i] = 9.0D + this.random.nextDouble() * 3.5D;
                heights[i] = 1.0D + this.random.nextDouble() * 1.2D;
                patrolRadius[i] = radii[i];
            }
        }
    }

    private static final class AttackedTarget {
        final EntityLivingBase entity;
        final long expiresAt;
        AttackedTarget(EntityLivingBase entity, long expiresAt) { this.entity = entity; this.expiresAt = expiresAt; }
    }
}

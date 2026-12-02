package br.com.securityforcefield.forcefield.legion;

import br.com.securityforcefield.forcefield.ForceFieldMod;
import br.com.securityforcefield.forcefield.item.ItemLegionBracelet;
import br.com.securityforcefield.forcefield.model.LegionHangarData;
import br.com.securityforcefield.forcefield.network.ForceFieldNetwork;
import cpw.mods.fml.common.Loader;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentText;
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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Server-authoritative hangar controller. The client only sends the key press and plays spatialized MP3s. */
public final class LegionHangarService {
    public static final String[] SUIT_IDS = {
            "sind:ironlegiondrone", "sind:mark7", "sind:mark32", "sind:mark39", "sind:mark42",
            "sind:mark46", "sind:mark47", "sind:warmachine_mk2", "sind:warmachine_mk3", "sind:warmachine_mk4"
    };
    private static final double FORMATION_RADIUS = 5.5D;
    private static final double FORMATION_HEIGHT = 2.8D;
    private static final int CALL_COOLDOWN = 20 * 12;
    private static final int MAX_ACTIVE_LEGIONS = 2;
    private static final int TARGET_SCAN_INTERVAL = 10;
    private static final ConcurrentLinkedQueue<EntityPlayerMP> TOGGLES = new ConcurrentLinkedQueue<EntityPlayerMP>();
    private static final Set<String> TOGGLE_QUEUED = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private static final Map<String, Mission> MISSIONS = new HashMap<String, Mission>();
    private static final Map<String, AttackedTarget> OWNER_TARGETS = new HashMap<String, AttackedTarget>();

    private LegionHangarService() { }

    public static void queueToggle(EntityPlayerMP player) {
        if (player != null && TOGGLE_QUEUED.add(player.getUniqueID().toString())) TOGGLES.add(player);
    }

    public static void processQueuedToggles() {
        EntityPlayerMP player;
        while ((player = TOGGLES.poll()) != null) {
            TOGGLE_QUEUED.remove(player.getUniqueID().toString());
            toggle(player);
        }
    }

    private static void toggle(EntityPlayerMP player) {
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
            tell(player, "O hangar está em outra dimensão. Retorne à dimensão onde ele foi registrado.");
            return;
        }
        String key = key(hangar);
        Mission mission = MISSIONS.get(key);
        if (mission != null) {
            if (mission.state != State.RETURNING) beginReturn(world, data, hangar, mission, player);
            else tell(player, "A Legião já está retornando ao hangar.");
            return;
        }
        if (hangar.active) {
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
            tell(player, "O limite de duas Legiões simultâneas já foi atingido no servidor.");
            return;
        }
        if (!Loader.isModLoaded("fiskheroes")) {
            tell(player, "Fisk's Superheroes não está carregado no servidor.");
            return;
        }
        call(world, data, hangar, player);
    }

    private static void call(World world, LegionHangarData data, LegionHangarData.Hangar hangar,
                             EntityPlayerMP owner) {
        Mission mission = new Mission(key(hangar), hangar, owner.getUniqueID().toString(), SUIT_IDS.length);
        List<EntityLiving> spawned = new ArrayList<EntityLiving>(SUIT_IDS.length);
        try {
            for (int i = 0; i < SUIT_IDS.length; i++) {
                double angle = Math.PI * 2.0D * i / SUIT_IDS.length;
                double x = owner.posX + Math.cos(angle) * 8.0D;
                double y = Math.min(245.0D, owner.posY + 18.0D + ((i & 1) == 0 ? 1.5D : 0.0D));
                double z = owner.posZ + Math.sin(angle) * 8.0D;
                EntityLiving unit = IronLegionResponse.createHangarUnit(world, owner, SUIT_IDS[i], hangar.id, i, x, y, z);
                if (unit == null || !world.spawnEntityInWorld(unit)) {
                    if (unit != null) unit.setDead();
                    throw new IllegalStateException("não foi possível inicializar " + SUIT_IDS[i]);
                }
                unit.getEntityData().setBoolean("jarvis_legion_unit", true);
                spawned.add(unit);
                mission.units.set(i, unit);
            }
        } catch (Exception error) {
            for (EntityLiving unit : spawned) unit.setDead();
            tell(owner, "Não foi possível lançar a Legião: " + clean(error) + ". Nenhum traje foi consumido.");
            return;
        }
        MISSIONS.put(mission.key, mission);
        hangar.lastActionTick = world.getTotalWorldTime();
        mission.startedAt = world.getTotalWorldTime();
        data.setActiveMask(hangar, (1 << SUIT_IDS.length) - 1);
        data.setRestoreMask(hangar, 0);
        data.setActive(hangar, true);
        data.markDirty();
        ForceFieldNetwork.playLegionAudio(world, owner.posX, owner.posY + owner.getEyeHeight(), owner.posZ, 0);
        tell(owner, "Comando recebido. Dez unidades estão a caminho, Senhor.");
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
                data.setRestoreMask(mission.hangar, mission.hangar.activeMask);
                resetMission(world, data, mission, false);
                continue;
            }
            if (mission.state == State.RETURNING) {
                tickReturn(world, data, mission, owner);
                continue;
            }
            long now = world.getTotalWorldTime();
            if (now >= mission.nextTargetScan) {
                mission.target = selectTarget(world, owner);
                mission.nextTargetScan = now + TARGET_SCAN_INTERVAL;
            }
            EntityLivingBase target = validTarget(mission.target, world, owner) ? mission.target : null;
            for (int i = 0; i < mission.units.size(); i++) {
                EntityLiving unit = mission.units.get(i);
                if (unit == null || unit.isDead || unit.worldObj != world) {
                    if (now >= mission.respawnAt[i]) {
                        mission.respawnAt[i] = now + 40L;
                        respawnLostUnit(world, mission, owner, i);
                    }
                    continue;
                }
                if (target != null) {
                    unit.noClip = mission.state == State.DEPLOYING;
                    if (unit.getAttackTarget() != target) unit.setAttackTarget(target);
                    lookAt(unit, target);
                } else {
                    if (unit.getAttackTarget() != null) unit.setAttackTarget(null);
                    followOwner(unit, owner, i);
                }
                boolean shouldFly = owner.isAirBorne || !owner.onGround;
                IronLegionResponse.setFlying(unit, shouldFly);
                if (mission.state == State.DEPLOYING && i == mission.leaderIndex && !mission.arrivalSoundPlayed
                        && nearFormation(unit, owner, i, 1.0D)) {
                    mission.arrivalSoundPlayed = true;
                    ForceFieldNetwork.playLegionAudio(world, unit.posX, unit.posY + unit.getEyeHeight(), unit.posZ, 1);
                }
            }
            if (mission.state == State.DEPLOYING && allInFormation(mission, owner)) mission.state = State.ESCORT;
            if (mission.state == State.DEPLOYING && now - mission.startedAt > 20L * 25L) mission.state = State.ESCORT;
        }
        Iterator<Map.Entry<String, AttackedTarget>> it = OWNER_TARGETS.entrySet().iterator();
        while (it.hasNext()) if (it.next().getValue().expiresAt < world.getTotalWorldTime()) it.remove();
    }

    private static void beginReturn(World world, LegionHangarData data, LegionHangarData.Hangar hangar,
                                    Mission mission, EntityPlayerMP owner) {
        mission.state = State.RETURNING;
        mission.returnStartedAt = world.getTotalWorldTime();
        mission.returnToStands = allStandChunksLoaded(world, hangar)
                && owner.getDistanceSq(hangar.x + 9.0D * hangar.dx + 0.5D, hangar.y, hangar.z + 9.0D * hangar.dz + 0.5D) <= 64.0D * 64.0D;
        data.setRestoreMask(hangar, hangar.activeMask);
        EntityLiving speaker = nearestAlive(mission, owner);
        ForceFieldNetwork.playLegionAudio(world, owner.posX, owner.posY + owner.getEyeHeight(), owner.posZ, 2);
        tell(owner, "Dispensando a Legião. Unidades retornando ao hangar.");
        if (speaker != null) {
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
            if (speaker != null && !speaker.isDead) {
                ForceFieldNetwork.playLegionAudio(world, speaker.posX, speaker.posY + speaker.getEyeHeight(), speaker.posZ, 3);
                mission.returnVoicePlayed = true;
            } else mission.returnVoicePlayed = true;
        }
        for (int i = 0; i < mission.units.size(); i++) {
            EntityLiving unit = mission.units.get(i);
            if (unit == null || unit.isDead) {
                mission.returnReachedMask |= 1 << i;
                continue;
            }
            unit.setAttackTarget(null);
            unit.noClip = true;
            IronLegionResponse.setFlying(unit, true);
            unit.motionX = unit.motionY = unit.motionZ = 0.0D;
            if (mission.returnToStands) {
                double tx = mission.hangar.standX(i) + 0.5D;
                double ty = mission.hangar.y + 0.1D;
                double tz = mission.hangar.standZ(i) + 0.5D;
                double dx = tx - unit.posX, dy = ty - unit.posY, dz = tz - unit.posZ;
                double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (distance <= 0.7D) {
                    unit.setPosition(tx, ty, tz);
                    unit.setDead();
                    mission.returnReachedMask |= 1 << i;
                } else {
                    double step = Math.min(distance, Math.min(0.9D, Math.max(0.08D, distance * 0.08D)));
                    unit.setPosition(unit.posX + dx / distance * step, unit.posY + dy / distance * step,
                            unit.posZ + dz / distance * step);
                }
            } else {
                unit.setPosition(unit.posX, unit.posY + Math.min(0.55D, 0.08D + (now - mission.returnStartedAt) * 0.015D), unit.posZ);
            }
        }
        int activeMask = mission.hangar.activeMask;
        if (mission.returnToStands && (mission.returnReachedMask & activeMask) == activeMask
                || !mission.returnToStands && now - mission.returnStartedAt >= 65L
                || now - mission.returnStartedAt >= 20L * 20L) resetMission(world, data, mission, true);
    }

    private static void resetMission(World world, LegionHangarData data, Mission mission, boolean notify) {
        for (EntityLiving unit : mission.units) if (unit != null && !unit.isDead) unit.setDead();
        restoreLoadedStands(world, data, mission.hangar);
        data.setActive(mission.hangar, false);
        mission.hangar.lastActionTick = world.getTotalWorldTime();
        data.markDirty();
        MISSIONS.remove(mission.key);
        if (notify) {
            EntityPlayerMP owner = findOnlineOwner(world, mission.ownerUuid);
            if (owner != null) tell(owner, "Legião recolhida. Dez trajes disponíveis no hangar.");
        }
    }

    private static void recoverInterrupted(World world, LegionHangarData data, LegionHangarData.Hangar hangar) {
        removeTaggedUnits(world, hangar.id);
        data.setRestoreMask(hangar, hangar.activeMask);
        restoreLoadedStands(world, data, hangar);
        data.setActive(hangar, false);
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
            if (hangar.active && !MISSIONS.containsKey(key(hangar))) {
                removeTaggedUnits(world, hangar.id);
                data.setRestoreMask(hangar, hangar.activeMask);
                data.setActive(hangar, false);
                restoreLoadedStands(world, data, hangar);
            }
        }
    }

    public static void onPlayerLogout(EntityPlayer player) {
        if (player == null || player.worldObj == null || player.worldObj.isRemote) return;
        World world = player.worldObj;
        LegionHangarData data = LegionHangarData.get(world);
        for (LegionHangarData.Hangar hangar : data.all()) {
            if (!hangar.ownerUuid.equalsIgnoreCase(player.getUniqueID().toString())) continue;
            Mission mission = MISSIONS.get(key(hangar));
            if (mission != null) {
                data.setRestoreMask(hangar, hangar.activeMask);
                resetMission(world, data, mission, false);
            }
        }
    }

    public static void onWorldUnload(World world) {
        if (world == null || world.isRemote) return;
        for (Mission mission : new ArrayList<Mission>(MISSIONS.values())) {
            if (mission.hangar.dimension != world.provider.dimensionId) continue;
            for (EntityLiving unit : mission.units) if (unit != null && !unit.isDead) unit.setDead();
            MISSIONS.remove(mission.key);
        }
    }

    public static void onOwnerAttack(EntityPlayer attacker, EntityLivingBase target) {
        if (attacker == null || target == null || attacker.worldObj == null || target == attacker
                || target instanceof EntityPlayer || target.getEntityData().getBoolean("jarvis_legion_unit")) return;
        OWNER_TARGETS.put(attacker.getUniqueID().toString(),
                new AttackedTarget(target, attacker.worldObj.getTotalWorldTime() + 20L * 60L));
    }

    public static boolean configureStand(World world, int x, int y, int z, String heroId, String ownerName) { return true; }

    private static void restoreLoadedStands(World world, LegionHangarData data, LegionHangarData.Hangar hangar) {
        // Displays intentionally stay empty; activeMask remains as the persistent roster.
        data.setRestoreMask(hangar, 0);
    }

    private static void respawnLostUnit(World world, Mission mission, EntityPlayerMP owner, int index) {
        try {
            double angle = Math.PI * 2.0D * index / SUIT_IDS.length;
            EntityLiving unit = IronLegionResponse.createHangarUnit(world, owner, SUIT_IDS[index], mission.hangar.id, index,
                    owner.posX + Math.cos(angle) * 8.0D, Math.min(245.0D, owner.posY + 18.0D),
                    owner.posZ + Math.sin(angle) * 8.0D);
            if (unit != null && world.spawnEntityInWorld(unit)) {
                mission.units.set(index, unit);
                tell(owner, "Unidade " + (index + 1) + " reinicializada; protocolo de proteção mantido.");
            } else if (unit != null) unit.setDead();
        } catch (Exception ignored) { }
    }

    private static EntityLivingBase selectTarget(World world, EntityPlayerMP owner) {
        AttackedTarget commanded = OWNER_TARGETS.get(owner.getUniqueID().toString());
        if (commanded != null && commanded.entity != null && !commanded.entity.isDead
                && commanded.entity.worldObj == world && commanded.entity.getDistanceSqToEntity(owner) <= 64.0D * 64.0D)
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

    private static boolean validTarget(EntityLivingBase entity, World world, EntityPlayerMP owner) {
        return entity != null && !entity.isDead && entity.isEntityAlive() && entity.worldObj == world
                && !(entity instanceof EntityPlayer) && !entity.getEntityData().getBoolean("jarvis_legion_unit")
                && entity.getDistanceSqToEntity(owner) <= 72.0D * 72.0D;
    }

    private static void followOwner(EntityLiving unit, EntityPlayerMP owner, int index) {
        unit.noClip = false;
        double angle = Math.PI * 2.0D * index / SUIT_IDS.length;
        double radius = 2.4D + ((index / 2) % 2) * 0.8D;
        double x = owner.posX + Math.cos(angle) * radius;
        double z = owner.posZ + Math.sin(angle) * radius;
        double horizontal = Math.sqrt((x - unit.posX) * (x - unit.posX) + (z - unit.posZ) * (z - unit.posZ));
        if (!owner.isAirBorne && owner.onGround && horizontal < 12.0D && unit.onGround) {
            if (unit.getDistanceSq(x, owner.posY, z) > 2.25D) unit.getNavigator().tryMoveToXYZ(x, owner.posY, z, 1.05D);
            else unit.getNavigator().clearPathEntity();
            unit.rotationYawHead = unit.rotationYaw;
        } else {
            double y = owner.posY + 0.4D + ((index & 1) * 0.35D);
            moveDirect(unit, x, y, z, 0.55D);
            lookAt(unit, owner);
        }
    }

    private static void moveDirect(EntityLiving unit, double x, double y, double z, double speed) {
        double dx=x-unit.posX, dy=y-unit.posY, dz=z-unit.posZ;
        double distance=Math.sqrt(dx*dx+dy*dy+dz*dz);
        if (distance < 0.15D) { unit.motionX=unit.motionY=unit.motionZ=0.0D; return; }
        double step=Math.min(speed, distance*0.12D);
        unit.setPosition(unit.posX+dx/distance*step, unit.posY+dy/distance*step, unit.posZ+dz/distance*step);
        unit.motionX=unit.motionY=unit.motionZ=0.0D;
    }

    private static boolean allInFormation(Mission mission, EntityPlayerMP owner) {
        for (int i = 0; i < mission.units.size(); i++) {
            EntityLiving unit = mission.units.get(i);
            if (unit == null || unit.isDead || !nearFormation(unit, owner, i, 1.0D)) return false;
        }
        return true;
    }

    private static boolean nearFormation(EntityLiving unit, EntityPlayerMP owner, int index, double radius) {
        double angle = Math.PI * 2.0D * index / SUIT_IDS.length;
        double x = owner.posX + Math.cos(angle) * FORMATION_RADIUS;
        double y = Math.min(248.0D, owner.posY + FORMATION_HEIGHT + ((index & 1) == 0 ? 0.25D : 0.0D));
        double z = owner.posZ + Math.sin(angle) * FORMATION_RADIUS;
        return unit.getDistanceSq(x, y, z) <= radius * radius;
    }

    private static void moveToFormation(EntityLiving unit, EntityPlayerMP owner, int index, double speed) {
        double angle = Math.PI * 2.0D * index / SUIT_IDS.length;
        double x = owner.posX + Math.cos(angle) * FORMATION_RADIUS;
        double y = Math.min(248.0D, owner.posY + FORMATION_HEIGHT + ((index & 1) == 0 ? 0.25D : 0.0D));
        double z = owner.posZ + Math.sin(angle) * FORMATION_RADIUS;
        double dx = x - unit.posX, dy = y - unit.posY, dz = z - unit.posZ;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (distance < 0.1D) {
            unit.setPosition(x, y, z);
            unit.motionX = unit.motionY = unit.motionZ = 0.0D;
            return;
        }
        double step = Math.min(distance, Math.min(speed, Math.max(0.05D, distance * 0.10D)));
        unit.setPosition(unit.posX + dx / distance * step, unit.posY + dy / distance * step,
                unit.posZ + dz / distance * step);
        unit.motionX = unit.motionY = unit.motionZ = 0.0D;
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

    private static void cleanupOrphanEntities(World world, LegionHangarData data) {
        for (Object object : new ArrayList<Object>(world.loadedEntityList)) {
            if (!(object instanceof Entity)) continue;
            Entity entity = (Entity) object;
            if (entity.isDead || !entity.getEntityData().getBoolean("jarvis_legion_unit")) continue;
            String hangarId = entity.getEntityData().getString("jarvis_hangar_id");
            if (hangarId.isEmpty()) continue;
            LegionHangarData.Hangar hangar = data.get(hangarId);
            if (hangar != null && hangar.active && MISSIONS.containsKey(key(hangar))) continue;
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

    private static void tell(EntityPlayer player, String text) {
        player.addChatMessage(new ChatComponentText("§b[J.A.R.V.I.S.] §f" + text));
    }

    private static String clean(Exception error) {
        String text = error.getMessage();
        if (text == null || text.trim().isEmpty()) text = error.getClass().getSimpleName();
        text = text.replaceAll("[^A-Za-z0-9: _-]", "");
        return text.substring(0, Math.min(96, text.length()));
    }

    private enum State { DEPLOYING, ESCORT, RETURNING }

    private static final class Mission {
        final String key, ownerUuid;
        final LegionHangarData.Hangar hangar;
        final List<EntityLiving> units;
        long startedAt;
        long nextTargetScan;
        EntityLivingBase target;
        final long[] respawnAt;
        int returnReachedMask;
        boolean returnToStands;
        final int leaderIndex = 0;
        State state = State.DEPLOYING;
        boolean arrivalSoundPlayed, returnVoicePlayed;
        int returnSpeakerIndex = -1;
        long returnStartedAt, returnVoiceAt;
        Mission(String key, LegionHangarData.Hangar hangar, String ownerUuid, int count) {
            this.key = key; this.hangar = hangar; this.ownerUuid = ownerUuid;
            this.startedAt = hangar.lastActionTick;
            this.units = new ArrayList<EntityLiving>(Collections.nCopies(count, (EntityLiving) null));
            this.respawnAt = new long[count];
        }
    }

    private static final class AttackedTarget {
        final EntityLivingBase entity;
        final long expiresAt;
        AttackedTarget(EntityLivingBase entity, long expiresAt) { this.entity = entity; this.expiresAt = expiresAt; }
    }
}

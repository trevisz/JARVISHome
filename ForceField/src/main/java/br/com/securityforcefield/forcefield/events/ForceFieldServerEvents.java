package br.com.securityforcefield.forcefield.events;

import br.com.securityforcefield.forcefield.ForceFieldMod;
import br.com.securityforcefield.forcefield.block.BlockController;
import br.com.securityforcefield.forcefield.model.ForceField;
import br.com.securityforcefield.forcefield.model.ForceFieldData;
import br.com.securityforcefield.forcefield.network.ForceFieldNetwork;
import br.com.securityforcefield.forcefield.tile.TileController;
import br.com.securityforcefield.forcefield.legion.IronLegionResponse;
import br.com.securityforcefield.forcefield.legion.LegionHangarService;
import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedInEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedOutEvent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.DamageSource;
import net.minecraft.util.ChatComponentText;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.EntityInteractEvent;
import net.minecraftforge.event.entity.living.EnderTeleportEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingSpawnEvent;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.ExplosionEvent;
import net.minecraftforge.event.world.WorldEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class ForceFieldServerEvents {
    private static final ConcurrentLinkedQueue<Pending> PENDING = new ConcurrentLinkedQueue<Pending>();
    private static final java.util.WeakHashMap<Entity, Integer> LAST_INSIDE_DAMAGE = new java.util.WeakHashMap<Entity, Integer>();
    private static final java.util.WeakHashMap<Entity, Integer> LAST_INVASION_LOG = new java.util.WeakHashMap<Entity, Integer>();
    private static final java.util.WeakHashMap<Entity, Integer> LAST_BLOCK_LOG = new java.util.WeakHashMap<Entity, Integer>();
    private static final Map<String, Boolean> ALLOWLIST_PRESENCE = new HashMap<String, Boolean>();

    public static void logOwner(World world, ForceField field, String message) {
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || field == null) return;
        for (Object object : server.getConfigurationManager().playerEntityList) {
            if (object instanceof EntityPlayerMP) {
                EntityPlayerMP player = (EntityPlayerMP) object;
                if (field.ownerUuid.equalsIgnoreCase(player.getUniqueID().toString())) {
                    player.addChatMessage(new ChatComponentText("§b[J.A.R.V.I.S.] §f" + message));
                }
            }
        }
    }

    public static void logUnauthorizedAccess(World world, ForceField field, EntityPlayer intruder) {
        logOwner(world, field, "Senhor, acesso ao projetor negado para " + playerName(intruder) + ".");
    }

    public static void handleUnauthorizedAccess(World world, ForceField field, EntityPlayer intruder) {
        logUnauthorizedAccess(world, field, intruder);
        if (world != null && !world.isRemote && field != null && !field.lite && intruder instanceof EntityPlayerMP) {
            IronLegionResponse.request(world, field, (EntityPlayerMP) intruder);
        }
    }

    public static void clearPresence(String fieldId) {
        String prefix = fieldId + ":";
        java.util.Iterator<String> it = ALLOWLIST_PRESENCE.keySet().iterator();
        while (it.hasNext()) if (it.next().startsWith(prefix)) it.remove();
    }

    public static void requestState(EntityPlayerMP player, int x, int y, int z) {
        PENDING.add(Pending.request(player, x, y, z));
    }

    public static void update(EntityPlayerMP player, net.minecraft.nbt.NBTTagCompound tag) {
        PENDING.add(Pending.update(player, (NBTTagCompound) tag.copy()));
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        LegionHangarService.processQueuedToggles();
        Pending pending;
        while ((pending = PENDING.poll()) != null) {
            EntityPlayerMP player = pending.player;
            if (player == null || player.worldObj == null || player.isDead) continue;
            World world = player.worldObj;
            ForceFieldData data = ForceFieldData.get(world);
            if (pending.update == null) {
                if (player.getDistanceSq(pending.x + 0.5D, pending.y + 0.5D, pending.z + 0.5D) > 64.0D
                        || !(world.getTileEntity(pending.x, pending.y, pending.z) instanceof TileController)) continue;
                ForceField field = data.atController(pending.x, pending.y, pending.z, world.provider.dimensionId);
                if (field != null && field.isOwner(player)) ForceFieldNetwork.sendState(field, player);
                else if (field != null) {
                    handleUnauthorizedAccess(world, field, player);
                    player.openGui(ForceFieldMod.instance, field.lite ? ForceFieldMod.GUI_UNAUTHORIZED_LITE : ForceFieldMod.GUI_UNAUTHORIZED, world,
                            pending.x, pending.y, pending.z);
                }
            } else {
                net.minecraft.nbt.NBTTagCompound settings = pending.update;
                int x = settings.getInteger("x"), y = settings.getInteger("y"), z = settings.getInteger("z");
                if (player.getDistanceSq(x + 0.5D, y + 0.5D, z + 0.5D) > 64.0D
                        || !(world.getTileEntity(x, y, z) instanceof TileController)) continue;
                ForceField field = data.atController(x, y, z, world.provider.dimensionId);
                if (field == null) continue;
                if (!field.isOwner(player)) {
                    handleUnauthorizedAccess(world, field, player);
                    player.openGui(ForceFieldMod.instance, field.lite ? ForceFieldMod.GUI_UNAUTHORIZED_LITE : ForceFieldMod.GUI_UNAUTHORIZED, world, x, y, z);
                    continue;
                }
                if (!field.id.equals(settings.getString("id"))) continue;
                data.update(world, field.id, settings);
            }
        }
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerLoggedInEvent event) {
        if (event.player instanceof EntityPlayerMP) {
            EntityPlayerMP player = (EntityPlayerMP) event.player;
            ForceFieldNetwork.sendAll(ForceFieldData.get(player.worldObj), player);
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerLoggedOutEvent event) {
        LegionHangarService.onPlayerLogout(event.player);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onEntityJoinWorld(EntityJoinWorldEvent event) {
        LegionHangarService.onEntityJoin(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLegionArmorInteract(EntityInteractEvent event) {
        if (LegionHangarService.onEntityInteract(event.entityPlayer, event.target)) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onPilotDeath(LivingDeathEvent event) {
        if (event.entityLiving instanceof EntityPlayer)
            LegionHangarService.onPilotDeath((EntityPlayer) event.entityLiving);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onPilotDrops(LivingDropsEvent event) {
        if (!(event.entityLiving instanceof EntityPlayer)) return;
        java.util.Iterator<net.minecraft.entity.item.EntityItem> iterator = event.drops.iterator();
        while (iterator.hasNext()) {
            net.minecraft.item.ItemStack stack = iterator.next().getEntityItem();
            NBTTagCompound tag = stack == null ? null : stack.getTagCompound();
            if (tag != null && tag.hasKey("jarvis_hangar_id")) iterator.remove();
        }
    }

    @SubscribeEvent
    public void onLivingHurt(LivingHurtEvent event) {
        if (LegionHangarService.isFriendlyFire(event)) {
            event.setCanceled(true);
            return;
        }
        LegionHangarService.onUnitHurt(event);
        Entity source = event.source == null ? null : event.source.getEntity();
        if (source instanceof EntityPlayer && !event.entityLiving.worldObj.isRemote)
            LegionHangarService.onOwnerAttack((EntityPlayer) source, event.entityLiving);
    }

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.world.isRemote) return;
        World world = event.world;
        IronLegionResponse.tick(world);
        LegionHangarService.tick(world);
        ForceFieldData data = ForceFieldData.get(world);
        data.processPendingRebuilds(world, 2);
        if (data.activeInDimension(world.provider.dimensionId).isEmpty()) return;
        // Damage can kill an entity immediately, which removes it from the world's
        // live ArrayList. Iterate over a snapshot to avoid CME and crashing the server.
        for (Object object : new ArrayList<Object>(world.loadedEntityList)) {
            if (!(object instanceof Entity)) continue;
            Entity entity = (Entity) object;
            if (entity.isDead || entity.worldObj != world) continue;
            if (entity instanceof EntityPlayer) updateAllowlistPresence(data, world, (EntityPlayer) entity);
            double previousY = entity.prevPosY + Math.max(0.1D, entity.height * 0.5D);
            double currentY = entity.posY + Math.max(0.1D, entity.height * 0.5D);
            boolean crossing = data.segmentCrossesFrom(world, entity, entity.prevPosX, previousY, entity.prevPosZ,
                    entity.posX, currentY, entity.posZ);
            boolean touchingOrInside = data.insideOrTouchingBlockedField(world, entity);
            if (crossing) {
                logInvasionAttempt(data, world, entity, entity.prevPosX, previousY, entity.prevPosZ,
                        entity.posX, currentY, entity.posZ);
                applyCrossingDamage(data, world, entity, entity.prevPosX, previousY, entity.prevPosZ,
                        entity.posX, currentY, entity.posZ);
                if (entity instanceof EntityPlayerMP) ((EntityPlayerMP) entity).setPositionAndUpdate(entity.prevPosX, entity.prevPosY, entity.prevPosZ);
                else entity.setPosition(entity.prevPosX, entity.prevPosY, entity.prevPosZ);
                entity.motionX = -entity.motionX * 0.25D;
                entity.motionY = -Math.abs(entity.motionY) * 0.25D;
                entity.motionZ = -entity.motionZ * 0.25D;
            } else if (touchingOrInside) {
                logInvasionAttempt(data, world, entity, entity.prevPosX, previousY, entity.prevPosZ,
                        entity.posX, currentY, entity.posZ);
                Integer lastDamage = LAST_INSIDE_DAMAGE.get(entity);
                if (lastDamage == null || entity.ticksExisted - lastDamage.intValue() >= 20) {
                    damage(data, world, entity);
                    LAST_INSIDE_DAMAGE.put(entity, entity.ticksExisted);
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onEnderTeleport(EnderTeleportEvent event) {
        if (event.entityLiving.worldObj.isRemote) return;
        World world = event.entityLiving.worldObj;
        ForceFieldData data = ForceFieldData.get(world);
        if (data.segmentCrosses(world, event.entityLiving, event.targetX,
                event.targetY + Math.max(0.1D, event.entityLiving.height * 0.5D), event.targetZ)) {
            event.setCanceled(true);
            logInvasionAttempt(data, world, event.entityLiving,
                    event.entityLiving.posX, event.entityLiving.posY + Math.max(0.1D, event.entityLiving.height * 0.5D),
                    event.entityLiving.posZ, event.targetX,
                    event.targetY + Math.max(0.1D, event.entityLiving.height * 0.5D), event.targetZ);
            applyCrossingDamage(data, world, event.entityLiving, event.entityLiving.posX,
                    event.entityLiving.posY + Math.max(0.1D, event.entityLiving.height * 0.5D), event.entityLiving.posZ,
                    event.targetX, event.targetY + Math.max(0.1D, event.entityLiving.height * 0.5D), event.targetZ);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onSpawnCheck(LivingSpawnEvent.CheckSpawn event) {
        if (event.world.isRemote) return;
        ForceFieldData data = ForceFieldData.get(event.world);
        double y = event.y + Math.max(0.1D, event.entityLiving.height * 0.5D);
        for (ForceField field : data.activeInDimension(event.world.provider.dimensionId)) {
            if (field.blocks(event.entityLiving) && field.contains(event.x, y, event.z)) {
                event.setResult(Event.Result.DENY);
                return;
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.world.isRemote) return;
        if (LegionHangarService.protectStandBreak(event.world, event.x, event.y, event.z, event.getPlayer())) {
            event.setCanceled(true);
            return;
        }
        ForceFieldData data = ForceFieldData.get(event.world);
        ForceField controllerField = data.atController(event.x, event.y, event.z, event.world.provider.dimensionId);
        if (controllerField != null && controllerField.active && !controllerField.isAuthorized(event.getPlayer())) {
            logUnauthorizedAccess(event.world, controllerField, event.getPlayer());
            event.setCanceled(true);
            return;
        }
        boolean blocked = data.protectsBlock(event.x, event.y, event.z, event.world.provider.dimensionId, event.getPlayer());
        logBlockActivity(data, event.world, event.x, event.y, event.z, event.getPlayer(),
                blocked ? "tentativa de mineracao bloqueada" : "bloco alterado");
        if (blocked) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onBlockPlace(BlockEvent.PlaceEvent event) {
        if (event.world.isRemote) return;
        logBlockActivity(ForceFieldData.get(event.world), event.world, event.x, event.y, event.z,
                event.player, "bloco colocado no perimetro");
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        World world = event.entityPlayer.worldObj;
        if (world.isRemote) return;
        ForceFieldData data = ForceFieldData.get(world);
        ForceField controllerField = data.atController(event.x, event.y, event.z, world.provider.dimensionId);
        if ((controllerField != null && controllerField.active && !controllerField.isAuthorized(event.entityPlayer))
                || data.protectsBlock(event.x, event.y, event.z, world.provider.dimensionId, event.entityPlayer)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onBlockInteract(PlayerInteractEvent event) {
        if (event.world.isRemote || event.action != PlayerInteractEvent.Action.LEFT_CLICK_BLOCK) return;
        ForceField field = ForceFieldData.get(event.world).surfaceField(event.x, event.y, event.z,
                event.world.provider.dimensionId);
        if (field == null || field.isAuthorized(event.entityPlayer)) return;
        Integer last = LAST_BLOCK_LOG.get(event.entityPlayer);
        if (last == null || event.entityPlayer.ticksExisted - last.intValue() >= 40) {
            LAST_BLOCK_LOG.put(event.entityPlayer, event.entityPlayer.ticksExisted);
            logOwner(event.world, field, "Senhor, tentativa de mineracao no perimetro por "
                    + playerName(event.entityPlayer) + ".");
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onHangarStandInteract(PlayerInteractEvent event) {
        if (event.world.isRemote || event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) return;
        if (LegionHangarService.protectStandInteraction(event.world, event.x, event.y, event.z, event.entityPlayer))
            event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onExplosion(ExplosionEvent.Detonate event) {
        if (event.world.isRemote) return;
        Entity actor = event.explosion.getExplosivePlacedBy();
        java.util.Iterator<ChunkPosition> it = event.getAffectedBlocks().iterator();
        ForceFieldData data = ForceFieldData.get(event.world);
        Set<String> loggedFields = new HashSet<String>();
        while (it.hasNext()) {
            ChunkPosition position = it.next();
            if (LegionHangarService.protectStandFromExplosion(event.world, position.chunkPosX,
                    position.chunkPosY, position.chunkPosZ)) {
                it.remove();
                continue;
            }
            ForceField controllerField = data.atController(position.chunkPosX, position.chunkPosY, position.chunkPosZ,
                    event.world.provider.dimensionId);
            boolean protectsController = controllerField != null && controllerField.active
                    && (actor == null || !controllerField.isAuthorized(actor));
            boolean protectsPerimeter = data.protectsBlock(position.chunkPosX, position.chunkPosY, position.chunkPosZ,
                    event.world.provider.dimensionId, actor);
            if (protectsController || protectsPerimeter) {
                it.remove();
                ForceField protectedField = controllerField != null ? controllerField
                        : data.surfaceField(position.chunkPosX, position.chunkPosY, position.chunkPosZ,
                        event.world.provider.dimensionId);
                if (protectedField != null && loggedFields.add(protectedField.id)) {
                    logOwner(event.world, protectedField, "Senhor, explosao bloqueada no perimetro. Fonte: "
                            + (actor == null ? "desconhecida" : entityName(actor)) + ".");
                }
            }
        }
    }

    private static void logBlockActivity(ForceFieldData data, World world, int x, int y, int z,
                                         EntityPlayer actor, String action) {
        for (ForceField field : data.activeInDimension(world.provider.dimensionId)) {
            if (field.isSurfaceCell(x, y, z)) {
                logOwner(world, field, "Senhor, " + action + " em [" + x + ", " + y + ", " + z + "] por "
                        + playerName(actor) + ".");
            }
        }
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkEvent.Load event) {
        if (event.world.isRemote) return;
        ForceFieldData data = ForceFieldData.get(event.world);
        int chunkX = event.getChunk().xPosition;
        int chunkZ = event.getChunk().zPosition;
        data.reconcileChunk(event.world, chunkX, chunkZ);
        LegionHangarService.onChunkLoad(event.world, chunkX, chunkZ);
        for (ForceField field : data.all()) {
            if (field.dimension != event.world.provider.dimensionId || (field.controllerX >> 4) != chunkX
                    || (field.controllerZ >> 4) != chunkZ) continue;
            data.syncControllerIcon(event.world, field);
        }
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        if (!event.world.isRemote) {
            IronLegionResponse.stopWorld(event.world);
            LegionHangarService.onWorldUnload(event.world);
        }
    }

    private static void updateAllowlistPresence(ForceFieldData data, World world, EntityPlayer player) {
        double y = player.posY + Math.max(0.1D, player.height * 0.5D);
        for (ForceField field : data.activeInDimension(world.provider.dimensionId)) {
            if (!field.isAuthorized(player) || field.isOwner(player)) continue;
            String key = field.id + ":" + player.getUniqueID().toString();
            boolean inside = field.contains(player.posX, y, player.posZ);
            Boolean previous = ALLOWLIST_PRESENCE.put(key, inside);
            if (previous == null && inside) {
                logOwner(world, field, "Senhor, " + playerName(player) + " entrou no domo autorizado.");
            } else if (previous != null && previous.booleanValue() != inside) {
                logOwner(world, field, inside
                        ? "Senhor, " + playerName(player) + " entrou no domo autorizado."
                        : "Senhor, " + playerName(player) + " saiu do domo.");
            }
        }
    }

    private static void logInvasionAttempt(ForceFieldData data, World world, Entity entity,
                                           double x1, double y1, double z1, double x2, double y2, double z2) {
        Integer last = LAST_INVASION_LOG.get(entity);
        if (last != null && entity.ticksExisted - last.intValue() < 40) return;
        Set<String> owners = new HashSet<String>();
        for (ForceField field : data.activeInDimension(world.provider.dimensionId)) {
            if (!field.blocks(entity)) continue;
            double before = field.signedDistance(x1, y1, z1);
            double after = field.signedDistance(x2, y2, z2);
            boolean crossing = field.segmentCrosses(x1, y1, z1, x2, y2, z2);
            boolean pressedAgainst = before >= 0.0D && after >= 0.0D && after < 1.25D && after < before;
            if ((crossing || after < 0.0D || pressedAgainst) && owners.add(field.ownerUuid)) {
                logOwner(world, field, "Senhor, tentativa de invasao detectada: " + entityName(entity) + ".");
            }
        }
        if (!owners.isEmpty()) LAST_INVASION_LOG.put(entity, entity.ticksExisted);
    }

    private static String entityName(Entity entity) {
        if (entity instanceof EntityPlayer) return playerName((EntityPlayer) entity);
        String registryName = EntityList.getEntityString(entity);
        if (registryName != null) return registryName;
        return entity.getClass().getSimpleName();
    }

    private static String playerName(EntityPlayer player) {
        return player == null ? "jogador desconhecido" : player.getCommandSenderName();
    }

    private static void logElimination(World world, List<ForceField> fields, Entity entity) {
        boolean eliminated = entity.isDead || (entity instanceof EntityLivingBase && !entity.isEntityAlive());
        if (!eliminated) return;
        Set<String> owners = new HashSet<String>();
        for (ForceField field : fields) {
            if (owners.add(field.ownerUuid)) {
                logOwner(world, field, "Senhor, alvo neutralizado: " + entityName(entity) + ".");
            }
        }
    }

    private static void damage(ForceFieldData data, World world, Entity entity) {
        double amount = 0.0D;
        double y = entity.posY + Math.max(0.1D, entity.height * 0.5D);
        List<ForceField> triggered = new ArrayList<ForceField>();
        for (ForceField field : data.activeInDimension(world.provider.dimensionId)) {
            if (field.blocks(entity) && (field.contains(entity.posX, y, entity.posZ)
                    || Math.abs(field.signedDistance(entity.posX, y, entity.posZ)) < 1.25D)) {
                amount = Math.max(amount, field.damage);
                triggered.add(field);
            }
        }
        if (amount <= 0.0D) return;
        applyDamage(entity, amount);
        logElimination(world, triggered, entity);
    }

    private static void applyCrossingDamage(ForceFieldData data, World world, Entity entity,
                                            double x1, double y1, double z1, double x2, double y2, double z2) {
        double amount = 0.0D;
        List<ForceField> triggered = new ArrayList<ForceField>();
        for (ForceField field : data.activeInDimension(world.provider.dimensionId)) {
            if (field.blocks(entity) && field.segmentCrosses(x1, y1, z1, x2, y2, z2)) {
                amount = Math.max(amount, field.damage);
                triggered.add(field);
            }
        }
        applyDamage(entity, amount);
        logElimination(world, triggered, entity);
        if (amount > 0.0D) LAST_INSIDE_DAMAGE.put(entity, entity.ticksExisted);
    }

    private static void applyDamage(Entity entity, double amount) {
        if (amount <= 0.0D) return;
        if (amount >= ForceField.LETHAL_DAMAGE) {
            entity.attackEntityFrom(DamageSource.outOfWorld, (float) amount);
            if (!(entity instanceof EntityLivingBase) || !entity.isEntityAlive()) entity.setDead();
        } else entity.attackEntityFrom(DamageSource.magic, (float) amount);
    }

    private static final class Pending {
        final EntityPlayerMP player;
        final int x, y, z;
        final net.minecraft.nbt.NBTTagCompound update;
        private Pending(EntityPlayerMP player, int x, int y, int z, net.minecraft.nbt.NBTTagCompound update) {
            this.player = player; this.x = x; this.y = y; this.z = z; this.update = update;
        }
        static Pending request(EntityPlayerMP player, int x, int y, int z) { return new Pending(player, x, y, z, null); }
        static Pending update(EntityPlayerMP player, net.minecraft.nbt.NBTTagCompound tag) {
            return new Pending(player, 0, 0, 0, tag);
        }
    }
}

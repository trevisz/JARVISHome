package br.com.securityforcefield.forcefield.legion;

import br.com.securityforcefield.forcefield.events.ForceFieldServerEvents;
import br.com.securityforcefield.forcefield.model.ForceField;
import br.com.securityforcefield.forcefield.network.ForceFieldNetwork;
import cpw.mods.fml.common.Loader;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.ai.EntityAIBase;
import net.minecraft.entity.ai.EntityAITasks;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Optional, reflection-only bridge to Fisk's Superheroes. */
public final class IronLegionResponse {
    private static DataVarAccess flyingAccess;
    private static boolean flightAccessResolved;
    private static final double FORMATION_RADIUS = 4.0D;
    private static final double FORMATION_HEIGHT = 2.6D;
    private static final double FORMATION_HEIGHT_OFFSET = 0.2D;
    private static final double ARRIVAL_RADIUS = 5.5D;
    private static final double ARRIVAL_HEIGHT = 6.5D;
    private static final String[] SUITS = {
            "sind:ironlegiondrone", "sind:mark39", "sind:mark47", "sind:mark32", "sind:warmachine_mk3"
    };
    private static final Map<String, Encounter> ACTIVE = new HashMap<String, Encounter>();
    private static final Map<String, Long> COOLDOWN = new HashMap<String, Long>();
    private static final Map<String, Long> ACCESS_AUDIO_FINISHED = new ConcurrentHashMap<String, Long>();
    private static boolean warnedMissingFisk;

    private IronLegionResponse() { }

    public static void request(World world, ForceField field, EntityPlayerMP intruder) {
        if (world == null || field == null || intruder == null || world.isRemote || field.lite
                || field.isAuthorized(intruder)) return;
        String key = key(world, field);
        long now = world.getTotalWorldTime();
        if (!ACTIVE.isEmpty() || COOLDOWN.containsKey(key) && COOLDOWN.get(key).longValue() > now) return;
        if (!Loader.isModLoaded("fiskheroes")) {
            if (!warnedMissingFisk) {
                ForceFieldServerEvents.logOwner(world, field, "A Legiao nao foi acionada: Fisk's Superheroes nao esta carregado.");
                warnedMissingFisk = true;
            }
            COOLDOWN.put(key, now + 600L);
            return;
        }
        ACTIVE.put(key, new Encounter(key, field.copy(), intruder, now));
        ForceFieldServerEvents.logOwner(world, field, "Acesso negado. Aguardando a confirmacao do audio antes de acionar a Legiao.");
    }

    public static void accessAudioFinished(EntityPlayerMP player) {
        if (player != null) ACCESS_AUDIO_FINISHED.put(player.getUniqueID().toString(), System.currentTimeMillis());
    }

    public static void tick(World world) {
        Iterator<Map.Entry<String, Encounter>> iterator = ACTIVE.entrySet().iterator();
        while (iterator.hasNext()) {
            Encounter encounter = iterator.next().getValue();
            if (encounter.field.dimension != world.provider.dimensionId) continue;
            long now = world.getTotalWorldTime();
            if (encounter.state == State.WAITING_AUDIO) {
                if (encounter.target.isDead || encounter.target.worldObj != world) {
                    encounter.finishMessage = "O invasor saiu antes da resposta. Protocolo cancelado.";
                    ForceFieldServerEvents.logOwner(world, encounter.field, encounter.finishMessage);
                    finish(world, iterator, encounter);
                } else {
                    Long finishedAt = ACCESS_AUDIO_FINISHED.remove(encounter.target.getUniqueID().toString());
                    boolean audioFinished = finishedAt != null
                            && finishedAt.longValue() >= encounter.requestedAtMillis;
                    if (audioFinished || now >= encounter.accessAudioDeadline) {
                        encounter.state = State.SPAWN_DELAY;
                        encounter.spawnAt = now + 12L;
                    }
                }
                continue;
            }
            if (encounter.state == State.SPAWN_DELAY) {
                if (encounter.target.isDead || encounter.target.worldObj != world) {
                    encounter.finishMessage = "O invasor saiu antes da chegada. Protocolo cancelado.";
                    ForceFieldServerEvents.logOwner(world, encounter.field, encounter.finishMessage);
                    finish(world, iterator, encounter);
                    continue;
                }
                if (now < encounter.spawnAt) continue;
                String error = spawnUnits(world, encounter);
                if (error != null) {
                    encounter.finishMessage = "Protocolo da Legiao abortado com seguranca: " + error + ".";
                    ForceFieldServerEvents.logOwner(world, encounter.field, encounter.finishMessage);
                    finish(world, iterator, encounter);
                    continue;
                }
                encounter.state = State.APPROACH;
                ForceFieldServerEvents.logOwner(world, encounter.field, "Protocolo da Legiao iniciado. Cinco unidades estao a caminho.");
                continue;
            }
            if (encounter.state == State.RETREAT) encounter.retreatTicks++;
            boolean targetEliminated = encounter.target.isDead || !encounter.target.isEntityAlive()
                    || encounter.target.getHealth() <= 0.0F;
            if (encounter.state != State.RETREAT && targetEliminated) {
                encounter.retreat("Senhor, ameaca " + encounter.target.getCommandSenderName()
                        + " neutralizada. Unidades se retirando.");
            } else if (encounter.state != State.RETREAT && encounter.target.worldObj != world) {
                encounter.retreat("Senhor, ameaca " + encounter.target.getCommandSenderName()
                        + " saiu da dimensao. Unidades recolhidas.");
            }

            boolean alive = false;
            for (int i = 0; i < encounter.units.size(); i++) {
                EntityLiving unit = encounter.units.get(i);
                if (unit.isDead || unit.worldObj != world) {
                    if (encounter.state == State.APPROACH || encounter.state == State.WARNING) {
                        encounter.retreat("Unidade indisponivel. Protocolo encerrado com seguranca.");
                    }
                    continue;
                }
                alive = true;
                if (encounter.state == State.APPROACH || encounter.state == State.WARNING) {
                    if (encounter.state == State.WARNING && encounter.target.getDistanceSq(
                            encounter.field.controllerX + 0.5D, encounter.field.controllerY + 0.5D,
                            encounter.field.controllerZ + 0.5D) >= 100.0D) {
                        encounter.retreat("Senhor, " + encounter.target.getCommandSenderName()
                                + " recuou diante do aviso. Unidades retornando.");
                    }
                    if (encounter.state == State.APPROACH || encounter.state == State.WARNING) {
                        if (unit.getAttackTarget() != null) unit.setAttackTarget(null);
                        encounter.moveToFormation(unit, i);
                        lookAt(unit, encounter.target);
                    }
                }
                if (encounter.state == State.ATTACK) {
                    unit.noClip = false;
                    if (unit.getAttackTarget() != encounter.target) unit.setAttackTarget(encounter.target);
                } else if (encounter.state == State.RETREAT) {
                    unit.noClip = true;
                    unit.setAttackTarget(null);
                    if (encounter.retreatTicks == 1) unit.playSound("fiskheroes:iron_man_boost", 0.9F, 0.95F + (i * 0.02F));
                    encounter.retreatSpeed = Math.min(0.6D, encounter.retreatSpeed + 0.025D);
                    unit.setPosition(unit.posX, Math.min(250.0D, unit.posY + encounter.retreatSpeed), unit.posZ);
                    unit.motionX = unit.motionY = unit.motionZ = 0.0D;
                    if (encounter.retreatTicks >= 35 || unit.posY >= 249.5D) unit.setDead();
                }
            }

            if (!alive || encounter.state == State.RETREAT && encounter.retreatTicks >= 35) {
                finish(world, iterator, encounter);
                continue;
            }
            if (encounter.state == State.APPROACH && encounter.arrived()) {
                encounter.state = State.WARNING;
                encounter.warningUntil = world.getTotalWorldTime() + 200L;
                ForceFieldServerEvents.logOwner(world, encounter.field,
                        "Alvo travado. O invasor tem dez segundos para se afastar do projetor.");
                if (encounter.target instanceof EntityPlayerMP) ForceFieldNetwork.playTargetLocked((EntityPlayerMP) encounter.target);
            } else if (encounter.state == State.WARNING && world.getTotalWorldTime() >= encounter.warningUntil) {
                encounter.state = State.ATTACK;
                ForceFieldServerEvents.logOwner(world, encounter.field, "Aviso ignorado. Legiao autorizada a neutralizar o alvo.");
            }
        }

        Iterator<Map.Entry<String, Long>> cooldowns = COOLDOWN.entrySet().iterator();
        while (cooldowns.hasNext()) {
            Map.Entry<String, Long> cooldown = cooldowns.next();
            if (cooldown.getKey().startsWith(world.provider.dimensionId + ":")
                    && cooldown.getValue().longValue() <= world.getTotalWorldTime()) cooldowns.remove();
        }
        long staleAudioCutoff = System.currentTimeMillis() - 30000L;
        Iterator<Map.Entry<String, Long>> audioAcks = ACCESS_AUDIO_FINISHED.entrySet().iterator();
        while (audioAcks.hasNext()) {
            if (audioAcks.next().getValue().longValue() < staleAudioCutoff) audioAcks.remove();
        }
    }

    private static void finish(World world, Iterator<Map.Entry<String, Encounter>> iterator, Encounter encounter) {
        for (EntityLivingBase unit : encounter.units) if (!unit.isDead) unit.setDead();
        if (encounter.finishMessage == null) {
            ForceFieldServerEvents.logOwner(world, encounter.field, "Legiao encerrada. Unidades removidas.");
        }
        COOLDOWN.put(encounter.key, world.getTotalWorldTime() + 600L);
        iterator.remove();
    }

    private static String spawnUnits(World world, Encounter encounter) {
        List<EntityLiving> spawned = new ArrayList<EntityLiving>(SUITS.length);
        try {
            for (int i = 0; i < SUITS.length; i++) {
                EntityLiving unit = createUnit(world, encounter.target, encounter.field, SUITS[i], i);
                if (unit == null) throw new IllegalStateException("armadura indisponivel: " + SUITS[i]);
                if (!world.spawnEntityInWorld(unit)) {
                    unit.setDead();
                    throw new IllegalStateException("nao foi possivel gerar " + SUITS[i]);
                }
                unit.playSound("fiskheroes:iron_man_boost", 0.9F, 0.95F + (i * 0.02F));
                unit.getEntityData().setString("jarvis_legion_field", encounter.field.id);
                spawned.add(unit);
            }
            encounter.units.addAll(spawned);
            return null;
        } catch (Exception failure) {
            for (EntityLiving unit : spawned) unit.setDead();
            return safeMessage(failure);
        }
    }

    public static void stopWorld(World world) {
        Iterator<Map.Entry<String, Encounter>> iterator = ACTIVE.entrySet().iterator();
        while (iterator.hasNext()) {
            Encounter encounter = iterator.next().getValue();
            if (encounter.field.dimension != world.provider.dimensionId) continue;
            for (EntityLivingBase unit : encounter.units) unit.setDead();
            iterator.remove();
        }
    }

    private static EntityLiving createUnit(World world, EntityPlayerMP owner, ForceField field,
                                           String heroId, int index) throws Exception {
        return createConfiguredUnit(world, owner, heroId, field.id, null, index,
                owner.posX + Math.cos(Math.PI * 2.0D * index / SUITS.length) * ARRIVAL_RADIUS,
                Math.min(248.0D, owner.posY + ARRIVAL_HEIGHT),
                owner.posZ + Math.sin(Math.PI * 2.0D * index / SUITS.length) * ARRIVAL_RADIUS);
    }

    /** Shared Fisk bridge used by the separate, owner-controlled hangar feature. */
    static EntityLiving createHangarUnit(World world, EntityPlayerMP owner, String heroId,
                                         String hangarId, int index, double x, double y, double z) throws Exception {
        return createConfiguredUnit(world, owner, heroId, null, hangarId, index, x, y, z);
    }

    private static EntityLiving createConfiguredUnit(World world, EntityPlayerMP owner, String heroId,
                                                      String fieldId, String hangarId, int index,
                                                      double x, double y, double z) throws Exception {
        Class<?> type = Class.forName("com.fiskmods.heroes.common.entity.EntityIronMan");
        Constructor<?> constructor = type.getConstructor(World.class);
        Object created = constructor.newInstance(world);
        if (!(created instanceof EntityLiving)) return null;
        EntityLiving unit = (EntityLiving) created;
        Item[] armor = armorItems();
        if (armor.length < 4) return null;
        int[] itemPiece = {0, 1, 2, 3};
        int[] entitySlot = {4, 3, 2, 1};
        for (int piece = 0; piece < itemPiece.length; piece++) {
            ItemStack stack = new ItemStack(armor[itemPiece[piece]], 1, 0);
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString("HeroType", heroId);
            if (hangarId != null) {
                tag.setString("jarvis_hangar_id", hangarId);
                tag.setString("jarvis_owner_uuid", owner.getUniqueID().toString());
                tag.setInteger("jarvis_unit_index", index);
                tag.setBoolean("jarvis_on", true);
                tag.setInteger("jarvis_sentry_on", 1);
            }
            stack.setTagCompound(tag);
            unit.setCurrentItemOrArmor(entitySlot[piece], stack);
        }
        preventArmorDrops(unit);
        type.getMethod("setOwner", String.class).invoke(unit, owner.getUniqueID().toString());
        type.getMethod("updateWornSuit").invoke(unit);
        if (type.getMethod("getWornSuit").invoke(unit) == null) return null;
        if (fieldId != null) unit.getEntityData().setString("jarvis_legion_field", fieldId);
        if (hangarId != null) {
            unit.getEntityData().setString("jarvis_hangar_id", hangarId);
            unit.getEntityData().setString("jarvis_hangar_owner", owner.getUniqueID().toString());
            unit.getEntityData().setInteger("jarvis_hangar_index", index);
        }
        unit.getEntityData().setBoolean("jarvis_legion_unit", true);
        unit.noClip = false;
        unit.setHealth(unit.getMaxHealth());
        unit.setLocationAndAngles(x, y, z, unit.rotationYaw, unit.rotationPitch);
        setFlying(unit, false);
        return unit;
    }

    static Item[] armorItems() throws Exception {
        Class<?> items = Class.forName("com.fiskmods.heroes.common.item.ModItems");
        Field field = items.getField("heroArmor");
        Object value = field.get(null);
        if (!(value instanceof Object[])) return new Item[0];
        Object[] pieces = (Object[]) value;
        Item[] result = new Item[pieces.length];
        for (int i = 0; i < pieces.length; i++) if (pieces[i] instanceof Item) result[i] = (Item) pieces[i];
        return result;
    }

    static void preventArmorDrops(EntityLiving unit) {
        for (Class<?> type = unit.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (field.getType() != float[].class) continue;
                try {
                    field.setAccessible(true);
                    float[] chances = (float[]) field.get(unit);
                    if (chances != null && chances.length == 5) {
                        java.util.Arrays.fill(chances, 0.0F);
                        return;
                    }
                } catch (Exception ignored) { }
            }
        }
    }

    static void setFlying(EntityLivingBase entity, boolean flying) {
        if (entity == null) return;
        resolveFlightAccess();
        if (flyingAccess != null) flyingAccess.setIfChanged(entity, Boolean.valueOf(flying));
    }

    static boolean isFlying(EntityLivingBase entity) {
        if (entity == null) return false;
        resolveFlightAccess();
        if (flyingAccess == null) return false;
        return Boolean.TRUE.equals(flyingAccess.get(entity));
    }

    private static synchronized void resolveFlightAccess() {
        if (flightAccessResolved) return;
        flightAccessResolved = true;
        try {
            Class<?> vars = Class.forName("com.fiskmods.heroes.common.data.var.Vars");
            flyingAccess = DataVarAccess.create(vars.getField("FLYING").get(null));
        } catch (Exception ignored) { flyingAccess = null; }
    }

    /**
     * Hands movement and target choice of a hangar unit to LegionHangarService.
     * Fisk 2.4.0 has no server-side "sentry mode" switch for EntityIronMan: its
     * follow, wander and target tasks always run. Left in place they move the
     * suit and pick targets on their own, fighting the hangar controller
     * (random wandering, every unit chasing every mob, units drifting away from
     * a docked solo suit). The ranged/melee attack and swimming tasks stay: they
     * only act on the attack target this mod assigns.
     */
    static void takeOverNativeAI(EntityLiving unit) {
        if (unit == null) return;
        if (unit.tasks != null) {
            List<EntityAIBase> remove = new ArrayList<EntityAIBase>();
            for (Object entry : unit.tasks.taskEntries) {
                if (!(entry instanceof EntityAITasks.EntityAITaskEntry)) continue;
                EntityAITasks.EntityAITaskEntry task = (EntityAITasks.EntityAITaskEntry) entry;
                if (task.action == null) continue;
                String name = task.action.getClass().getName();
                if ("com.fiskmods.heroes.common.entity.ai.EntityAIFollowOwner2".equals(name)
                        || "com.fiskmods.heroes.common.entity.ai.EntityAIIronManWander".equals(name))
                    remove.add(task.action);
            }
            for (EntityAIBase task : remove) unit.tasks.removeTask(task);
        }
        if (unit.targetTasks != null) {
            List<EntityAIBase> remove = new ArrayList<EntityAIBase>();
            for (Object entry : unit.targetTasks.taskEntries) {
                if (entry instanceof EntityAITasks.EntityAITaskEntry
                        && ((EntityAITasks.EntityAITaskEntry) entry).action != null)
                    remove.add(((EntityAITasks.EntityAITaskEntry) entry).action);
            }
            for (EntityAIBase task : remove) unit.targetTasks.removeTask(task);
        }
    }

    private static final class DataVarAccess {
        final Object key;
        final Method getter, setter;

        private DataVarAccess(Object key, Method getter, Method setter) {
            this.key = key; this.getter = getter; this.setter = setter;
        }

        static DataVarAccess create(Object key) {
            if (key == null) return null;
            Method getter = null, setter = null;
            for (Method method : key.getClass().getMethods()) {
                Class<?>[] params = method.getParameterTypes();
                if ("get".equals(method.getName()) && params.length == 1
                        && Entity.class.isAssignableFrom(params[0])) getter = method;
                if ("set".equals(method.getName()) && params.length == 2
                        && Entity.class.isAssignableFrom(params[0])) setter = method;
            }
            if (getter == null || setter == null) return null;
            return new DataVarAccess(key, getter, setter);
        }

        Object get(EntityLivingBase entity) {
            try { return getter.invoke(key, entity); }
            catch (Exception ignored) { return null; }
        }

        void setIfChanged(EntityLivingBase entity, Object value) {
            Object current = get(entity);
            if (value.equals(current)) return;
            try {
                // DataVar.set only stores the value server-side and returns a
                // DataResult; Fisk's own code calls sync() on it to send the new
                // state to clients. Without it, clients never see FLYING and
                // render no thrusters or flight pose.
                Object result = setter.invoke(key, entity, value);
                if (result != null) {
                    Method sync = result.getClass().getMethod("sync");
                    sync.setAccessible(true);
                    sync.invoke(result);
                }
            } catch (Exception ignored) { }
        }
    }

    private static void moveToFormation(EntityLiving unit, EntityPlayerMP target, int index, double speed) {
        double angle = Math.PI * 2.0D * index / SUITS.length;
        double x = target.posX + Math.cos(angle) * FORMATION_RADIUS;
        double y = Math.min(249.0D, target.posY + FORMATION_HEIGHT + ((index & 1) == 0 ? FORMATION_HEIGHT_OFFSET : 0.0D));
        double z = target.posZ + Math.sin(angle) * FORMATION_RADIUS;
        double dx = x - unit.posX, dy = y - unit.posY, dz = z - unit.posZ;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (distance <= 0.12D) {
            unit.setPosition(x, y, z);
            unit.motionX = unit.motionY = unit.motionZ = 0.0D;
        } else if (speed > 0.0D) {
            double step = Math.min(distance, Math.min(0.5D, Math.max(0.04D, distance * 0.16D)));
            unit.setPosition(unit.posX + dx / distance * step, unit.posY + dy / distance * step,
                    unit.posZ + dz / distance * step);
            unit.motionX = unit.motionY = unit.motionZ = 0.0D;
        }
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

    private static String key(World world, ForceField field) { return world.provider.dimensionId + ":" + field.id; }
    private static String safeMessage(Exception e) {
        String message = e.getMessage();
        if (message == null || message.trim().isEmpty()) return e.getClass().getSimpleName();
        String cleaned = message.replaceAll("[^A-Za-z0-9:_ -]", "");
        return cleaned.substring(0, Math.min(100, cleaned.length()));
    }

    private enum State { WAITING_AUDIO, SPAWN_DELAY, APPROACH, WARNING, ATTACK, RETREAT }

    private static final class Encounter {
        final String key;
        final ForceField field;
        final EntityPlayerMP target;
        final List<EntityLiving> units = new ArrayList<EntityLiving>(SUITS.length);
        State state = State.WAITING_AUDIO;
        final long requestedAtMillis;
        long accessAudioDeadline;
        long spawnAt;
        long warningUntil;
        int retreatTicks;
        double retreatSpeed;
        final double[] approachSpeeds = new double[SUITS.length];
        String finishMessage;

        Encounter(String key, ForceField field, EntityPlayerMP target, long now) {
            this.key = key; this.field = field; this.target = target;
            this.requestedAtMillis = System.currentTimeMillis();
            this.accessAudioDeadline = now + 300L;
        }

        boolean arrived() {
            for (int i = 0; i < units.size(); i++) {
                EntityLiving unit = units.get(i);
                double angle = Math.PI * 2.0D * i / units.size();
                double x = target.posX + Math.cos(angle) * FORMATION_RADIUS;
                double y = Math.min(249.0D, target.posY + FORMATION_HEIGHT + ((i & 1) == 0 ? FORMATION_HEIGHT_OFFSET : 0.0D));
                double z = target.posZ + Math.sin(angle) * FORMATION_RADIUS;
                if (unit.isDead || unit.getDistanceSq(x, y, z) > 0.45D) return false;
            }
            return true;
        }

        void moveToFormation(EntityLiving unit, int index) {
            double angle = Math.PI * 2.0D * index / units.size();
            double x = target.posX + Math.cos(angle) * FORMATION_RADIUS;
            double y = Math.min(249.0D, target.posY + FORMATION_HEIGHT + ((index & 1) == 0 ? FORMATION_HEIGHT_OFFSET : 0.0D));
            double z = target.posZ + Math.sin(angle) * FORMATION_RADIUS;
            double dx = x - unit.posX, dy = y - unit.posY, dz = z - unit.posZ;
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double desired = Math.min(0.5D, distance * 0.16D);
            approachSpeeds[index] += Math.max(-0.04D, Math.min(0.04D, desired - approachSpeeds[index]));
            IronLegionResponse.moveToFormation(unit, target, index, approachSpeeds[index]);
        }

        void retreat(String message) {
            if (state == State.RETREAT) return;
            state = State.RETREAT;
            retreatTicks = 0;
            retreatSpeed = 0.0D;
            finishMessage = message;
            ForceFieldServerEvents.logOwner(target.worldObj, field, message);
        }
    }
}

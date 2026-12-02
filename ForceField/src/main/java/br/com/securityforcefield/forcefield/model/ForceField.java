package br.com.securityforcefield.forcefield.model;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityEnderPearl;
import net.minecraft.entity.item.EntityMinecartTNT;
import net.minecraft.entity.item.EntityTNTPrimed;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.entity.projectile.EntityFireball;
import net.minecraft.entity.projectile.EntityPotion;
import net.minecraft.nbt.NBTTagCompound;

import java.util.Locale;
import java.util.UUID;

public final class ForceField {
    public static final int SPHERE = 0;
    public static final int CUBE = 1;
    public static final int CYLINDER = 2;
    public static final int APPEARANCE_DEFAULT = 0;
    public static final int APPEARANCE_INVISIBLE = 1;
    public static final int APPEARANCE_GLASS = 2;
    public static final int APPEARANCE_CUSTOM = 3;
    public static final int MAX_RADIUS = 128;
    public static final double LETHAL_DAMAGE = 100000000.0D;

    public String id = UUID.randomUUID().toString();
    public String ownerUuid = "";
    public boolean lite;
    public int dimension;
    public int controllerX;
    public int controllerY;
    public int controllerZ;
    public double centerX;
    public double centerY;
    public double centerZ;
    public boolean active;
    public int shape = SPHERE;
    public int radius = 64;
    public double damage = 4.0D;
    public boolean blockHostile = true;
    public boolean blockPassive = false;
    public boolean blockPlayers = true;
    public boolean blockOther = true;
    public int appearance = APPEARANCE_DEFAULT;
    public String customBlock = "minecraft:glass";
    public String allowlist = "";

    public ForceField() { }

    public ForceField(String ownerUuid, int dimension, int x, int y, int z) {
        this.ownerUuid = ownerUuid;
        this.dimension = dimension;
        this.controllerX = x;
        this.controllerY = y;
        this.controllerZ = z;
        this.centerX = x + 0.5D;
        this.centerY = y + 0.5D;
        this.centerZ = z + 0.5D;
    }

    public ForceField copy() {
        ForceField copy = new ForceField();
        copy.id = id;
        copy.ownerUuid = ownerUuid;
        copy.lite = lite;
        copy.dimension = dimension;
        copy.controllerX = controllerX;
        copy.controllerY = controllerY;
        copy.controllerZ = controllerZ;
        copy.centerX = centerX;
        copy.centerY = centerY;
        copy.centerZ = centerZ;
        copy.active = active;
        copy.shape = shape;
        copy.radius = radius;
        copy.damage = damage;
        copy.blockHostile = blockHostile;
        copy.blockPassive = blockPassive;
        copy.blockPlayers = blockPlayers;
        copy.blockOther = blockOther;
        copy.appearance = appearance;
        copy.customBlock = customBlock;
        copy.allowlist = allowlist;
        return copy;
    }

    public NBTTagCompound toNBT() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("id", id);
        tag.setString("owner", ownerUuid);
        tag.setBoolean("lite", lite);
        tag.setInteger("dimension", dimension);
        tag.setInteger("controllerX", controllerX);
        tag.setInteger("controllerY", controllerY);
        tag.setInteger("controllerZ", controllerZ);
        tag.setDouble("centerX", centerX);
        tag.setDouble("centerY", centerY);
        tag.setDouble("centerZ", centerZ);
        tag.setBoolean("active", active);
        tag.setInteger("shape", shape);
        tag.setInteger("radius", radius);
        tag.setDouble("damage", damage);
        tag.setBoolean("hostile", blockHostile);
        tag.setBoolean("passive", blockPassive);
        tag.setBoolean("players", blockPlayers);
        tag.setBoolean("other", blockOther);
        tag.setInteger("appearance", appearance);
        tag.setString("customBlock", customBlock);
        tag.setString("allowlist", allowlist);
        return tag;
    }

    public static ForceField fromNBT(NBTTagCompound tag) {
        ForceField field = new ForceField();
        field.id = tag.getString("id");
        field.ownerUuid = tag.getString("owner");
        field.lite = tag.getBoolean("lite");
        field.dimension = tag.getInteger("dimension");
        field.controllerX = tag.getInteger("controllerX");
        field.controllerY = tag.getInteger("controllerY");
        field.controllerZ = tag.getInteger("controllerZ");
        field.centerX = tag.getDouble("centerX");
        field.centerY = tag.getDouble("centerY");
        field.centerZ = tag.getDouble("centerZ");
        field.active = tag.getBoolean("active");
        field.shape = clamp(tag.getInteger("shape"), SPHERE, CYLINDER);
        field.radius = clamp(tag.getInteger("radius"), 1, MAX_RADIUS);
        field.damage = clamp(tag.getDouble("damage"), 0.0D, LETHAL_DAMAGE);
        field.blockHostile = tag.getBoolean("hostile");
        field.blockPassive = tag.getBoolean("passive");
        field.blockPlayers = tag.getBoolean("players");
        field.blockOther = tag.getBoolean("other");
        field.appearance = clamp(tag.getInteger("appearance"), APPEARANCE_DEFAULT, APPEARANCE_CUSTOM);
        field.customBlock = safeText(tag.getString("customBlock"), 128);
        field.allowlist = safeText(tag.getString("allowlist"), 2048);
        return field;
    }

    public void applySettings(NBTTagCompound tag) {
        active = tag.getBoolean("active");
        shape = clamp(tag.getInteger("shape"), SPHERE, CYLINDER);
        radius = clamp(tag.getInteger("radius"), 1, MAX_RADIUS);
        damage = clamp(tag.getDouble("damage"), 0.0D, LETHAL_DAMAGE);
        blockHostile = tag.getBoolean("hostile");
        blockPassive = tag.getBoolean("passive");
        blockPlayers = tag.getBoolean("players");
        blockOther = tag.getBoolean("other");
        appearance = clamp(tag.getInteger("appearance"), APPEARANCE_DEFAULT, APPEARANCE_CUSTOM);
        customBlock = safeText(tag.getString("customBlock"), 128);
        allowlist = safeText(tag.getString("allowlist"), 2048);
    }

    public boolean isForController(int x, int y, int z, int dimensionId) {
        return dimension == dimensionId && controllerX == x && controllerY == y && controllerZ == z;
    }

    public boolean contains(double x, double y, double z) {
        double dx = Math.abs(x - centerX);
        double dy = Math.abs(y - centerY);
        double dz = Math.abs(z - centerZ);
        if (shape == CUBE) return Math.max(dx, Math.max(dy, dz)) <= radius;
        if (shape == CYLINDER) return dx * dx + dz * dz <= radius * radius && dy <= radius;
        return dx * dx + dy * dy + dz * dz <= radius * radius;
    }

    public double signedDistance(double x, double y, double z) {
        double dx = Math.abs(x - centerX);
        double dy = Math.abs(y - centerY);
        double dz = Math.abs(z - centerZ);
        if (shape == CUBE) return Math.max(dx, Math.max(dy, dz)) - radius;
        if (shape == CYLINDER) {
            double qx = Math.sqrt(dx * dx + dz * dz) - radius;
            double qy = dy - radius;
            double outside = Math.sqrt(Math.max(qx, 0.0D) * Math.max(qx, 0.0D) + Math.max(qy, 0.0D) * Math.max(qy, 0.0D));
            return outside + Math.min(Math.max(qx, qy), 0.0D);
        }
        return Math.sqrt(dx * dx + dy * dy + dz * dz) - radius;
    }

    public boolean isSurfaceCell(int x, int y, int z) {
        double x0 = x + 0.5D;
        double y0 = y + 0.5D;
        double z0 = z + 0.5D;
        double dx = Math.abs(x0 - centerX);
        double dy = Math.abs(y0 - centerY);
        double dz = Math.abs(z0 - centerZ);
        if (shape == CUBE) return Math.abs(Math.max(dx, Math.max(dy, dz)) - radius) <= 0.75D;
        if (shape == CYLINDER) {
            double radial = Math.sqrt(dx * dx + dz * dz);
            return (Math.abs(radial - radius) <= 0.75D && dy <= radius + 0.5D)
                    || (Math.abs(dy - radius) <= 0.75D && radial <= radius + 0.5D);
        }
        return Math.abs(Math.sqrt(dx * dx + dy * dy + dz * dz) - radius) <= 0.75D;
    }

    public boolean segmentCrosses(double x1, double y1, double z1, double x2, double y2, double z2) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double dz = z2 - z1;
        boolean startInside = contains(x1, y1, z1);
        boolean endInside = contains(x2, y2, z2);
        if (startInside != endInside) return true;
        if (startInside) return false;

        if (shape == CUBE) return segmentIntersectsCube(x1, y1, z1, dx, dy, dz);
        if (shape == CYLINDER) return segmentIntersectsCylinder(x1, y1, z1, dx, dy, dz);

        double lengthSquared = dx * dx + dy * dy + dz * dz;
        if (lengthSquared == 0.0D) return false;
        double t = ((centerX - x1) * dx + (centerY - y1) * dy + (centerZ - z1) * dz) / lengthSquared;
        t = Math.max(0.0D, Math.min(1.0D, t));
        double closestX = x1 + t * dx - centerX;
        double closestY = y1 + t * dy - centerY;
        double closestZ = z1 + t * dz - centerZ;
        return closestX * closestX + closestY * closestY + closestZ * closestZ <= radius * (double) radius;
    }

    private boolean segmentIntersectsCube(double x, double y, double z, double dx, double dy, double dz) {
        double entry = 0.0D;
        double exit = 1.0D;
        double[] start = {x - centerX, y - centerY, z - centerZ};
        double[] delta = {dx, dy, dz};
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(delta[axis]) < 1.0E-12D) {
                if (start[axis] < -radius || start[axis] > radius) return false;
                continue;
            }
            double first = (-radius - start[axis]) / delta[axis];
            double second = (radius - start[axis]) / delta[axis];
            if (first > second) { double swap = first; first = second; second = swap; }
            entry = Math.max(entry, first);
            exit = Math.min(exit, second);
            if (entry > exit) return false;
        }
        return true;
    }

    private boolean segmentIntersectsCylinder(double x, double y, double z, double dx, double dy, double dz) {
        double entry = 0.0D;
        double exit = 1.0D;
        double ox = x - centerX;
        double oz = z - centerZ;
        double a = dx * dx + dz * dz;
        double b = 2.0D * (ox * dx + oz * dz);
        double c = ox * ox + oz * oz - radius * (double) radius;
        if (a < 1.0E-12D) {
            if (c > 0.0D) return false;
        } else {
            double discriminant = b * b - 4.0D * a * c;
            if (discriminant < 0.0D) return false;
            double root = Math.sqrt(discriminant);
            double first = (-b - root) / (2.0D * a);
            double second = (-b + root) / (2.0D * a);
            entry = Math.max(entry, first);
            exit = Math.min(exit, second);
        }

        double oy = y - centerY;
        if (Math.abs(dy) < 1.0E-12D) {
            if (Math.abs(oy) > radius) return false;
        } else {
            double first = (-radius - oy) / dy;
            double second = (radius - oy) / dy;
            if (first > second) { double swap = first; first = second; second = swap; }
            entry = Math.max(entry, first);
            exit = Math.min(exit, second);
        }
        return entry <= exit && exit >= 0.0D && entry <= 1.0D;
    }

    public boolean isAuthorized(Entity entity) {
        if (entity instanceof EntityPlayer && ownerUuid.equals(((EntityPlayer) entity).getUniqueID().toString())) return true;
        if (allowlist == null || allowlist.trim().isEmpty()) return false;
        String playerUuid = entity instanceof EntityPlayer ? ((EntityPlayer) entity).getUniqueID().toString().toLowerCase(Locale.ROOT) : "";
        String playerName = entity instanceof EntityPlayer ? ((EntityPlayer) entity).getCommandSenderName().toLowerCase(Locale.ROOT) : "";
        String entityName = EntityList.getEntityString(entity);
        if (entityName == null) entityName = entity.getClass().getName();
        entityName = entityName.toLowerCase(Locale.ROOT);
        String className = entity.getClass().getName().toLowerCase(Locale.ROOT);
        String[] entries = allowlist.split("[;,\\n\\r]+");
        for (String raw : entries) {
            String entry = raw.trim().toLowerCase(Locale.ROOT);
            if (entry.isEmpty()) continue;
            if (entry.startsWith("player:") && playerName.equals(entry.substring(7).trim())) return true;
            if (entry.startsWith("uuid:") && playerUuid.equals(entry.substring(5).trim())) return true;
            if (entry.startsWith("entity:") && entityName.equals(entry.substring(7).trim())) return true;
            if (entry.startsWith("class:") && className.equals(entry.substring(6).trim())) return true;
            if (playerUuid.equals(entry) || playerName.equals(entry) || entityName.equals(entry) || className.equals(entry)) return true;
        }
        return false;
    }

    public boolean isOwner(Entity entity) {
        return entity instanceof EntityPlayer && ownerUuid.equals(((EntityPlayer) entity).getUniqueID().toString());
    }

    public boolean blocks(Entity entity) {
        // Vanilla and other mods sometimes query block collision without an entity
        // context. Treat that as an ordinary blocked collision instead of dereferencing null.
        if (entity == null) return true;
        if (entity.getEntityData().getBoolean("jarvis_legion_unit")) return false;
        if (isAuthorized(entity)) return false;
        if (entity instanceof EntityPlayer) return blockPlayers;
        if (entity instanceof EntityLivingBase) return entity instanceof IMob ? blockHostile : blockPassive;
        return blockOther && isDangerousEntity(entity);
    }

    private static boolean isDangerousEntity(Entity entity) {
        return entity instanceof EntityTNTPrimed || entity instanceof EntityMinecartTNT
                || entity instanceof EntityFireball || entity instanceof EntityArrow
                || entity instanceof EntityPotion || entity instanceof EntityEnderPearl;
    }

    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }
    private static double clamp(double value, double min, double max) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return min;
        return Math.max(min, Math.min(max, value));
    }
    private static String safeText(String value, int max) {
        if (value == null) return "";
        value = value.replace('\u0000', ' ').trim();
        return value.length() > max ? value.substring(0, max) : value;
    }
}

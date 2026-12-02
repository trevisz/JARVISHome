package br.com.securityforcefield.forcefield.model;

import br.com.securityforcefield.forcefield.ForceFieldMod;
import br.com.securityforcefield.forcefield.block.BlockController;
import br.com.securityforcefield.forcefield.events.ForceFieldServerEvents;
import br.com.securityforcefield.forcefield.network.ForceFieldNetwork;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.WorldSavedData;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

public final class ForceFieldData extends WorldSavedData {
    private static final String DATA_NAME = "forcefield_data_v1";
    private final List<ForceField> fields = new ArrayList<ForceField>();
    private final Queue<String> pendingRebuilds = new ArrayDeque<String>();
    private final Map<String, RebuildChunk> pendingByChunk = new HashMap<String, RebuildChunk>();

    public ForceFieldData() { super(DATA_NAME); }
    public ForceFieldData(String name) { super(name); }

    public static ForceFieldData get(World world) {
        MapStorage storage = world.mapStorage;
        ForceFieldData data = (ForceFieldData) storage.loadData(ForceFieldData.class, DATA_NAME);
        if (data == null) {
            data = new ForceFieldData();
            storage.setData(DATA_NAME, data);
        }
        return data;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        fields.clear();
        NBTTagList list = tag.getTagList("fields", 10);
        for (int i = 0; i < list.tagCount(); i++) fields.add(ForceField.fromNBT(list.getCompoundTagAt(i)));
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        NBTTagList list = new NBTTagList();
        for (ForceField field : fields) list.appendTag(field.toNBT());
        tag.setTag("fields", list);
    }

    public List<ForceField> all() { return Collections.unmodifiableList(fields); }

    public List<ForceField> activeInDimension(int dimension) {
        List<ForceField> result = new ArrayList<ForceField>();
        for (ForceField field : fields) if (field.active && field.dimension == dimension) result.add(field);
        return result;
    }

    public ForceField byId(String id) {
        for (ForceField field : fields) if (field.id.equals(id)) return field;
        return null;
    }

    public ForceField atController(int x, int y, int z, int dimension) {
        for (ForceField field : fields) if (field.isForController(x, y, z, dimension)) return field;
        return null;
    }

    public ForceField createOrGet(EntityPlayer owner, int x, int y, int z) {
        return createOrGet(owner, x, y, z, false);
    }

    public ForceField createOrGet(EntityPlayer owner, int x, int y, int z, boolean lite) {
        int dimension = owner.worldObj.provider.dimensionId;
        ForceField field = atController(x, y, z, dimension);
        if (field == null) {
            field = new ForceField(owner.getUniqueID().toString(), dimension, x, y, z);
            field.lite = lite;
            fields.add(field);
            markDirty();
        }
        return field;
    }

    public ForceField registerPlacedBy(EntityPlayer placer, int x, int y, int z) {
        return registerPlacedBy(placer, x, y, z, false);
    }

    public ForceField registerPlacedBy(EntityPlayer placer, int x, int y, int z, boolean lite) {
        ForceField field = atController(x, y, z, placer.worldObj.provider.dimensionId);
        if (field == null) return createOrGet(placer, x, y, z, lite);
        if (!field.active) {
            boolean changed = false;
            if (!field.isOwner(placer)) {
                field.ownerUuid = placer.getUniqueID().toString();
                changed = true;
            }
            if (field.lite != lite) {
                field.lite = lite;
                changed = true;
            }
            if (changed) {
                markDirty();
                ForceFieldNetwork.broadcastState(field);
            }
        }
        syncControllerIcon(placer.worldObj, field);
        return field;
    }

    public boolean canEdit(ForceField field, EntityPlayer player) {
        return field != null && field.isOwner(player);
    }

    public ForceField update(World world, String id, NBTTagCompound settings) {
        ForceField oldField = byId(id);
        if (oldField == null) return null;
        ForceField before = oldField.copy();
        oldField.applySettings(settings);
        syncControllerIcon(world, oldField);
        rebuild(world, before, oldField);
        markDirty();
        ForceFieldNetwork.broadcastState(oldField);
        if (before.active != oldField.active) {
            ForceFieldServerEvents.logOwner(world, oldField, oldField.active
                    ? "Senhor, o perímetro foi ativado. Estou monitorando a área."
                    : "Senhor, o perímetro foi desativado.");
            if (!oldField.active) ForceFieldServerEvents.clearPresence(oldField.id);
        }
        return oldField;
    }

    public void disableController(World world, int x, int y, int z) {
        ForceField field = atController(x, y, z, world.provider.dimensionId);
        if (field == null || !field.active) return;
        ForceField before = field.copy();
        field.active = false;
        syncControllerIcon(world, field);
        rebuild(world, before, field);
        markDirty();
        ForceFieldNetwork.broadcastState(field);
        ForceFieldServerEvents.logOwner(world, field, "Senhor, o projetor foi removido e o perímetro desativado.");
        ForceFieldServerEvents.clearPresence(field.id);
    }

    public void syncControllerIcon(World world, ForceField field) {
        if (world == null || world.isRemote || field == null || !world.blockExists(
                field.controllerX, field.controllerY, field.controllerZ)) return;
        if (!(world.getBlock(field.controllerX, field.controllerY, field.controllerZ) instanceof BlockController)) return;
        int metadata = field.active ? 1 : 0;
        if (world.getBlockMetadata(field.controllerX, field.controllerY, field.controllerZ) != metadata) {
            world.setBlockMetadataWithNotify(field.controllerX, field.controllerY, field.controllerZ, metadata, 3);
        }
    }

    public ForceField blockingField(int x, int y, int z, int dimension, Entity entity) {
        for (ForceField field : fields) {
            if (field.active && field.dimension == dimension && field.isSurfaceCell(x, y, z) && field.blocks(entity)) return field;
        }
        return null;
    }

    public ForceField surfaceField(int x, int y, int z, int dimension) {
        for (ForceField field : fields) if (field.active && field.dimension == dimension && field.isSurfaceCell(x, y, z)) return field;
        return null;
    }

    public boolean protectsBlock(int x, int y, int z, int dimension, Entity actor) {
        for (ForceField field : fields) {
            if (field.active && field.dimension == dimension && field.isSurfaceCell(x, y, z)
                    && (actor == null || !field.isAuthorized(actor))) return true;
        }
        return false;
    }

    public boolean segmentCrosses(World world, Entity entity, double x, double y, double z) {
        double ey = entity.posY + Math.max(0.1D, entity.height * 0.5D);
        return segmentCrossesFrom(world, entity, entity.posX, ey, entity.posZ, x, y, z);
    }

    public boolean segmentCrossesFrom(World world, Entity entity, double x1, double y1, double z1,
                                     double x2, double y2, double z2) {
        for (ForceField field : fields) {
            if (field.active && field.dimension == world.provider.dimensionId && field.blocks(entity)
                    && field.segmentCrosses(x1, y1, z1, x2, y2, z2)) return true;
        }
        return false;
    }

    public boolean insideOrTouchingBlockedField(World world, Entity entity) {
        double ey = entity.posY + Math.max(0.1D, entity.height * 0.5D);
        for (ForceField field : fields) {
            if (field.active && field.dimension == world.provider.dimensionId && field.blocks(entity)
                    && (field.contains(entity.posX, ey, entity.posZ)
                    || Math.abs(field.signedDistance(entity.posX, ey, entity.posZ)) < 1.25D)) return true;
        }
        return false;
    }

    public void rebuild(World world, ForceField before, ForceField after) {
        if (before == null && after == null) return;
        if ((before == null || !before.active) && (after == null || !after.active)) return;
        if (before != null && after != null && before.active && after.active
                && before.dimension == after.dimension && before.radius == after.radius
                && before.shape == after.shape && before.appearance == after.appearance
                && before.centerX == after.centerX && before.centerY == after.centerY && before.centerZ == after.centerZ) return;
        ForceField beforeCopy = before == null ? null : before.copy();
        ForceField afterCopy = after == null ? null : after.copy();
        Set<Long> chunks = new HashSet<Long>();
        addChunkRange(chunks, beforeCopy);
        addChunkRange(chunks, afterCopy);
        for (Long key : chunks) {
            int chunkX = (int) (key.longValue() >> 32);
            int chunkZ = (int) key.longValue();
            String taskKey = taskKey(world.provider.dimensionId, chunkX, chunkZ, afterCopy != null ? afterCopy.id : beforeCopy.id);
            RebuildChunk pending = pendingByChunk.get(taskKey);
            if (pending == null) {
                pendingByChunk.put(taskKey, new RebuildChunk(world.provider.dimensionId, chunkX, chunkZ, beforeCopy, afterCopy));
                pendingRebuilds.add(taskKey);
            } else {
                pendingByChunk.put(taskKey, new RebuildChunk(world.provider.dimensionId, chunkX, chunkZ, pending.before, afterCopy));
            }
        }
    }

    public void processPendingRebuilds(World world, int maxChunks) {
        int remaining = pendingRebuilds.size();
        int processed = 0;
        while (processed < maxChunks && remaining-- > 0 && !pendingRebuilds.isEmpty()) {
            String taskKey = pendingRebuilds.poll();
            RebuildChunk task = pendingByChunk.get(taskKey);
            if (task == null) continue;
            if (task.dimension != world.provider.dimensionId
                    || !world.blockExists((task.chunkX << 4) + 8, 64, (task.chunkZ << 4) + 8)) {
                pendingRebuilds.add(taskKey);
                continue;
            }
            pendingByChunk.remove(taskKey);
            rebuildChunk(world, task);
            processed++;
        }
    }

    private void rebuildChunk(final World world, final RebuildChunk task) {
        final String fieldId = task.after != null ? task.after.id : task.before.id;
        if (task.before != null && task.before.active) {
            visitSurfaceChunk(world, task.before, task.chunkX, task.chunkZ, new CellAction() {
                @Override public void visit(int x, int y, int z) {
                    if (world.getBlock(x, y, z) == ForceFieldMod.barrierBlock
                            && !neededByOtherField(x, y, z, fieldId)) world.setBlockToAir(x, y, z);
                }
            });
        }
        if (task.after != null && task.after.active) {
            visitSurfaceChunk(world, task.after, task.chunkX, task.chunkZ, new CellAction() {
                @Override public void visit(int x, int y, int z) {
                    if (world.isAirBlock(x, y, z)) {
                        world.setBlock(x, y, z, ForceFieldMod.barrierBlock, task.after.appearance, 2);
                    } else if (world.getBlock(x, y, z) == ForceFieldMod.barrierBlock) {
                        world.setBlock(x, y, z, ForceFieldMod.barrierBlock, task.after.appearance, 2);
                    }
                }
            });
        }
    }

    public void reconcileChunk(final World world, final int chunkX, final int chunkZ) {
        int pendingCount = pendingRebuilds.size();
        while (pendingCount-- > 0 && !pendingRebuilds.isEmpty()) {
            String taskKey = pendingRebuilds.poll();
            RebuildChunk task = pendingByChunk.get(taskKey);
            if (task == null) continue;
            if (task.dimension == world.provider.dimensionId && task.chunkX == chunkX && task.chunkZ == chunkZ) {
                pendingByChunk.remove(taskKey);
                rebuildChunk(world, task);
            } else pendingRebuilds.add(taskKey);
        }
        for (final ForceField field : fields) {
            if (field.dimension != world.provider.dimensionId) continue;
            visitSurfaceChunk(world, field, chunkX, chunkZ, new CellAction() {
                @Override public void visit(int x, int y, int z) {
                    if (field.active) {
                        if (world.isAirBlock(x, y, z) || world.getBlock(x, y, z) == ForceFieldMod.barrierBlock) {
                            world.setBlock(x, y, z, ForceFieldMod.barrierBlock, field.appearance, 2);
                        }
                    } else if (world.getBlock(x, y, z) == ForceFieldMod.barrierBlock
                            && !neededByOtherField(x, y, z, field.id)) {
                        world.setBlockToAir(x, y, z);
                    }
                }
            });
        }
    }

    private boolean neededByOtherField(int x, int y, int z, String excludedId) {
        for (ForceField field : fields) {
            if (field.active && !field.id.equals(excludedId) && field.isSurfaceCell(x, y, z)) return true;
        }
        return false;
    }

    private static void visitSurfaceChunk(World world, ForceField field, int chunkX, int chunkZ, CellAction action) {
        int chunkMinX = chunkX << 4;
        int chunkMinZ = chunkZ << 4;
        int minX = Math.max(chunkMinX, (int) Math.floor(field.centerX - field.radius - 1.0D));
        int maxX = Math.min(chunkMinX + 15, (int) Math.ceil(field.centerX + field.radius + 1.0D));
        int minY = Math.max(1, (int) Math.floor(field.centerY - field.radius - 1.0D));
        int maxY = Math.min(254, (int) Math.ceil(field.centerY + field.radius + 1.0D));
        int minZ = Math.max(chunkMinZ, (int) Math.floor(field.centerZ - field.radius - 1.0D));
        int maxZ = Math.min(chunkMinZ + 15, (int) Math.ceil(field.centerZ + field.radius + 1.0D));
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (field.isSurfaceCell(x, y, z)) action.visit(x, y, z);
                }
            }
        }
    }

    private static void addChunkRange(Set<Long> chunks, ForceField field) {
        if (field == null) return;
        int minX = ((int) Math.floor(field.centerX - field.radius - 1.0D)) >> 4;
        int maxX = ((int) Math.ceil(field.centerX + field.radius + 1.0D)) >> 4;
        int minZ = ((int) Math.floor(field.centerZ - field.radius - 1.0D)) >> 4;
        int maxZ = ((int) Math.ceil(field.centerZ + field.radius + 1.0D)) >> 4;
        for (int chunkX = minX; chunkX <= maxX; chunkX++) {
            for (int chunkZ = minZ; chunkZ <= maxZ; chunkZ++) {
                if (field.shape != ForceField.CUBE) {
                    double nearX = Math.max(chunkX * 16.0D + 0.5D,
                            Math.min(field.centerX, chunkX * 16.0D + 15.5D));
                    double nearZ = Math.max(chunkZ * 16.0D + 0.5D,
                            Math.min(field.centerZ, chunkZ * 16.0D + 15.5D));
                    double dx = nearX - field.centerX, dz = nearZ - field.centerZ;
                    double reach = field.radius + 1.0D;
                    if (dx * dx + dz * dz > reach * reach) continue;
                }
                chunks.add(((long) chunkX << 32) | (chunkZ & 0xffffffffL));
            }
        }
    }

    private static String taskKey(int dimension, int chunkX, int chunkZ, String fieldId) {
        return dimension + ":" + chunkX + ":" + chunkZ + ":" + fieldId;
    }

    private static final class RebuildChunk {
        final int dimension, chunkX, chunkZ;
        final ForceField before, after;
        RebuildChunk(int dimension, int chunkX, int chunkZ, ForceField before, ForceField after) {
            this.dimension = dimension; this.chunkX = chunkX; this.chunkZ = chunkZ;
            this.before = before; this.after = after;
        }
    }

    private interface CellAction { void visit(int x, int y, int z); }
}

package br.com.securityforcefield.forcefield.model;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

public final class LegionHangarData extends WorldSavedData {
    private static final String NAME = "jarvis_legion_hangars_v1";
    private final Map<String, Hangar> hangars = new LinkedHashMap<String, Hangar>();

    public LegionHangarData() { super(NAME); }
    public LegionHangarData(String name) { super(name); }

    public static LegionHangarData get(World world) {
        LegionHangarData data = (LegionHangarData) world.mapStorage.loadData(LegionHangarData.class, NAME);
        if (data == null) {
            data = new LegionHangarData();
            world.mapStorage.setData(NAME, data);
        }
        return data;
    }

    public Hangar get(String id) { return id == null ? null : hangars.get(id); }
    public Collection<Hangar> all() { return hangars.values(); }

    public Hangar byOwner(String ownerUuid) {
        if (ownerUuid == null) return null;
        for (Hangar hangar : hangars.values()) {
            if (ownerUuid.equalsIgnoreCase(hangar.ownerUuid)) return hangar;
        }
        return null;
    }

    public void setActive(Hangar hangar, boolean active) {
        if (hangar == null || hangar.active == active) return;
        hangar.active = active;
        markDirty();
    }

    public void setActiveMask(Hangar hangar, int mask) {
        if (hangar != null && hangar.activeMask != mask) { hangar.activeMask = mask; markDirty(); }
    }

    public void setRestoreMask(Hangar hangar, int mask) {
        if (hangar != null && hangar.restoreMask != mask) { hangar.restoreMask = mask; markDirty(); }
    }

    public void addRestoreMask(Hangar hangar, int mask) {
        if (hangar != null) setRestoreMask(hangar, hangar.restoreMask | mask);
    }

    public void setSoloIndex(Hangar hangar, int index) {
        if (hangar != null && hangar.soloIndex != index) { hangar.soloIndex = index; markDirty(); }
    }

    public Hangar create(String id, String owner, int dimension, int x, int y, int z, int dx, int dz) {
        Hangar hangar = new Hangar(id, owner, dimension, x, y, z, dx, dz);
        hangars.put(id, hangar);
        markDirty();
        return hangar;
    }

    public void remove(Hangar hangar) {
        if (hangar != null && hangars.remove(hangar.id) != null) markDirty();
    }

    @Override public void readFromNBT(NBTTagCompound tag) {
        hangars.clear();
        NBTTagList list = tag.getTagList("hangars", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            Hangar hangar = Hangar.read(list.getCompoundTagAt(i));
            if (!hangar.id.isEmpty() && !hangar.ownerUuid.isEmpty()) hangars.put(hangar.id, hangar);
        }
    }

    @Override public void writeToNBT(NBTTagCompound tag) {
        NBTTagList list = new NBTTagList();
        for (Hangar hangar : hangars.values()) list.appendTag(hangar.write());
        tag.setTag("hangars", list);
    }

    public static final class Hangar {
        public final String id;
        public final String ownerUuid;
        public final int dimension, x, y, z, dx, dz;
        public long lastActionTick;
        public boolean active;
        public int activeMask, restoreMask;
        public int soloIndex = -1;

        private Hangar(String id, String ownerUuid, int dimension, int x, int y, int z, int dx, int dz) {
            this.id = id; this.ownerUuid = ownerUuid; this.dimension = dimension;
            this.x = x; this.y = y; this.z = z; this.dx = dx; this.dz = dz;
        }

        private NBTTagCompound write() {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString("id", id); tag.setString("owner", ownerUuid); tag.setInteger("dimension", dimension);
            tag.setInteger("x", x); tag.setInteger("y", y); tag.setInteger("z", z);
            tag.setInteger("dx", dx); tag.setInteger("dz", dz); tag.setLong("lastAction", lastActionTick);
            tag.setBoolean("active", active);
            tag.setInteger("activeMask", activeMask); tag.setInteger("restoreMask", restoreMask);
            tag.setInteger("soloIndex", soloIndex);
            return tag;
        }

        private static Hangar read(NBTTagCompound tag) {
            Hangar hangar = new Hangar(tag.getString("id"), tag.getString("owner"), tag.getInteger("dimension"),
                    tag.getInteger("x"), tag.getInteger("y"), tag.getInteger("z"),
                    tag.getInteger("dx"), tag.getInteger("dz"));
            hangar.lastActionTick = tag.getLong("lastAction");
            hangar.active = tag.getBoolean("active");
            hangar.activeMask = tag.getInteger("activeMask"); hangar.restoreMask = tag.getInteger("restoreMask");
            hangar.soloIndex = tag.hasKey("soloIndex") ? tag.getInteger("soloIndex") : -1;
            return hangar;
        }

        public int standX(int index) { return x + dx * index * 2; }
        public int standZ(int index) { return z + dz * index * 2; }
    }
}

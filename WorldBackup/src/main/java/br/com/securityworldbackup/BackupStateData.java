package br.com.securityworldbackup;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.WorldSavedData;
import net.minecraft.nbt.NBTTagCompound;

public final class BackupStateData extends WorldSavedData {
    private static final String NAME = "worldbackup_state_v1";
    public boolean enabled;
    public int intervalHours = 12;
    public long lastBackup;
    public long nextBackupAt;

    public BackupStateData() { super(NAME); }
    public BackupStateData(String name) { super(name); }

    public static WorldServer primaryWorld(MinecraftServer server) {
        if (server == null || server.worldServers == null) return null;
        for (WorldServer world : server.worldServers) if (world != null && world.provider.dimensionId == 0) return world;
        for (WorldServer world : server.worldServers) if (world != null) return world;
        return null;
    }

    public static BackupStateData get(MinecraftServer server) {
        WorldServer world = primaryWorld(server);
        if (world == null) return null;
        MapStorage storage = world.mapStorage;
        BackupStateData data = (BackupStateData) storage.loadData(BackupStateData.class, NAME);
        if (data == null) {
            data = new BackupStateData();
            storage.setData(NAME, data);
        }
        return data;
    }

    public void configure(boolean active, int hours) {
        enabled = active;
        intervalHours = Math.max(1, Math.min(720, hours));
        nextBackupAt = enabled ? System.currentTimeMillis() + intervalHours * 60L * 60L * 1000L : 0L;
        markDirty();
    }

    public void completed(long when) {
        lastBackup = when;
        nextBackupAt = enabled ? when + intervalHours * 60L * 60L * 1000L : 0L;
        markDirty();
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        enabled = tag.getBoolean("enabled");
        intervalHours = Math.max(1, Math.min(720, tag.getInteger("intervalHours")));
        lastBackup = tag.getLong("lastBackup");
        nextBackupAt = tag.getLong("nextBackupAt");
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        tag.setBoolean("enabled", enabled);
        tag.setInteger("intervalHours", intervalHours);
        tag.setLong("lastBackup", lastBackup);
        tag.setLong("nextBackupAt", nextBackupAt);
    }
}

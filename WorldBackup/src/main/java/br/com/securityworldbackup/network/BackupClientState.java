package br.com.securityworldbackup.network;

public final class BackupClientState {
    public static volatile boolean enabled;
    public static volatile boolean running;
    public static volatile int intervalHours = 12;
    public static volatile long lastBackup;
    public static volatile String status = "";
    private BackupClientState() { }
}

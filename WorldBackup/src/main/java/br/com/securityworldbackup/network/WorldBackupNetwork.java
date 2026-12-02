package br.com.securityworldbackup.network;

import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import net.minecraft.entity.player.EntityPlayerMP;

public final class WorldBackupNetwork {
    public static SimpleNetworkWrapper CHANNEL;
    private WorldBackupNetwork() { }

    public static void initialize() {
        CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel("worldbackup");
        CHANNEL.registerMessage(BackupStateMessage.Handler.class, BackupStateMessage.class, 0, Side.CLIENT);
        CHANNEL.registerMessage(BackupActionMessage.Handler.class, BackupActionMessage.class, 1, Side.SERVER);
    }

    public static void sendTo(BackupStateMessage message, EntityPlayerMP player) { CHANNEL.sendTo(message, player); }
    public static void broadcast(BackupStateMessage message) { CHANNEL.sendToAll(message); }
}

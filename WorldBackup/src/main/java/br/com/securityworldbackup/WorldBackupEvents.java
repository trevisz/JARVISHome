package br.com.securityworldbackup;

import br.com.securityworldbackup.network.BackupActionMessage;
import br.com.securityworldbackup.network.BackupStateMessage;
import br.com.securityworldbackup.network.WorldBackupNetwork;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;

import java.util.concurrent.ConcurrentLinkedQueue;

public final class WorldBackupEvents {
    private static final ConcurrentLinkedQueue<Action> ACTIONS = new ConcurrentLinkedQueue<Action>();
    private static final WorldBackupEvents INSTANCE = new WorldBackupEvents();

    private WorldBackupEvents() { }

    public static void register() { FMLCommonHandler.instance().bus().register(INSTANCE); }

    public static void enqueue(EntityPlayerMP player, int operation, boolean enabled, int intervalHours) {
        ACTIONS.add(new Action(player, operation, enabled, intervalHours));
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null) return;
        BackupStateData data = BackupStateData.get(server);
        if (data == null) return;

        Action action;
        while ((action = ACTIONS.poll()) != null) {
            EntityPlayerMP player = action.player;
            if (player == null || player.isDead) continue;
            if (action.operation == 0) {
                WorldBackupNetwork.sendTo(new BackupStateMessage(data.enabled, BackupService.isRunning(),
                        data.intervalHours, data.lastBackup, BackupService.status()), player);
            } else if (action.operation == 1) {
                if (!player.canCommandSenderUseCommand(2, "worldbackup")) {
                    player.addChatMessage(new ChatComponentText("§c[Backup] Apenas operadores podem alterar as configurações."));
                    WorldBackupNetwork.sendTo(new BackupStateMessage(data.enabled, BackupService.isRunning(),
                            data.intervalHours, data.lastBackup, BackupService.status()), player);
                    continue;
                }
                data.configure(action.enabled, action.intervalHours);
                BackupService.publish(server, data);
            }
        }

        BackupService.processResults(server, data);
        if (server.getTickCounter() % 20 == 0 && data.enabled && !BackupService.isRunning()
                && data.nextBackupAt > 0L && System.currentTimeMillis() >= data.nextBackupAt) {
            BackupService.start(server, data);
        }
    }

    public static void broadcastChat(MinecraftServer server, String text) {
        if (server == null) return;
        ChatComponentText component = new ChatComponentText(text);
        for (Object player : server.getConfigurationManager().playerEntityList) {
            if (player instanceof EntityPlayerMP) ((EntityPlayerMP) player).addChatMessage(component);
        }
    }

    private static final class Action {
        final EntityPlayerMP player;
        final int operation;
        final boolean enabled;
        final int intervalHours;
        Action(EntityPlayerMP player, int operation, boolean enabled, int intervalHours) {
            this.player = player; this.operation = operation; this.enabled = enabled; this.intervalHours = intervalHours;
        }
    }
}

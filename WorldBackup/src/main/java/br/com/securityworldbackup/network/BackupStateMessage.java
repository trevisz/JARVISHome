package br.com.securityworldbackup.network;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

public final class BackupStateMessage implements IMessage {
    public boolean enabled, running;
    public int intervalHours;
    public long lastBackup;
    public String status = "";

    public BackupStateMessage() { }
    public BackupStateMessage(boolean enabled, boolean running, int intervalHours, long lastBackup, String status) {
        this.enabled = enabled; this.running = running; this.intervalHours = intervalHours;
        this.lastBackup = lastBackup; this.status = status == null ? "" : status;
    }
    @Override public void fromBytes(ByteBuf buffer) {
        enabled = buffer.readBoolean(); running = buffer.readBoolean(); intervalHours = buffer.readInt(); lastBackup = buffer.readLong();
        int size = Math.min(buffer.readUnsignedShort(), 512);
        byte[] bytes = new byte[size]; buffer.readBytes(bytes); status = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
    }
    @Override public void toBytes(ByteBuf buffer) {
        buffer.writeBoolean(enabled); buffer.writeBoolean(running); buffer.writeInt(intervalHours); buffer.writeLong(lastBackup);
        byte[] bytes = status.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int size = Math.min(bytes.length, 512); buffer.writeShort(size); buffer.writeBytes(bytes, 0, size);
    }

    public static final class Handler implements IMessageHandler<BackupStateMessage, IMessage> {
        @Override public IMessage onMessage(BackupStateMessage message, MessageContext context) {
            BackupClientState.enabled = message.enabled;
            BackupClientState.running = message.running;
            BackupClientState.intervalHours = message.intervalHours;
            BackupClientState.lastBackup = message.lastBackup;
            BackupClientState.status = message.status;
            return null;
        }
    }
}

package br.com.securityworldbackup.network;

import br.com.securityworldbackup.WorldBackupEvents;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

public final class BackupActionMessage implements IMessage {
    public int operation;
    public boolean enabled;
    public int intervalHours;
    public BackupActionMessage() { }
    public BackupActionMessage(int operation, boolean enabled, int intervalHours) {
        this.operation = operation; this.enabled = enabled; this.intervalHours = intervalHours;
    }
    @Override public void fromBytes(ByteBuf buffer) { operation = buffer.readByte(); enabled = buffer.readBoolean(); intervalHours = buffer.readInt(); }
    @Override public void toBytes(ByteBuf buffer) { buffer.writeByte(operation); buffer.writeBoolean(enabled); buffer.writeInt(intervalHours); }

    public static final class Handler implements IMessageHandler<BackupActionMessage, IMessage> {
        @Override public IMessage onMessage(BackupActionMessage message, MessageContext context) {
            WorldBackupEvents.enqueue(context.getServerHandler().playerEntity, message.operation,
                    message.enabled, message.intervalHours);
            return null;
        }
    }
}

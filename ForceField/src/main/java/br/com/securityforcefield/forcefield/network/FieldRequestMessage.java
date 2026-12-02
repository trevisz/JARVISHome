package br.com.securityforcefield.forcefield.network;

import br.com.securityforcefield.forcefield.events.ForceFieldServerEvents;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

public final class FieldRequestMessage implements IMessage {
    public int x, y, z;
    public FieldRequestMessage() { }
    public FieldRequestMessage(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }
    @Override public void fromBytes(ByteBuf buffer) { x = buffer.readInt(); y = buffer.readInt(); z = buffer.readInt(); }
    @Override public void toBytes(ByteBuf buffer) { buffer.writeInt(x); buffer.writeInt(y); buffer.writeInt(z); }

    public static final class Handler implements IMessageHandler<FieldRequestMessage, IMessage> {
        @Override public IMessage onMessage(FieldRequestMessage message, MessageContext context) {
            ForceFieldServerEvents.requestState(context.getServerHandler().playerEntity, message.x, message.y, message.z);
            return null;
        }
    }
}

package br.com.securityforcefield.forcefield.network;

import br.com.securityforcefield.forcefield.model.ForceField;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.NBTTagCompound;

public final class FieldStateMessage implements IMessage {
    private NBTTagCompound state;

    public FieldStateMessage() { }
    public FieldStateMessage(ForceField field) { state = field.toNBT(); }

    @Override public void fromBytes(ByteBuf buffer) { state = ByteBufUtils.readTag(buffer); }
    @Override public void toBytes(ByteBuf buffer) { ByteBufUtils.writeTag(buffer, state == null ? new NBTTagCompound() : state); }

    public static final class Handler implements IMessageHandler<FieldStateMessage, IMessage> {
        @Override public IMessage onMessage(FieldStateMessage message, MessageContext context) {
            if (message.state != null) ClientFieldCache.put(ForceField.fromNBT(message.state));
            return null;
        }
    }
}

package br.com.securityforcefield.forcefield.network;

import br.com.securityforcefield.forcefield.events.ForceFieldServerEvents;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.NBTTagCompound;

public final class FieldUpdateMessage implements IMessage {
    private NBTTagCompound settings;
    public FieldUpdateMessage() { }
    public FieldUpdateMessage(NBTTagCompound settings) { this.settings = settings; }
    @Override public void fromBytes(ByteBuf buffer) { settings = ByteBufUtils.readTag(buffer); }
    @Override public void toBytes(ByteBuf buffer) { ByteBufUtils.writeTag(buffer, settings == null ? new NBTTagCompound() : settings); }

    public static final class Handler implements IMessageHandler<FieldUpdateMessage, IMessage> {
        @Override public IMessage onMessage(FieldUpdateMessage message, MessageContext context) {
            if (message.settings != null) ForceFieldServerEvents.update(context.getServerHandler().playerEntity, message.settings);
            return null;
        }
    }
}

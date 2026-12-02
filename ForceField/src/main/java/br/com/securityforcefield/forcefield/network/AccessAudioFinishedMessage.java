package br.com.securityforcefield.forcefield.network;

import br.com.securityforcefield.forcefield.legion.IronLegionResponse;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;

public final class AccessAudioFinishedMessage implements IMessage {
    public AccessAudioFinishedMessage() { }
    @Override public void fromBytes(ByteBuf buffer) { }
    @Override public void toBytes(ByteBuf buffer) { }

    public static final class Handler implements IMessageHandler<AccessAudioFinishedMessage, IMessage> {
        @Override public IMessage onMessage(AccessAudioFinishedMessage message, MessageContext context) {
            EntityPlayerMP player = context.getServerHandler().playerEntity;
            if (player != null) IronLegionResponse.accessAudioFinished(player);
            return null;
        }
    }
}

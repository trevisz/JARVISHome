package br.com.securityforcefield.forcefield.network;

import br.com.securityforcefield.forcefield.ForceFieldMod;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

public final class TargetLockedAudioMessage implements IMessage {
    public TargetLockedAudioMessage() { }
    @Override public void fromBytes(ByteBuf buffer) { }
    @Override public void toBytes(ByteBuf buffer) { }

    public static final class Handler implements IMessageHandler<TargetLockedAudioMessage, IMessage> {
        @Override public IMessage onMessage(TargetLockedAudioMessage message, MessageContext context) {
            ForceFieldMod.proxy.playTargetLockedAudio();
            return null;
        }
    }
}

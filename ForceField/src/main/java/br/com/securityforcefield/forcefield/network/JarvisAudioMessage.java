package br.com.securityforcefield.forcefield.network;

import br.com.securityforcefield.forcefield.ForceFieldMod;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** One positional clip notification, sent only to clients near its speaker. */
public final class JarvisAudioMessage implements IMessage {
    private int clip;
    private double x, y, z;

    public JarvisAudioMessage() { }
    public JarvisAudioMessage(int clip, double x, double y, double z) {
        this.clip = clip; this.x = x; this.y = y; this.z = z;
    }
    @Override public void fromBytes(ByteBuf buffer) {
        clip = buffer.readUnsignedByte();
        x = buffer.readDouble(); y = buffer.readDouble(); z = buffer.readDouble();
    }
    @Override public void toBytes(ByteBuf buffer) {
        buffer.writeByte(clip); buffer.writeDouble(x); buffer.writeDouble(y); buffer.writeDouble(z);
    }

    public static final class Handler implements IMessageHandler<JarvisAudioMessage, IMessage> {
        @Override public IMessage onMessage(JarvisAudioMessage message, MessageContext context) {
            ForceFieldMod.proxy.playLegionAudio(message.clip, message.x, message.y, message.z);
            return null;
        }
    }
}

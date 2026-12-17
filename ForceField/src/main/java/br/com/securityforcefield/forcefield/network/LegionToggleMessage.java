package br.com.securityforcefield.forcefield.network;

import br.com.securityforcefield.forcefield.legion.LegionHangarService;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;

/** Client key presses are only requests; ownership and bracelet checks run on the server thread. */
public final class LegionToggleMessage implements IMessage {
    private boolean solo;
    public LegionToggleMessage() { }
    public LegionToggleMessage(boolean solo) { this.solo = solo; }
    @Override public void fromBytes(ByteBuf buffer) { solo = buffer.readBoolean(); }
    @Override public void toBytes(ByteBuf buffer) { buffer.writeBoolean(solo); }

    public static final class Handler implements IMessageHandler<LegionToggleMessage, IMessage> {
        @Override public IMessage onMessage(LegionToggleMessage message, MessageContext context) {
            EntityPlayerMP player = context.getServerHandler().playerEntity;
            LegionHangarService.queueToggle(player, message.solo);
            return null;
        }
    }
}

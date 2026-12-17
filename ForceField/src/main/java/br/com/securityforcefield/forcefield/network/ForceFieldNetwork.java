package br.com.securityforcefield.forcefield.network;

import br.com.securityforcefield.forcefield.model.ForceField;
import br.com.securityforcefield.forcefield.model.ForceFieldData;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import net.minecraft.entity.player.EntityPlayerMP;

public final class ForceFieldNetwork {
    public static SimpleNetworkWrapper CHANNEL;
    private ForceFieldNetwork() { }

    public static void initialize() {
        CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel("forcefield");
        CHANNEL.registerMessage(FieldStateMessage.Handler.class, FieldStateMessage.class, 0, Side.CLIENT);
        CHANNEL.registerMessage(FieldRequestMessage.Handler.class, FieldRequestMessage.class, 1, Side.SERVER);
        CHANNEL.registerMessage(FieldUpdateMessage.Handler.class, FieldUpdateMessage.class, 2, Side.SERVER);
        CHANNEL.registerMessage(TargetLockedAudioMessage.Handler.class, TargetLockedAudioMessage.class, 3, Side.CLIENT);
        CHANNEL.registerMessage(AccessAudioFinishedMessage.Handler.class, AccessAudioFinishedMessage.class, 4, Side.SERVER);
        CHANNEL.registerMessage(JarvisAudioMessage.Handler.class, JarvisAudioMessage.class, 5, Side.CLIENT);
        CHANNEL.registerMessage(LegionToggleMessage.Handler.class, LegionToggleMessage.class, 6, Side.SERVER);
    }

    public static void sendState(ForceField field, EntityPlayerMP player) {
        CHANNEL.sendTo(new FieldStateMessage(field), player);
    }

    public static void broadcastState(ForceField field) {
        CHANNEL.sendToDimension(new FieldStateMessage(field), field.dimension);
    }

    public static void sendAll(ForceFieldData data, EntityPlayerMP player) {
        for (ForceField field : data.all()) if (field.dimension == player.worldObj.provider.dimensionId) sendState(field, player);
    }

    public static void playTargetLocked(EntityPlayerMP player) {
        CHANNEL.sendTo(new TargetLockedAudioMessage(), player);
    }

    public static void notifyAccessAudioFinished() {
        if (CHANNEL != null) CHANNEL.sendToServer(new AccessAudioFinishedMessage());
    }

    public static void requestLegionToggle() {
        if (CHANNEL != null) CHANNEL.sendToServer(new LegionToggleMessage(false));
    }

    public static void requestSoloToggle() {
        if (CHANNEL != null) CHANNEL.sendToServer(new LegionToggleMessage(true));
    }

    public static void playLegionAudio(net.minecraft.world.World world, double x, double y, double z, int clip) {
        if (CHANNEL == null || world == null || world.isRemote) return;
        CHANNEL.sendToAllAround(new JarvisAudioMessage(clip, x, y, z),
                new NetworkRegistry.TargetPoint(world.provider.dimensionId, x, y, z, 64.0D));
    }
}

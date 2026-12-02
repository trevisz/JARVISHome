package br.com.securityforcefield.forcefield.proxy;

import br.com.securityforcefield.forcefield.client.JarvisAudioClient;
import br.com.securityforcefield.forcefield.ForceFieldMod;
import br.com.securityforcefield.forcefield.network.ForceFieldNetwork;
import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Keyboard;

public final class ClientProxy extends CommonProxy {
    private KeyBinding legionKey;

    @Override public void registerRenderers() {
        legionKey = new KeyBinding("key.jarvisHome.legion", Keyboard.KEY_G, "key.categories.jarvisHome");
        ClientRegistry.registerKeyBinding(legionKey);
        FMLCommonHandler.instance().bus().register(this);
    }

    @Override public void playTargetLockedAudio() { JarvisAudioClient.playTargetLocked(); }

    @Override public void playLegionAudio(int clip, double x, double y, double z) {
        JarvisAudioClient.playLegionAudio(clip, x, y, z);
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || legionKey == null || !legionKey.isPressed()) return;
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft.thePlayer == null) return;
        for (ItemStack stack : minecraft.thePlayer.inventory.mainInventory) {
            if (stack != null && stack.getItem() == ForceFieldMod.legionBracelet) {
                ForceFieldNetwork.requestLegionToggle();
                return;
            }
        }
    }
}

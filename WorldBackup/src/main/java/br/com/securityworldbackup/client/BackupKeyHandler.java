package br.com.securityworldbackup.client;

import br.com.securityworldbackup.gui.GuiBackup;
import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;

public final class BackupKeyHandler {
    private static final KeyBinding OPEN_BACKUP = new KeyBinding("key.worldbackup.open", Keyboard.KEY_B, "key.categories.misc");
    private static boolean registered;

    public BackupKeyHandler() {
        if (!registered) {
            ClientRegistry.registerKeyBinding(OPEN_BACKUP);
            registered = true;
        }
    }

    @SubscribeEvent
    public void onKeyInput(InputEvent.KeyInputEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (OPEN_BACKUP.isPressed() && mc.theWorld != null && mc.thePlayer != null) mc.displayGuiScreen(new GuiBackup());
    }
}

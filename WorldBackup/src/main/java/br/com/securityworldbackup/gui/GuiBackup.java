package br.com.securityworldbackup.gui;

import br.com.securityworldbackup.network.BackupActionMessage;
import br.com.securityworldbackup.network.BackupClientState;
import br.com.securityworldbackup.network.WorldBackupNetwork;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.util.StatCollector;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class GuiBackup extends GuiScreen {
    private int left, top;
    private boolean enabled;
    private boolean loadedState;
    private GuiTextField intervalInput;

    @Override
    public void initGui() {
        left = (width - 320) / 2;
        top = (height - 160) / 2;
        enabled = BackupClientState.enabled;
        intervalInput = new GuiTextField(fontRendererObj, left + 150, top + 72, 70, 20);
        intervalInput.setMaxStringLength(3);
        intervalInput.setText(Integer.toString(BackupClientState.intervalHours));
        buttonList.clear();
        buttonList.add(new GuiButton(0, left + 30, top + 36, 260, 22, toggleLabel()));
        buttonList.add(new GuiButton(1, left + 30, top + 105, 260, 22, "Salvar configurações"));
        WorldBackupNetwork.CHANNEL.sendToServer(new BackupActionMessage(0, false, 0));
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawRect(left, top, left + 320, top + 160, 0xEE101923);
        drawString(fontRendererObj, "Backup Automático do Mundo", left + 12, top + 12, 0xE6F4FF);
        if (!loadedState) {
            intervalInput.setText(Integer.toString(BackupClientState.intervalHours));
            enabled = BackupClientState.enabled;
            loadedState = true;
        }
        ((GuiButton) buttonList.get(0)).displayString = toggleLabel();
        drawString(fontRendererObj, "Intervalo (horas)", left + 30, top + 78, 0xB7C9D6);
        String last = BackupClientState.lastBackup <= 0L ? "Nunca" : new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date(BackupClientState.lastBackup));
        drawString(fontRendererObj, "Último backup: " + last, left + 30, top + 136, 0xB7C9D6);
        String state = BackupClientState.running ? "Em andamento" : (BackupClientState.enabled ? "Ativo" : "Inativo");
        drawString(fontRendererObj, "Status: " + state, left + 30, top + 151, 0x8EA4B3);
        intervalInput.drawTextBox();
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 0) {
            enabled = !enabled;
            button.displayString = toggleLabel();
        } else if (button.id == 1) {
            int hours;
            try { hours = Integer.parseInt(intervalInput.getText().trim()); }
            catch (RuntimeException ignored) { hours = BackupClientState.intervalHours; }
            hours = Math.max(1, Math.min(720, hours));
            intervalInput.setText(Integer.toString(hours));
            BackupClientState.intervalHours = hours;
            BackupClientState.enabled = enabled;
            WorldBackupNetwork.CHANNEL.sendToServer(new BackupActionMessage(1, enabled, hours));
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (intervalInput.textboxKeyTyped(typedChar, keyCode)) return;
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        intervalInput.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    private String toggleLabel() { return "Backup automático: " + (enabled ? "ativado" : "desativado"); }
}

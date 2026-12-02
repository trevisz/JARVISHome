package br.com.securityforcefield.forcefield.gui;

import br.com.securityforcefield.forcefield.client.JarvisAudioClient;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

public final class GuiUnauthorized extends GuiScreen {
    private final boolean playVoice;
    private int left, top;

    public GuiUnauthorized() { this(true); }
    public GuiUnauthorized(boolean playVoice) { this.playVoice = playVoice; }

    @Override
    public void initGui() {
        if (playVoice) JarvisAudioClient.playAccessDenied();
        left = (width - 320) / 2;
        top = (height - 150) / 2;
        buttonList.clear();
        buttonList.add(new GuiButton(0, left + 24, top + 111, 272, 22, "FECHAR TERMINAL"));
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawRect(left, top, left + 320, top + 150, 0xF20D1521);
        drawRect(left, top, left + 320, top + 30, 0xFF32191E);
        drawRect(left, top + 29, left + 320, top + 31, 0xFFD34D5D);
        drawString(fontRendererObj, playVoice ? "J.A.R.V.I.S." : "J.A.R.V.I.S. LITE", left + 18, top + 10, 0xFFEAF4F7);
        drawString(fontRendererObj, "SEGURANCA DO PROJETOR", left + 183, top + 11, 0xFFB7C2C9);
        drawRect(left + 145, top + 43, left + 175, top + 48, 0xFFE16B78);
        drawRect(left + 138, top + 48, left + 182, top + 60, 0xFFE16B78);
        drawRect(left + 142, top + 60, left + 178, top + 69, 0xFFE16B78);
        drawRect(left + 148, top + 69, left + 172, top + 76, 0xFFE16B78);
        drawCenteredString(fontRendererObj, "ACESSO NEGADO", left + 160, top + 82, 0xFFFF7D86);
        drawCenteredString(fontRendererObj, "Este projetor está vinculado a outro operador.", left + 160, top + 96, 0xFFC4D0D7);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 0) mc.displayGuiScreen(null);
    }

    @Override public boolean doesGuiPauseGame() { return false; }
}

package br.com.securityforcefield.forcefield.gui;

import br.com.securityforcefield.forcefield.model.ForceField;
import br.com.securityforcefield.forcefield.client.JarvisAudioClient;
import br.com.securityforcefield.forcefield.network.ClientFieldCache;
import br.com.securityforcefield.forcefield.network.FieldRequestMessage;
import br.com.securityforcefield.forcefield.network.FieldUpdateMessage;
import br.com.securityforcefield.forcefield.network.ForceFieldNetwork;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.nbt.NBTTagCompound;

import java.util.Locale;

public final class GuiController extends GuiScreen {
    private static final int PANEL_WIDTH = 420;
    private static final int PANEL_HEIGHT = 276;
    private final int x, y, z;
    private ForceField field;
    private GuiTextField radiusInput, damageInput, allowlistInput, blockInput;
    private int left, top;
    private boolean pulledState;

    public GuiController(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }

    @Override
    public void initGui() {
        left = (width - PANEL_WIDTH) / 2;
        top = (height - PANEL_HEIGHT) / 2;
        ForceField cached = ClientFieldCache.atController(mc.theWorld.provider.dimensionId, x, y, z);
        field = cached == null ? null : cached.copy();
        JarvisAudioClient.playStartupOnce(mc.theWorld.provider.dimensionId, x, y, z);
        ForceFieldNetwork.CHANNEL.sendToServer(new FieldRequestMessage(x, y, z));
        addControls();
        fillInputs();
    }

    private void addControls() {
        buttonList.clear();
        buttonList.add(new GuiButton(0, left + 12, top + 38, 126, 22, activeLabel()));
        buttonList.add(new GuiButton(1, left + 147, top + 38, 126, 22, shapeLabel()));
        buttonList.add(new GuiButton(6, left + 282, top + 38, 126, 22, appearanceLabel()));
        buttonList.add(new GuiButton(2, left + 12, top + 68, 96, 21, filterLabel("HOSTIS", isHostile())));
        buttonList.add(new GuiButton(3, left + 111, top + 68, 96, 21, filterLabel("PASSIVOS", isPassive())));
        buttonList.add(new GuiButton(4, left + 210, top + 68, 96, 21, filterLabel("PLAYERS", isPlayers())));
        buttonList.add(new GuiButton(5, left + 309, top + 68, 99, 21, filterLabel("AMEACAS", isOther())));
        buttonList.add(new GuiButton(7, left + 12, top + 222, 396, 24, "[!] DANO LETAL: 100.000.000"));
        buttonList.add(new GuiButton(8, left + 12, top + 250, 396, 21, "SALVAR E APLICAR CONFIGURACAO"));

        radiusInput = new GuiTextField(fontRendererObj, left + 110, top + 104, 88, 18);
        damageInput = new GuiTextField(fontRendererObj, left + 324, top + 104, 84, 18);
        allowlistInput = new GuiTextField(fontRendererObj, left + 110, top + 145, 298, 18);
        blockInput = new GuiTextField(fontRendererObj, left + 110, top + 171, 298, 18);
        radiusInput.setMaxStringLength(3);
        damageInput.setMaxStringLength(12);
        allowlistInput.setMaxStringLength(120);
        blockInput.setMaxStringLength(128);
    }

    private void fillInputs() {
        if (field == null) return;
        radiusInput.setText(Integer.toString(field.radius));
        damageInput.setText(field.damage >= ForceField.LETHAL_DAMAGE ? "100000000" : number(field.damage));
        allowlistInput.setText(field.allowlist);
        blockInput.setText(field.customBlock);
        refreshButtonLabels();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawRect(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, 0xF20D1521);
        drawRect(left, top, left + PANEL_WIDTH, top + 30, 0xFF172B3E);
        drawRect(left, top + 29, left + PANEL_WIDTH, top + 31, 0xFF24B8D1);
        drawShieldIcon(left + 12, top + 6);
        drawString(fontRendererObj, field != null && field.lite ? "J.A.R.V.I.S. LITE" : "J.A.R.V.I.S.", left + 42, top + 7, 0xE8F8FF);
        drawString(fontRendererObj, "ASSISTENTE DO CAMPO DE FORCA", left + 42, top + 18, 0x85A9BC);
        String state = field != null && field.active ? "§a● ATIVA" : "§c● INATIVA";
        drawString(fontRendererObj, state, left + PANEL_WIDTH - 74, top + 11, 0xFFFFFF);

        if (!pulledState) {
            ForceField remote = ClientFieldCache.atController(mc.theWorld.provider.dimensionId, x, y, z);
            if (remote != null) { field = remote.copy(); fillInputs(); pulledState = true; }
        }

        drawSectionTitle("1  CONTROLES E FILTROS", top + 34);
        drawSectionTitle("2  AJUSTES", top + 94);
        drawString(fontRendererObj, "RAIO (1-128)", left + 12, top + 109, 0xC3D5E0);
        drawString(fontRendererObj, "DANO", left + 225, top + 112, 0xC3D5E0);
        drawSectionTitle("3  PERMISSOES E VISUAL", top + 127);
        drawString(fontRendererObj, "ALLOWLIST", left + 12, top + 151, 0xC3D5E0);
        drawString(fontRendererObj, "BLOCO", left + 12, top + 177, 0xC3D5E0);
        drawString(fontRendererObj, "PLAYER: NICK / UUID  |  ENTITY: ID / CLASS: NOME", left + 12, top + 196, 0x8FA6B5);
        drawString(fontRendererObj, "Separe entradas da allowlist com ponto e virgula (;).", left + 12, top + 208, 0x8FA6B5);
        radiusInput.drawTextBox();
        damageInput.drawTextBox();
        allowlistInput.drawTextBox();
        blockInput.drawTextBox();
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawSectionTitle(String title, int y) {
        drawRect(left + 12, y + 6, left + 18, y + 12, 0xFF35C4DA);
        drawString(fontRendererObj, title, left + 24, y + 5, 0xFFB8D5E4);
        drawRect(left + 175, y + 9, left + PANEL_WIDTH - 12, y + 10, 0xFF283C4A);
    }

    private void drawShieldIcon(int x, int y) {
        drawRect(x + 5, y, x + 15, y + 3, 0xFF43D3E6);
        drawRect(x + 2, y + 3, x + 18, y + 7, 0xFF43D3E6);
        drawRect(x + 3, y + 7, x + 17, y + 11, 0xFF43D3E6);
        drawRect(x + 5, y + 11, x + 15, y + 14, 0xFF43D3E6);
        drawRect(x + 8, y + 14, x + 12, y + 17, 0xFF43D3E6);
        drawRect(x + 8, y + 4, x + 12, y + 11, 0xFF173345);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        ensureField();
        if (button.id == 0) field.active = !field.active;
        else if (button.id == 1) field.shape = (field.shape + 1) % 3;
        else if (button.id == 2) field.blockHostile = !field.blockHostile;
        else if (button.id == 3) field.blockPassive = !field.blockPassive;
        else if (button.id == 4) field.blockPlayers = !field.blockPlayers;
        else if (button.id == 5) field.blockOther = !field.blockOther;
        else if (button.id == 6) field.appearance = (field.appearance + 1) % 4;
        else if (button.id == 7) damageInput.setText("100000000");
        else if (button.id == 8) saveSettings();
        refreshButtonLabels();
    }

    private void saveSettings() {
        ensureField();
        try { field.radius = Math.max(1, Math.min(ForceField.MAX_RADIUS, Integer.parseInt(radiusInput.getText().trim()))); }
        catch (RuntimeException ignored) { field.radius = 64; }
        try { field.damage = Math.max(0.0D, Math.min(ForceField.LETHAL_DAMAGE, Double.parseDouble(damageInput.getText().trim()))); }
        catch (RuntimeException ignored) { field.damage = 4.0D; }
        field.allowlist = allowlistInput.getText().trim();
        field.customBlock = blockInput.getText().trim().isEmpty() ? "minecraft:glass" : blockInput.getText().trim();
        NBTTagCompound tag = field.toNBT();
        tag.setInteger("x", x); tag.setInteger("y", y); tag.setInteger("z", z);
        ForceFieldNetwork.CHANNEL.sendToServer(new FieldUpdateMessage(tag));
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (radiusInput.textboxKeyTyped(typedChar, keyCode)) return;
        if (damageInput.textboxKeyTyped(typedChar, keyCode)) return;
        if (allowlistInput.textboxKeyTyped(typedChar, keyCode)) return;
        if (blockInput.textboxKeyTyped(typedChar, keyCode)) return;
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        radiusInput.mouseClicked(mouseX, mouseY, mouseButton);
        damageInput.mouseClicked(mouseX, mouseY, mouseButton);
        allowlistInput.mouseClicked(mouseX, mouseY, mouseButton);
        blockInput.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    private void ensureField() { if (field == null) field = new ForceField("", mc.theWorld.provider.dimensionId, x, y, z); }
    private boolean isHostile() { return field != null && field.blockHostile; }
    private boolean isPassive() { return field != null && field.blockPassive; }
    private boolean isPlayers() { return field != null && field.blockPlayers; }
    private boolean isOther() { return field != null && field.blockOther; }
    private String activeLabel() { return field != null && field.active ? "§a[ON] BARREIRA" : "§c[OFF] BARREIRA"; }
    private String shapeLabel() {
        if (field == null || field.shape == ForceField.SPHERE) return "FORMA: ESFERA";
        return field.shape == ForceField.CUBE ? "FORMA: CUBO" : "FORMA: CILINDRO";
    }
    private String appearanceLabel() {
        if (field == null || field.appearance == ForceField.APPEARANCE_DEFAULT) return "VISUAL: SUTIL";
        if (field.appearance == ForceField.APPEARANCE_INVISIBLE) return "VISUAL: INVISIVEL";
        if (field.appearance == ForceField.APPEARANCE_GLASS) return "VISUAL: VIDRO";
        return "VISUAL: BLOCO";
    }
    private static String filterLabel(String label, boolean enabled) {
        return (enabled ? "§a[ON] §f" : "§8[OFF] §7") + label.toUpperCase(Locale.ROOT);
    }
    private void refreshButtonLabels() {
        if (buttonList.size() < 9) return;
        ((GuiButton) buttonList.get(0)).displayString = activeLabel();
        ((GuiButton) buttonList.get(1)).displayString = shapeLabel();
        ((GuiButton) buttonList.get(2)).displayString = appearanceLabel();
        ((GuiButton) buttonList.get(3)).displayString = filterLabel("HOSTIS", isHostile());
        ((GuiButton) buttonList.get(4)).displayString = filterLabel("PASSIVOS", isPassive());
        ((GuiButton) buttonList.get(5)).displayString = filterLabel("PLAYERS", isPlayers());
        ((GuiButton) buttonList.get(6)).displayString = filterLabel("AMEACAS", isOther());
    }
    private static String number(double value) { return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value); }
}

package br.com.securityforcefield.forcefield;

import br.com.securityforcefield.forcefield.gui.ContainerController;
import br.com.securityforcefield.forcefield.gui.ContainerUnauthorized;
import br.com.securityforcefield.forcefield.gui.GuiController;
import br.com.securityforcefield.forcefield.gui.GuiUnauthorized;
import br.com.securityforcefield.forcefield.model.ForceField;
import br.com.securityforcefield.forcefield.model.ForceFieldData;
import br.com.securityforcefield.forcefield.tile.TileController;
import cpw.mods.fml.common.network.IGuiHandler;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

public final class ForceFieldGuiHandler implements IGuiHandler {
    @Override
    public Object getServerGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (id == ForceFieldMod.GUI_UNAUTHORIZED || id == ForceFieldMod.GUI_UNAUTHORIZED_LITE) return new ContainerUnauthorized(player);
        if (id != ForceFieldMod.GUI_CONTROLLER) return null;
        if (!(world.getTileEntity(x, y, z) instanceof TileController)) return null;
        ForceField field = ForceFieldData.get(world).atController(x, y, z, world.provider.dimensionId);
        if (field == null || !field.isOwner(player)) return null;
        return new ContainerController(player, (TileController) world.getTileEntity(x, y, z));
    }

    @Override
    public Object getClientGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (id == ForceFieldMod.GUI_CONTROLLER) return new GuiController(x, y, z);
        if (id == ForceFieldMod.GUI_UNAUTHORIZED) return new GuiUnauthorized();
        if (id == ForceFieldMod.GUI_UNAUTHORIZED_LITE) return new GuiUnauthorized(false);
        return null;
    }
}

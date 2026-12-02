package br.com.securityforcefield.forcefield.gui;

import br.com.securityforcefield.forcefield.model.ForceField;
import br.com.securityforcefield.forcefield.model.ForceFieldData;
import br.com.securityforcefield.forcefield.network.ForceFieldNetwork;
import br.com.securityforcefield.forcefield.tile.TileController;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.ContainerPlayer;

public final class ContainerController extends ContainerPlayer {
    private final EntityPlayer player;
    private final TileController tile;

    public ContainerController(EntityPlayer player, TileController tile) {
        super(player.inventory, !player.worldObj.isRemote, player);
        this.player = player;
        this.tile = tile;
        if (player instanceof EntityPlayerMP) {
            ForceField field = ForceFieldData.get(tile.getWorldObj()).atController(tile.xCoord, tile.yCoord, tile.zCoord,
                    tile.getWorldObj().provider.dimensionId);
            if (field != null) ForceFieldNetwork.sendState(field, (EntityPlayerMP) player);
        }
    }

    @Override public boolean canInteractWith(EntityPlayer player) {
        return tile != null && !tile.isInvalid() && tile.getWorldObj().getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) == tile
                && player.getDistanceSq(tile.xCoord + 0.5D, tile.yCoord + 0.5D, tile.zCoord + 0.5D) <= 64.0D;
    }
}

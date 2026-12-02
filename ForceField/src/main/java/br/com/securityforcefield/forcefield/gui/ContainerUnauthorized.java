package br.com.securityforcefield.forcefield.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.ContainerPlayer;

public final class ContainerUnauthorized extends ContainerPlayer {
    public ContainerUnauthorized(EntityPlayer player) {
        super(player.inventory, !player.worldObj.isRemote, player);
    }

    @Override public boolean canInteractWith(EntityPlayer player) { return !player.isDead; }
}

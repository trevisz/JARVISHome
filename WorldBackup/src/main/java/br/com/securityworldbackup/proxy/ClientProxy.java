package br.com.securityworldbackup.proxy;

import br.com.securityworldbackup.client.BackupKeyHandler;
import cpw.mods.fml.common.FMLCommonHandler;

public final class ClientProxy extends CommonProxy {
    @Override
    public void initialize() { FMLCommonHandler.instance().bus().register(new BackupKeyHandler()); }
}

package br.com.securityworldbackup;

import br.com.securityworldbackup.network.WorldBackupNetwork;
import br.com.securityworldbackup.proxy.CommonProxy;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;

@Mod(modid = WorldBackupMod.MODID, name = "Automatic World Backup", version = "1.0.0", acceptedMinecraftVersions = "[1.7.10]")
public final class WorldBackupMod {
    public static final String MODID = "worldbackup";

    @Mod.Instance(MODID)
    public static WorldBackupMod instance;

    @SidedProxy(clientSide = "br.com.securityworldbackup.proxy.ClientProxy", serverSide = "br.com.securityworldbackup.proxy.CommonProxy")
    public static CommonProxy proxy;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) { WorldBackupNetwork.initialize(); }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        proxy.initialize();
        WorldBackupEvents.register();
    }
}

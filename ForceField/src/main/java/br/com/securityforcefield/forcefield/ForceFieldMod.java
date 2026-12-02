package br.com.securityforcefield.forcefield;

import br.com.securityforcefield.forcefield.block.BlockController;
import br.com.securityforcefield.forcefield.block.BlockForceField;
import br.com.securityforcefield.forcefield.events.ForceFieldServerEvents;
import br.com.securityforcefield.forcefield.item.ItemLegionBracelet;
import br.com.securityforcefield.forcefield.network.ForceFieldNetwork;
import br.com.securityforcefield.forcefield.proxy.CommonProxy;
import br.com.securityforcefield.forcefield.tile.TileController;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.registry.GameRegistry;
import net.minecraft.block.Block;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraftforge.common.MinecraftForge;

@Mod(modid = ForceFieldMod.MODID, name = "JARVIS Home", version = "1.0.0", acceptedMinecraftVersions = "[1.7.10]")
public final class ForceFieldMod {
    public static final String MODID = "forcefield";
    public static final int GUI_CONTROLLER = 1;
    public static final int GUI_UNAUTHORIZED = 2;
    public static final int GUI_UNAUTHORIZED_LITE = 3;

    @Mod.Instance(MODID)
    public static ForceFieldMod instance;

    @SidedProxy(clientSide = "br.com.securityforcefield.forcefield.proxy.ClientProxy", serverSide = "br.com.securityforcefield.forcefield.proxy.CommonProxy")
    public static CommonProxy proxy;

    public static Block controllerBlock;
    public static Block controllerLiteBlock;
    public static Block barrierBlock;
    public static Item legionBracelet;
    public static final CreativeTabs JARVIS_HOME_TAB = new CreativeTabs("jarvisHome") {
        @Override public Item getTabIconItem() { return Item.getItemFromBlock(controllerBlock); }
    };

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        controllerBlock = new BlockController().setBlockName("forcefield.controller").setBlockTextureName(MODID + ":controller");
        controllerLiteBlock = new BlockController(true).setBlockName("forcefield.controller_lite").setBlockTextureName(MODID + ":controller");
        barrierBlock = new BlockForceField().setBlockName("forcefield.barrier");
        GameRegistry.registerBlock(controllerBlock, "controller");
        GameRegistry.registerBlock(controllerLiteBlock, "controller_lite");
        GameRegistry.registerBlock(barrierBlock, "barrier");
        legionBracelet = new ItemLegionBracelet();
        GameRegistry.registerItem(legionBracelet, "legion_bracelet");
        GameRegistry.registerTileEntity(TileController.class, MODID + ".controller");
        ForceFieldNetwork.initialize();
        ForceFieldServerEvents handler = new ForceFieldServerEvents();
        FMLCommonHandler.instance().bus().register(handler);
        MinecraftForge.EVENT_BUS.register(handler);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        NetworkRegistry.INSTANCE.registerGuiHandler(this, new ForceFieldGuiHandler());
        proxy.registerRenderers();
    }
}

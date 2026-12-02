package br.com.securityforcefield.forcefield.block;

import br.com.securityforcefield.forcefield.ForceFieldMod;
import br.com.securityforcefield.forcefield.events.ForceFieldServerEvents;
import br.com.securityforcefield.forcefield.model.ForceField;
import br.com.securityforcefield.forcefield.model.ForceFieldData;
import br.com.securityforcefield.forcefield.tile.TileController;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.util.IIcon;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

public final class BlockController extends BlockContainer {
    private final boolean lite;
    @SideOnly(Side.CLIENT) private IIcon activeIcon;
    @SideOnly(Side.CLIENT) private IIcon inactiveIcon;

    public BlockController() {
        this(false);
    }

    public BlockController(boolean lite) {
        super(Material.iron);
        this.lite = lite;
        setHardness(3.0F);
        setResistance(10.0F);
        setStepSound(soundTypeMetal);
        setCreativeTab(ForceFieldMod.JARVIS_HOME_TAB);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister iconRegister) {
        activeIcon = iconRegister.registerIcon(ForceFieldMod.MODID + ":controller_on");
        inactiveIcon = iconRegister.registerIcon(ForceFieldMod.MODID + ":controller_off");
        blockIcon = inactiveIcon;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int metadata) {
        if ((metadata & 1) != 0 && activeIcon != null) return activeIcon;
        return inactiveIcon != null ? inactiveIcon : blockIcon;
    }

    @Override
    public int damageDropped(int metadata) { return 0; }

    @Override
    public TileEntity createNewTileEntity(World world, int metadata) { return new TileController(); }

    @Override
    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
        super.onBlockPlacedBy(world, x, y, z, placer, stack);
        if (!world.isRemote && placer instanceof EntityPlayer) {
            ForceFieldData.get(world).registerPlacedBy((EntityPlayer) placer, x, y, z, lite);
        }
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player,
                                    int side, float hitX, float hitY, float hitZ) {
        if (!world.isRemote) {
            ForceFieldData data = ForceFieldData.get(world);
            ForceField field = data.atController(x, y, z, world.provider.dimensionId);
            if (field == null) field = data.createOrGet(player, x, y, z, lite);
            if (!field.isOwner(player)) {
                ForceFieldServerEvents.handleUnauthorizedAccess(world, field, player);
                player.openGui(ForceFieldMod.instance, field.lite ? ForceFieldMod.GUI_UNAUTHORIZED_LITE : ForceFieldMod.GUI_UNAUTHORIZED, world, x, y, z);
                return true;
            }
            ForceFieldServerEvents.logOwner(world, field, "Terminal online, Senhor. Aguardando instrucoes.");
            player.openGui(ForceFieldMod.instance, ForceFieldMod.GUI_CONTROLLER, world, x, y, z);
        }
        return true;
    }

    @Override
    public void breakBlock(World world, int x, int y, int z, net.minecraft.block.Block oldBlock, int oldMetadata) {
        if (!world.isRemote) ForceFieldData.get(world).disableController(world, x, y, z);
        super.breakBlock(world, x, y, z, oldBlock, oldMetadata);
    }
}

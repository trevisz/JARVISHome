package br.com.securityforcefield.forcefield.block;

import br.com.securityforcefield.forcefield.ForceFieldMod;
import br.com.securityforcefield.forcefield.model.ForceField;
import br.com.securityforcefield.forcefield.model.ForceFieldData;
import br.com.securityforcefield.forcefield.network.ClientFieldCache;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import java.util.List;

public final class BlockForceField extends Block {
    @SideOnly(Side.CLIENT) private IIcon defaultIcon;
    @SideOnly(Side.CLIENT) private IIcon invisibleIcon;
    @SideOnly(Side.CLIENT) private IIcon glassIcon;

    public BlockForceField() {
        super(Material.glass);
        setHardness(2.0F);
        setResistance(6000000.0F);
        setStepSound(soundTypeGlass);
        setCreativeTab(null);
        setLightOpacity(0);
    }

    @Override
    public boolean isOpaqueCube() { return false; }

    @Override
    public boolean renderAsNormalBlock() { return true; }

    @Override
    public int getRenderBlockPass() { return 1; }

    @Override
    public AxisAlignedBB getCollisionBoundingBoxFromPool(World world, int x, int y, int z) {
        return AxisAlignedBB.getBoundingBox(x, y, z, x + 1.0D, y + 1.0D, z + 1.0D);
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void addCollisionBoxesToList(World world, int x, int y, int z, AxisAlignedBB mask,
                                        List list, Entity entity) {
        ForceField blocking = null;
        if (world.isRemote) blocking = ClientFieldCache.blockingField(world.provider.dimensionId, x, y, z, entity);
        else blocking = ForceFieldData.get(world).blockingField(x, y, z, world.provider.dimensionId, entity);
        if (blocking == null) return;
        super.addCollisionBoxesToList(world, x, y, z, mask, list, entity);
    }

    @Override
    public float getPlayerRelativeBlockHardness(EntityPlayer player, World world, int x, int y, int z) {
        ForceField blocking = world.isRemote
                ? ClientFieldCache.blockingField(world.provider.dimensionId, x, y, z, player)
                : ForceFieldData.get(world).blockingField(x, y, z, world.provider.dimensionId, player);
        return blocking == null ? super.getPlayerRelativeBlockHardness(player, world, x, y, z) : 0.0F;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister register) {
        defaultIcon = register.registerIcon("forcefield:barrier_default");
        invisibleIcon = register.registerIcon("forcefield:barrier_invisible");
        glassIcon = register.registerIcon("minecraft:glass");
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(IBlockAccess access, int x, int y, int z, int side) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        int dimension = mc.theWorld == null ? 0 : mc.theWorld.provider.dimensionId;
        ForceField field = ClientFieldCache.surfaceField(dimension, x, y, z);
        int style = field != null ? field.appearance : access.getBlockMetadata(x, y, z);
        if (style == ForceField.APPEARANCE_INVISIBLE) return invisibleIcon;
        if (style == ForceField.APPEARANCE_GLASS) return glassIcon;
        if (style == ForceField.APPEARANCE_CUSTOM && field != null) {
            Object object = Block.blockRegistry.getObject(field.customBlock);
            if (object instanceof Block && object != this) {
                IIcon icon = ((Block) object).getIcon(side, 0);
                if (icon != null) return icon;
            }
        }
        return defaultIcon;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int metadata) {
        if (metadata == ForceField.APPEARANCE_INVISIBLE) return invisibleIcon;
        if (metadata == ForceField.APPEARANCE_GLASS) return glassIcon;
        return defaultIcon;
    }
}

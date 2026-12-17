package br.com.securityforcefield.forcefield.item;

import br.com.securityforcefield.forcefield.ForceFieldMod;
import br.com.securityforcefield.forcefield.legion.LegionHangarService;
import br.com.securityforcefield.forcefield.model.LegionHangarData;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.GameRegistry;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentText;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import java.util.UUID;

/** Server-bound bracelet used to configure and call the owner's Fisk Heroes hangar. */
public final class ItemLegionBracelet extends Item {
    public static final String HANGAR_TAG = "jarvisHangarId";

    public ItemLegionBracelet() {
        setUnlocalizedName("forcefield.legion_bracelet");
        setTextureName(ForceFieldMod.MODID + ":legion_bracelet");
        setCreativeTab(ForceFieldMod.JARVIS_HOME_TAB);
        setMaxStackSize(1);
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        player.addChatMessage(new ChatComponentText("§c[J.A.R.V.I.S.] §fPara registrar o hangar, clique com o bracelete no topo de um piso livre."));
        return stack;
    }

    @Override
    public boolean onItemUse(ItemStack stack, EntityPlayer player, World world, int x, int y, int z,
                             int side, float hitX, float hitY, float hitZ) {
        if (world.isRemote) return true;
        if (LegionHangarService.handleStandInteraction(world, player, stack, x, y, z)) return true;
        if (side != 1) {
            player.addChatMessage(new ChatComponentText("§c[J.A.R.V.I.S.] §fSelecione o topo de um piso para posicionar o hangar."));
            return true;
        }
        if (!Loader.isModLoaded("fiskheroes")) {
            player.addChatMessage(new ChatComponentText("§c[J.A.R.V.I.S.] §fFisk's Superheroes precisa estar instalado no servidor."));
            return true;
        }

        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) {
            tag = new NBTTagCompound();
            stack.setTagCompound(tag);
        }
        String hangarId = tag.getString(HANGAR_TAG);
        if (hangarId.isEmpty()) {
            hangarId = UUID.randomUUID().toString();
            tag.setString(HANGAR_TAG, hangarId);
        }
        LegionHangarData data = LegionHangarData.get(world);
        LegionHangarData.Hangar existing = data.get(hangarId);
        if (existing != null) {
            player.addChatMessage(new ChatComponentText(existing.ownerUuid.equalsIgnoreCase(player.getUniqueID().toString())
                    ? "§b[J.A.R.V.I.S.] §fHangar já registrado. Use a tecla configurada para chamar ou recolher a Legião."
                    : "§c[J.A.R.V.I.S.] §fEste bracelete não está autorizado."));
            return true;
        }
        LegionHangarData.Hangar owned = data.byOwner(player.getUniqueID().toString());
        if (owned != null) {
            player.addChatMessage(new ChatComponentText("§c[J.A.R.V.I.S.] §fO senhor já possui um hangar registrado neste mundo."));
            return true;
        }

        Block stand = GameRegistry.findBlock("fiskheroes", "display_hologram");
        if (stand == null) stand = GameRegistry.findBlock("fiskheroes", "display_stand");
        if (stand == null) {
            player.addChatMessage(new ChatComponentText("§c[J.A.R.V.I.S.] §fNão encontrei o Holographic Display Stand do Fisk's Superheroes."));
            return true;
        }
        if (!world.isSideSolid(x, y, z, ForgeDirection.UP, true)) {
            player.addChatMessage(new ChatComponentText("§c[J.A.R.V.I.S.] §fO hangar precisa de um piso sólido e plano."));
            return true;
        }

        int facing = ((int) Math.floor(player.rotationYaw * 4.0F / 360.0F + 0.5D)) & 3;
        int dx = facing == 0 || facing == 2 ? 1 : 0;
        int dz = dx == 0 ? 1 : 0;
        int originX = x - dx * 9;
        int originZ = z - dz * 9;
        for (int i = 0; i < LegionHangarService.SUIT_IDS.length; i++) {
            int sx = originX + dx * i * 2;
            int sz = originZ + dz * i * 2;
            if (!world.isSideSolid(sx, y, sz, ForgeDirection.UP, true)
                    || !world.isAirBlock(sx, y + 1, sz)) {
                player.addChatMessage(new ChatComponentText("§c[J.A.R.V.I.S.] §fEspaço inválido no hangar. Nenhum bloco foi alterado; libere dez posições de piso."));
                return true;
            }
        }

        int placed = 0;
        for (; placed < LegionHangarService.SUIT_IDS.length; placed++) {
            int sx = originX + dx * placed * 2;
            int sz = originZ + dz * placed * 2;
            if (!world.setBlock(sx, y + 1, sz, stand, 0, 3)) break;
            if (!LegionHangarService.configureStand(world, sx, y + 1, sz,
                    LegionHangarService.SUIT_IDS[placed], hangarId, placed, player.getUniqueID().toString())) {
                LegionHangarService.clearStandInventory(world, sx, y + 1, sz);
                world.setBlockToAir(sx, y + 1, sz);
                break;
            }
        }
        if (placed != LegionHangarService.SUIT_IDS.length) {
            for (int i = 0; i < placed; i++) {
                int sx = originX + dx * i * 2;
                int sz = originZ + dz * i * 2;
                if (world.getBlock(sx, y + 1, sz) == stand) {
                    LegionHangarService.clearStandInventory(world, sx, y + 1, sz);
                    world.setBlockToAir(sx, y + 1, sz);
                }
            }
            player.addChatMessage(new ChatComponentText("§c[J.A.R.V.I.S.] §fNão foi possível preparar os expositores do Fisk. Nenhum bloco preexistente foi substituído."));
            return true;
        }

        data.create(hangarId, player.getUniqueID().toString(), world.provider.dimensionId,
                originX, y + 1, originZ, dx, dz);
        player.addChatMessage(new ChatComponentText("§b[J.A.R.V.I.S.] §fHangar registrado com dez armaduras visíveis. G chama a Legião; H chama uma armadura solo."));
        return true;
    }
}

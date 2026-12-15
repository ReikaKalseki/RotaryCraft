/*******************************************************************************
 * @author Reika Kalseki
 *
 * Copyright 2017
 *
 * All rights reserved.
 * Distribution of the software in any form is only allowed with
 * explicit, prior permission from the owner.
 ******************************************************************************/
package Reika.RotaryCraft.TileEntities.Production;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BiFunction;
import java.util.stream.Collectors;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.oredict.OreDictionary;

import Reika.DragonAPI.ModList;
import Reika.DragonAPI.Exception.RegistrationException;
import Reika.DragonAPI.Instantiable.Data.KeyedItemStack;
import Reika.DragonAPI.Instantiable.Recipe.CraftingInputMatrix;
import Reika.DragonAPI.Instantiable.Recipe.ItemMatch;
import Reika.DragonAPI.Interfaces.CraftingContainer;
import Reika.DragonAPI.Interfaces.TileEntity.CraftingTile;
import Reika.DragonAPI.Interfaces.TileEntity.TriggerableAction;
import Reika.DragonAPI.Libraries.ReikaInventoryHelper;
import Reika.DragonAPI.Libraries.ReikaNBTHelper;
import Reika.DragonAPI.Libraries.ReikaRecipeHelper;
import Reika.DragonAPI.Libraries.IO.ReikaSoundHelper;
import Reika.DragonAPI.Libraries.Registry.ReikaItemHelper;
import Reika.RotaryCraft.RotaryCraft;
import Reika.RotaryCraft.API.Event.WorktableCraftEvent;
import Reika.RotaryCraft.API.Interfaces.ChargeableTool;
import Reika.RotaryCraft.Auxiliary.ItemStacks;
import Reika.RotaryCraft.Auxiliary.Interfaces.AlternatingRedstoneUser;
import Reika.RotaryCraft.Auxiliary.RecipeManagers.WorktableRecipes;
import Reika.RotaryCraft.Auxiliary.RecipeManagers.WorktableRecipes.WorktableRecipe;
import Reika.RotaryCraft.Base.ItemChargedArmor;
import Reika.RotaryCraft.Base.ItemChargedTool;
import Reika.RotaryCraft.Base.TileEntity.InventoriedRCTileEntity;
import Reika.RotaryCraft.Containers.Machine.Inventory.ContainerWorktable;
import Reika.RotaryCraft.Items.Tools.ItemCraftPattern;
import Reika.RotaryCraft.Items.Tools.ItemCraftPattern.RecipeMode;
import Reika.RotaryCraft.Items.Tools.ItemEngineUpgrade.Upgrades;
import Reika.RotaryCraft.Items.Tools.ItemJetPack;
import Reika.RotaryCraft.Items.Tools.ItemJetPack.PackUpgrades;
import Reika.RotaryCraft.Items.Tools.Bedrock.ItemBedrockArmor.HelmetUpgrades;
import Reika.RotaryCraft.Registry.EngineType;
import Reika.RotaryCraft.Registry.GearboxTypes;
import Reika.RotaryCraft.Registry.ItemRegistry;
import Reika.RotaryCraft.Registry.MachineRegistry;
import Reika.RotaryCraft.Registry.MaterialRegistry;
import Reika.RotaryCraft.Registry.RotaryAchievements;
import Reika.RotaryCraft.Registry.SoundRegistry;

public class TileEntityWorktable extends InventoriedRCTileEntity implements CraftingTile<WorktableRecipe>, TriggerableAction, AlternatingRedstoneUser {

	private static final ArrayList<CombinationRecipe> combinationRecipes = new ArrayList();

	private static class MatchData {

		protected final boolean isMatch;

		protected MatchData(boolean m) {
			isMatch = m;
		}

	}

	public static abstract class CombinationRecipe<M extends MatchData> {

		public final String description;

		private CombinationRecipe(String desc) {
			description = desc;
		}

		protected abstract M match(TileEntityWorktable te);

		protected abstract ItemStack[] getOutput(TileEntityWorktable te, M match);

		public abstract ItemStack[] getRenderStacks();

		public abstract ItemStack getRenderOutput();

		private void tick(TileEntityWorktable te) {
			if (!ReikaInventoryHelper.isEmptyFrom(te, 9, 17))
				return;
			M m = this.match(te);
			if (m != null && m.isMatch) {
				ItemStack[] arr = this.getOutput(te, m);
				if (arr.length > 1) {
					for (int i = 0; i < arr.length; i++) {
						te.inv[9+i] = arr[i];
					}
				}
				else {
					te.inv[13] = arr[0];
				}
				for (int i = 0; i < 9; i++) {
					ReikaInventoryHelper.decrStack(i, te.inv);
				}
				SoundRegistry.CRAFT.playSoundAtBlock(te);
			}
		}

	}

	private static class TwoOneMatch extends MatchData {

		protected final int slot1;
		protected final int slot2;

		protected TwoOneMatch(int s1, int s2, boolean otherEmpty) {
			super(s1 >= 0 && s1 < 9 && s2 >= 0 && s2 < 9 && otherEmpty);
			slot1 = s1;
			slot2 = s2;
		}

	}

	private static class TwoToOneRecipe extends CombinationRecipe<TwoOneMatch> {

		private final ItemMatch item1;
		private final ItemMatch item2;
		private final BiFunction<ItemStack, ItemStack, ItemStack> combination;
		private final ItemStack renderOutput;

		private TwoToOneRecipe(String desc, ItemMatch i1, ItemMatch i2, BiFunction<ItemStack, ItemStack, ItemStack> f, ItemStack render) {
			super(desc);
			item1 = i1;
			item2 = i2;
			combination = f;
			renderOutput = render;
		}

		@Override
		protected final TwoOneMatch match(TileEntityWorktable te) {
			return new TwoOneMatch(ReikaInventoryHelper.locateInInventory(item1, te.inv), ReikaInventoryHelper.locateInInventory(item2, te.inv), ReikaInventoryHelper.hasNEmptyStacks(te.inv, 17));
		}

		@Override
		protected final ItemStack[] getOutput(TileEntityWorktable te, TwoOneMatch m) {
			return new ItemStack[] {combination.apply(te.inv[m.slot1], te.inv[m.slot2])};
		}

		@Override
		public ItemStack[] getRenderStacks() {
			return new ItemStack[] {item1.getCycledItem(), item2.getCycledItem()};
		}

		@Override
		public ItemStack getRenderOutput() {
			return renderOutput;
		}

	}

	private static class JetpackUpgradeMatch extends MatchData {

		protected final int jetpackSlot;

		protected JetpackUpgradeMatch(int s, boolean others) {
			super(others && s >= 0 && s < 9);
			jetpackSlot = s;
		}

	}

	private static abstract class JetpackUpgradeRecipe extends CombinationRecipe<JetpackUpgradeMatch> {

		private static ItemMatch jetpackRender;

		private final PackUpgrades upgrade;

		protected JetpackUpgradeRecipe(PackUpgrades u) {
			super(u.label+" "+ItemRegistry.JETPACK.getBasicName());
			upgrade = u;

		}

		@Override
		protected final JetpackUpgradeMatch match(TileEntityWorktable te) {
			int jetslot = ReikaInventoryHelper.locateInInventory(ItemRegistry.JETPACK.getItemInstance(), te.inv);
			if (jetslot == -1)
				jetslot = ReikaInventoryHelper.locateInInventory(ItemRegistry.BEDPACK.getItemInstance(), te.inv);
			if (jetslot < 0 || jetslot >= 9)
				return null;
			if (upgrade.existsOn(te.inv[jetslot]))
				return null;
			return new JetpackUpgradeMatch(jetslot, this.checkMatch(te, jetslot));
		}

		protected abstract boolean checkMatch(TileEntityWorktable te, int jetslot);

		@Override
		protected final ItemStack[] getOutput(TileEntityWorktable te, JetpackUpgradeMatch m) {
			ItemStack pack = te.inv[m.jetpackSlot];
			upgrade.enable(pack, true);
			return new ItemStack[] {pack};
		}

		@Override
		public final ItemStack getRenderOutput() {
			return jetpackRender.getCycledItem();
		}

	}

	private static class JetpackUpgradeRecipeSingleItem extends JetpackUpgradeRecipe {

		private final ItemMatch item2;

		protected JetpackUpgradeRecipeSingleItem(PackUpgrades u, ItemMatch other) {
			super(u);
			item2 = other;
		}

		@Override
		protected boolean checkMatch(TileEntityWorktable te, int jetslot) {
			int slot = ReikaInventoryHelper.locateInInventory(item2, te.inv);
			return slot >= 0 && slot < 9;
		}

		@Override
		public ItemStack[] getRenderStacks() {
			return new ItemStack[] {JetpackUpgradeRecipe.jetpackRender.getCycledItem(), item2.getCycledItem()};
		}

	}

	private static class JetpackUpgradeRecipeShaped extends JetpackUpgradeRecipe {

		private final ItemMatch above;
		private final ItemMatch left;
		private final ItemMatch right;
		private final ItemMatch below;

		protected JetpackUpgradeRecipeShaped(PackUpgrades u, ItemMatch up, ItemMatch down, ItemMatch left, ItemMatch right) {
			super(u);
			above = up;
			this.left = left;
			this.right = right;
			below = down;
		}

		@Override
		protected boolean checkMatch(TileEntityWorktable te, int jetslot) {
			if (above != null) {
				if (jetslot < 3)
					return false;
				if (!above.match(te.inv[jetslot-3]))
					return false;
			}
			if (below != null) {
				if (jetslot > 5)
					return false;
				if (!below.match(te.inv[jetslot+3]))
					return false;
			}
			if (left != null) {
				if (jetslot%3 == 0)
					return false;
				if (!left.match(te.inv[jetslot-1]))
					return false;
			}
			if (right != null) {
				if (jetslot%3 == 2)
					return false;
				if (!right.match(te.inv[jetslot+1]))
					return false;
			}
			return true;
		}

		@Override
		public ItemStack[] getRenderStacks() {
			ItemStack[] ret = new ItemStack[9];
			ret[4] = JetpackUpgradeRecipe.jetpackRender.getCycledItem();
			if (above != null)
				ret[1] = above.getCycledItem();
			if (below != null)
				ret[7] = below.getCycledItem();
			if (left != null)
				ret[3] = left.getCycledItem();
			if (right != null)
				ret[5] = right.getCycledItem();
			return ret;
		}

	}

	private static class JetpackPlateCombination extends CombinationRecipe<TwoOneMatch> {

		private final ItemMatch plateRender = new ItemMatch(Arrays.asList(ItemRegistry.STEELCHEST.getStackOf(), ItemRegistry.BEDCHEST.getEnchantedStack()));
		private final ItemMatch combinedRender = new ItemMatch(Arrays.asList(ItemRegistry.STEELPACK.getStackOf(), ItemRegistry.BEDPACK.getEnchantedStack()));

		protected JetpackPlateCombination() {
			super("Jetpack and chestplate combination");
		}

		@Override
		protected TwoOneMatch match(TileEntityWorktable te) {
			boolean bed = false;
			int plateslot = ReikaInventoryHelper.locateInInventory(ItemRegistry.BEDCHEST.getItemInstance(), te.inv);
			if (plateslot == -1)
				plateslot = ReikaInventoryHelper.locateInInventory(ItemRegistry.STEELCHEST.getItemInstance(), te.inv);
			else
				bed = true;
			int jetslot = ReikaInventoryHelper.locateInInventory(ItemRegistry.JETPACK.getItemInstance(), te.inv);
			return new TwoOneMatch(jetslot, plateslot, ReikaInventoryHelper.hasNEmptyStacks(te.inv, 17));
		}

		@Override
		protected ItemStack[] getOutput(TileEntityWorktable te, TwoOneMatch match) {
			ItemStack jet = te.inv[match.slot1];
			ItemStack plate = te.inv[match.slot2];
			NBTTagCompound tag1 = plate.stackTagCompound != null ? (NBTTagCompound)plate.stackTagCompound.copy() : null;
			NBTTagCompound tag2 = jet.stackTagCompound != null ? (NBTTagCompound)jet.stackTagCompound.copy() : null;
			ItemStack is = ItemRegistry.BEDCHEST.matchItem(plate) ? ItemRegistry.BEDPACK.getEnchantedStack() : ItemRegistry.STEELPACK.getStackOf();
			if (is.stackTagCompound == null)
				is.stackTagCompound = new NBTTagCompound();
			ReikaNBTHelper.combineNBT(is.stackTagCompound, tag1);
			ReikaNBTHelper.combineNBT(is.stackTagCompound, tag2);
			for (PackUpgrades u : PackUpgrades.values()) {
				if (u.existsOn(jet)) {
					u.enable(is, true);
				}
			}
			return new ItemStack[] {is};
		}

		@Override
		public ItemStack[] getRenderStacks() {
			return new ItemStack[] {JetpackUpgradeRecipe.jetpackRender.getCycledItem(), plateRender.getCycledItem()};
		}

		@Override
		public ItemStack getRenderOutput() {
			return combinedRender.getCycledItem();
		}

	}

	private static class HelmetUpgradeMatch extends MatchData {

		protected final int armorSlot;
		protected final HelmetUpgrades upgrade;

		protected HelmetUpgradeMatch(boolean m, int slot, HelmetUpgrades g) {
			super(m);
			armorSlot = slot;
			upgrade = g;
		}

	}

	private static class HelmetUpgrade extends CombinationRecipe<HelmetUpgradeMatch> {

		private final ItemMatch helmetRender = new ItemMatch(Arrays.asList(ItemRegistry.BEDHELM.getEnchantedStack()));

		protected HelmetUpgrade() {
			super("Helmet upgrades");
			if (ModList.THAUMCRAFT.isLoaded())
				helmetRender.addItem(new KeyedItemStack(ItemRegistry.BEDREVEAL.getEnchantedStack()));
		}

		@Override
		protected HelmetUpgradeMatch match(TileEntityWorktable te) {
			int armorslot = ReikaInventoryHelper.locateInInventory(ItemRegistry.BEDHELM.getItemInstance(), te.inv);
			if (armorslot == -1)
				armorslot = ReikaInventoryHelper.locateInInventory(ItemRegistry.BEDREVEAL.getItemInstance(), te.inv);
			if (armorslot != -1) {
				for (int i = 0; i < HelmetUpgrades.list.length; i++) {
					HelmetUpgrades g = HelmetUpgrades.list[i];
					if (g.isAvailable && !g.existsOn(te.inv[armorslot])) {
						ItemMatch[] rec = g.getUpgradeItems();
						boolean flag = false;
						int itemslot = -1;
						if (rec.length == 1) { //shapeless
							itemslot = ReikaInventoryHelper.locateInInventory(rec[0], te.inv);
							flag = itemslot != -1;
						}
						else if (armorslot == 4) {
							boolean flag2 = true;
							for (int k = 0; k < rec.length; k++) {
								ItemMatch is = rec[k];
								ItemStack in = te.inv[k >= 4 ? k+1 : k];
								if (!is.match(in)) {
									flag2 = false;
									break;
								}
							}
							flag = flag2;
						}
						return new HelmetUpgradeMatch(flag && ReikaInventoryHelper.isEmptyFrom(te, 9, 17), armorslot, g);
					}
				}
			}
			return null;
		}

		@Override
		protected ItemStack[] getOutput(TileEntityWorktable te, HelmetUpgradeMatch match) {
			ItemStack is = te.inv[match.armorSlot].copy();
			match.upgrade.enable(is, true);
			return new ItemStack[] {is};
		}

		@Override
		public ItemStack[] getRenderStacks() {
			ItemStack[] ret = new ItemStack[9];
			HelmetUpgrades g = HelmetUpgrades.list[(int)Math.abs((System.currentTimeMillis()/1000)%HelmetUpgrades.list.length)];
			if (!g.isAvailable) {
				return ret;
			}
			ItemMatch[] rec = g.getUpgradeItems();
			if (rec.length == 1) { //shapeless
				ret[0] = helmetRender.getCycledItem();
				ret[1] = rec[0].getCycledItem();
			}
			else {
				ret[4] = helmetRender.getCycledItem();
				for (int k = 0; k < rec.length; k++) {
					int dk = k >= 4 ? k+1 : k;
					ret[dk] = rec[k].getCycledItem();
				}
			}
			return ret;
		}

		@Override
		public ItemStack getRenderOutput() {
			return helmetRender.getCycledItem();
		}

	}

	private static class ToolChargingData extends MatchData {

		protected final int toolSlot;
		protected final int coilSlot;

		public ToolChargingData(int tool, int coil) {
			super(tool >= 0 && tool < 9 && coil >= 0 && coil < 9);
			toolSlot = tool;
			coilSlot = coil;
		}

	}

	private static class ToolCharging extends CombinationRecipe<ToolChargingData> {

		private final ItemMatch coilRender = new ItemMatch(Arrays.asList(ItemRegistry.SPRING.getStackOf(), ItemRegistry.STRONGCOIL.getEnchantedStack()));
		private final ItemMatch toolRender = new ItemMatch(Arrays.stream(ItemRegistry.itemList).filter(i -> i.isCharged() && !i.isDummiedOut()).map(i -> i.getStackOf()).collect(Collectors.toList()));

		protected ToolCharging() {
			super("Spring-powered tool charging");
		}

		private Item getTool(TileEntityWorktable te) {
			for (int i = 0; i < 9; i++) {
				ItemStack is = te.inv[i];
				if (is != null) {
					if (is.getItem() instanceof ItemChargedTool || is.getItem() instanceof ItemChargedArmor || is.getItem() instanceof ChargeableTool)
						return te.inv[i].getItem();
				}
			}
			return null;
		}

		@Override
		protected ToolChargingData match(TileEntityWorktable te) {
			int coilslot = ReikaInventoryHelper.locateInInventory(ItemRegistry.SPRING.getItemInstance(), te.inv);
			if (coilslot == -1)
				coilslot = ReikaInventoryHelper.locateInInventory(ItemRegistry.STRONGCOIL.getItemInstance(), te.inv);
			Item toolid = this.getTool(te);
			int toolslot = ReikaInventoryHelper.locateInInventory(toolid, te.inv);
			if (toolslot != -1 && coilslot != -1 && ReikaInventoryHelper.hasNEmptyStacks(te.inv, 17))
				return new ToolChargingData(toolslot, coilslot);
			return null;
		}

		@Override
		protected ItemStack[] getOutput(TileEntityWorktable te, ToolChargingData match) {
			ItemStack tool = te.inv[match.toolSlot];
			ItemStack coil = te.inv[match.coilSlot];
			Item toolid = tool.getItem();
			Item coilid = coil.getItem();
			if (toolid instanceof ChargeableTool) {
				int newcoilcharge = ((ChargeableTool)toolid).setCharged(tool, coil.getItemDamage(), coilid == ItemRegistry.STRONGCOIL.getItemInstance());
				ItemStack newcoil = new ItemStack(coilid, 1, newcoilcharge);
				return new ItemStack[] {tool.copy(), newcoil};
			}
			else {
				ItemStack newtool = new ItemStack(toolid, 1, coil.getItemDamage());
				NBTTagCompound tag = tool.stackTagCompound != null ? (NBTTagCompound)tool.stackTagCompound.copy() : null;
				newtool.stackTagCompound = tag;
				ItemStack newcoil = new ItemStack(coilid, 1, tool.getItemDamage());
				return new ItemStack[] {newtool, newcoil};
			}
		}

		@Override
		public ItemStack[] getRenderStacks() {
			return new ItemStack[] {coilRender.getCycledItem(), toolRender.getCycledItem()};
		}

		@Override
		public ItemStack getRenderOutput() {
			return toolRender.getCycledItem();
		}

	}

	public static void loadAuxRecipes() {
		try {
			JetpackUpgradeRecipe.jetpackRender = new ItemMatch(Arrays.asList(ItemRegistry.JETPACK.getStackOf(), ItemRegistry.BEDPACK.getEnchantedStack()));

			combinationRecipes.add(new ToolCharging());
			combinationRecipes.add(new JetpackPlateCombination());
			combinationRecipes.add(new HelmetUpgrade());
			combinationRecipes.add(new TwoToOneRecipe(ItemRegistry.BEDJUMP.getBasicName(), new ItemMatch(ItemRegistry.BEDBOOTS.getItemInstance()), new ItemMatch(ItemRegistry.JUMP.getItemInstance()), (i1, i2) -> {
				ItemStack is = ItemRegistry.BEDJUMP.getEnchantedStack();
				ItemStack other = ItemRegistry.BEDBOOTS.matchItem(i1) ? i2 : i1;
				NBTTagCompound tag = (NBTTagCompound)other.stackTagCompound.copy();
				ReikaNBTHelper.combineNBT(is.stackTagCompound, tag);
				return is;
			}, ItemRegistry.BEDJUMP.getStackOf()));
			combinationRecipes.add(new JetpackUpgradeRecipeSingleItem(PackUpgrades.JET, new ItemMatch(EngineType.JET.getCraftedProduct())));
			combinationRecipes.add(new JetpackUpgradeRecipeShaped(PackUpgrades.COOLING, new ItemMatch(MachineRegistry.COOLINGFIN.getCraftedProduct()), new ItemMatch(MachineRegistry.COOLINGFIN.getCraftedProduct()), null, null));
			combinationRecipes.add(new JetpackUpgradeRecipeShaped(PackUpgrades.WING, null, null, new ItemMatch(ItemStacks.prop), new ItemMatch(ItemStacks.prop)));
		}
		catch (Exception e) {
			throw new RegistrationException(RotaryCraft.instance, "Failed to instantiate worktable aux recipes", e);
		}
	}

	public static List<CombinationRecipe> getCombinationRecipes() {
		return Collections.unmodifiableList(combinationRecipes);
	}

	private final CraftingInputMatrix matrix = new CraftingInputMatrix(this);

	private boolean hasUpgrade;
	private WorktableRecipe toCraft;

	@Override
	public void updateEntity(World world, int x, int y, int z, int meta) {
		if (!world.isRemote) {
			matrix.update();
			if (matrix.isEmpty())
				return;
			if (hasUpgrade && this.getTicksExisted()%6 == 0 && !this.hasRedstoneSignal()) {
				this.onPositiveRedstoneEdge();
				if (this.getTicksExisted()%6 == 0) {
					ReikaSoundHelper.playSoundAtBlock(world, x, y, z, "random.click", 0.5F, 0.675F);
				}
			}
			if (this.isReadyToCraft()) {
				CombinationRecipe cr = combinationRecipes.get(this.getTicksExisted()%combinationRecipes.size());
				cr.tick(this);
			}
		}
	}

	@Override
	protected void onPositiveRedstoneEdge() {
		if (!worldObj.isRemote) {
			if (!this.craft()) {
				if (this.canUncraft())
					this.uncraft();
			}
			this.uncraftJetplate();
		}
	}

	public CraftingContainer constructContainer() {
		return new ContainerWorktable(this.getPlacer(), this, worldObj, false);
	}

	@Override
	public int getOutputSlot() {
		return 13;
	}

	private boolean craft() {
		WorktableRecipe wr = WorktableRecipes.getInstance().findMatchingRecipe(matrix, worldObj);
		if (wr != null) {
			return this.handleCrafting(wr, this.getPlacer(), false);
		}
		return false;
	}

	public boolean isReadyToCraft() {
		for (int i = 9; i < 18; i++) {
			if (inv[i] != null)
				return false;
		}
		return true;
	}

	public boolean handleCrafting(WorktableRecipe wr, EntityPlayer ep, boolean craftAll) {
		int maxCrafts = craftAll ? this.getSmallestInputStack() : 1;
		int crafts = 0;
		if (wr.isRecycling()) {
			ArrayList<ItemStack> li = wr.getRecycling().getSplitOutput();
			int i = 9;
			for (ItemStack is : li) {
				ReikaInventoryHelper.addOrSetStack(is, inv, i);
				i++;
			}
			RotaryAchievements.RECYCLE.triggerAchievement(ep);
			crafts = 1;
		}
		else {
			for (int i = 0; i < maxCrafts; i++) {
				ItemStack is = wr.getOutput();
				if (inv[13] != null && inv[13].stackSize+is.stackSize > Math.min(this.getInventoryStackLimit(), is.getMaxStackSize()))
					break;
				is.onCrafting(worldObj, ep, is.stackSize);
				ReikaInventoryHelper.addOrSetStack(is, inv, 13);
				crafts++;
			}
			ItemStack out = wr.getOutput().copy();
			out.stackSize *= crafts;
			MinecraftForge.EVENT_BUS.post(new WorktableCraftEvent(this, ep, true, out));
		}
		if (crafts > 0) {
			for (int i = 0; i < 9; ++i) {
				ItemStack item = this.getStackInSlot(i);
				if (item != null) {
					//noUpdate = true;
					ReikaInventoryHelper.decrStack(i, this, crafts);
				}
			}
			SoundRegistry.CRAFT.playSoundAtBlock(worldObj, xCoord, yCoord, zCoord, 0.3F, 1.5F);
			return true;
		}
		else {
			return false;
		}
	}

	private int getSmallestInputStack() {
		int smallest = Integer.MAX_VALUE;
		for (int i = 0; i < 9; ++i) {
			ItemStack item = this.getStackInSlot(i);
			if (item != null && item.stackSize < smallest) {
				smallest = item.stackSize;
			}
		}
		return smallest < Integer.MAX_VALUE ? smallest : -1;
	}

	public boolean canUncraft() {
		boolean can = false;
		for (int i = 0; i < 9; i++) {
			ItemStack is = inv[i];
			if (i == 4) {
				if (is == null || this.isNotUncraftable(is))
					return false;
				else {
					IRecipe ir = WorktableRecipes.getInstance().getInputRecipe(is);
					if (ir == null)
						return false;
					else {
						List<ItemStack>[] in = ReikaRecipeHelper.getRecipeArray(ir);
						if (in != null) {
							boolean flag = true;
							for (int k = 0; k < 9; k++) {
								if (in[k] != null && !in[k].isEmpty()) {
									if (inv[k+9] != null) {
										if (!ReikaItemHelper.collectionContainsItemStack(in[k], inv[k+9]))
											flag = false;
										if (inv[k+9].stackSize >= Math.min(this.getInventoryStackLimit(), inv[k+9].getMaxStackSize()))
											flag = false;
									}
								}
							}
							can = flag;
						}
					}
				}
			}
			else {
				if (is != null)
					return false;
			}
		}
		return can;
	}

	private boolean isNotUncraftable(ItemStack is) {
		ItemRegistry ir = ItemRegistry.getEntry(is);
		if (ir != null && (ir.isTool() || ir.isArmor())) {
			return is.getItemDamage() > 0;
		}
		if (is.stackTagCompound == null)
			return false;
		if (is.stackTagCompound.getInteger("dmg") > 0)
			return true;
		if (is.stackTagCompound.getInteger("damage") > 0)
			return true;
		if (is.stackTagCompound.getInteger("lube") > 0)
			return true;
		if (ItemRegistry.GEARBOX.matchItem(is)) {
			MaterialRegistry matl = GearboxTypes.valueOf(is.stackTagCompound.getString("bearing")).material;
			if (matl != GearboxTypes.getMaterialFromGearboxItem(is).material)
				return true;
		}
		if (is.stackTagCompound.getInteger("lvl") > 0)
			return true;
		if (is.stackTagCompound.hasKey("ench"))
			return true;
		if (ir == ItemRegistry.MACHINE) {
			MachineRegistry r = MachineRegistry.machineList.get(is.getItemDamage());
			return !r.isUncraftable();
		}
		return false;
	}

	private void uncraft() {
		ItemStack is = inv[4];
		IRecipe ir = WorktableRecipes.getInstance().getInputRecipe(is);
		List<ItemStack>[] in = ReikaRecipeHelper.getRecipeArray(ir);
		if (in == null)
			return;

		for (int i = 0; i < ir.getRecipeOutput().stackSize; i++)
			ReikaInventoryHelper.decrStack(4, inv);

		for (int i = 0; i < 9; i++) {
			if (in[i] != null && !in[i].isEmpty()) {
				if (inv[i+9] == null) {
					inv[i+9] = in[i].get(0).copy();
					if (inv[i+9].getItemDamage() == OreDictionary.WILDCARD_VALUE)
						inv[i+9].setItemDamage(0);
				}
				else {
					++inv[i+9].stackSize;
				}
			}
		}
	}

	@Override
	protected void animateWithTick(World world, int x, int y, int z) {

	}

	@Override
	public MachineRegistry getTile() {
		return MachineRegistry.WORKTABLE;
	}

	@Override
	public boolean hasModelTransparency() {
		return false;
	}

	@Override
	public int getRedstoneOverride() {
		return 0;
	}

	private void uncraftJetplate() {
		ItemStack combine = inv[4];
		boolean bed = ItemRegistry.BEDPACK.matchItem(combine);
		if (combine != null && (ItemRegistry.BEDPACK.matchItem(combine) || ItemRegistry.STEELPACK.matchItem(combine))) {
			ItemJetPack pack = (ItemJetPack)combine.getItem();
			//ReikaJavaLibrary.pConsole(plateslot, Side.SERVER);
			if (ReikaInventoryHelper.hasNEmptyStacks(inv, 18)) {
				ItemStack jet = ItemRegistry.JETPACK.getStackOf();
				((ItemJetPack)jet.getItem()).addFluid(jet, pack.getCurrentFluid(combine), pack.getFuel(combine));
				for (PackUpgrades p : pack.getUpgrades(combine))
					p.enable(jet, true);
				inv[4] = null;
				ItemStack plate = bed ? ItemRegistry.BEDCHEST.getEnchantedStack() : ItemRegistry.STEELCHEST.getStackOf();
				inv[9] = plate;
				inv[10] = jet;
			}
		}
	}

	@Override
	public int getSizeInventory() {
		return 19;
	}

	@Override
	public int getInventoryStackLimit() {
		return 64;
	}

	@Override
	public boolean isItemValidForSlot(int i, ItemStack itemstack) {
		if (i >= 9)
			return false;
		//return hasProgram ? inv[i+18] != null && ReikaItemHelper.matchStacks(inv[i+18], itemstack) : true;
		return ItemRegistry.CRAFTPATTERN.matchItem(inv[18]) ? ItemCraftPattern.checkPatternForMatch(this, RecipeMode.WORKTABLE, i, i, itemstack, inv[18]) : true;
	}

	@Override
	public boolean canExtractItem(int i, ItemStack itemstack, int j) {
		return i >= 9 && i != 18;
	}

	@Override
	protected void writeSyncTag(NBTTagCompound NBT) {
		super.writeSyncTag(NBT);

		NBT.setBoolean("redstoneUpgrade", hasUpgrade);
	}

	@Override
	protected void readSyncTag(NBTTagCompound NBT) {
		super.readSyncTag(NBT);

		hasUpgrade = NBT.getBoolean("redstoneUpgrade");
	}

	@Override
	public void onEMP() {

	}
	/*
	public ItemStack getProgrammedSlot(int i, int k) {
		ItemStack is = inv[18+i*3+k];
		return is != null ? is.copy() : null;
	}

	public void setMapping(int slot, ItemStack is) {
		inv[slot] = is != null ? is.copy() : null;
	}

	@Override
	public void markDirty() {
		super.markDirty();

		hasProgram = false;
		for (int i = 18; i < 27; i++) {
			if (inv[i] != null) {
				hasProgram = true;
			}
		}
	}
	 */
	@Override
	public boolean trigger() {
		return this.craft();
	}

	@Override
	public void upgrade(ItemStack is) {
		this.addRedstoneUpgrade();
	}

	@Override
	public boolean canUpgradeWith(ItemStack item) {
		return !this.hasRedstoneUpgrade() && ItemRegistry.UPGRADE.matchItem(item) && item.getItemDamage() == Upgrades.REDSTONE.ordinal();
	}

	@Override
	public void addRedstoneUpgrade() {
		hasUpgrade = true;
	}

	@Override
	public boolean hasRedstoneUpgrade() {
		return hasUpgrade;
	}

	@Override
	public void breakBlock() {
		if (this.hasRedstoneUpgrade()) {
			ReikaItemHelper.dropItem(worldObj, xCoord+0.5, yCoord+0.5, zCoord+0.5, ItemRegistry.UPGRADE.getStackOfMetadata(Upgrades.REDSTONE.ordinal()));
		}
	}

	@Override
	public WorktableRecipe getToCraft() {
		return toCraft;
	}

	@Override
	public void setToCraft(WorktableRecipe wr) {
		toCraft = wr;
	}
}

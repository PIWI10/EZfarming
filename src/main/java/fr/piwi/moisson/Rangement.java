package fr.piwi.moisson;

import fr.piwi.moisson.compat.Compat;
import fr.piwi.moisson.logique.Dechargement;
import fr.piwi.moisson.logique.Regard;
import fr.piwi.moisson.logique.Visee;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CartographyTableBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.LoomBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.StonecutterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Inventaire plein : la récolte part dans une shulker de l'inventaire (posée à côté, ouverte, remplie,
 * cassée, ramassée), puis la ferme reprend. Chaque geste est visé comme les autres (caméra douce, clic là
 * où le rayon des yeux touche). La shulker n'est jamais posée sur de la terre labourée ni sur une plante.
 */
final class Rangement {
	private static final int TAILLE_SHULKER = 27;

	private final Session session;
	private Dechargement dechargement;
	private BlockPos emplacement;
	private int shulkersAvant;
	private int caseAvant;
	private Vec3 point;
	private long arriveA = -1;
	private long tick;
	private boolean marche;
	/** La shulker prise dans le sac : la case du sac et celle de la barre échangées, à remettre à la fin. */
	private int echangeSac = -1;
	private int echangeBarre;

	Rangement(Session session) {
		this.session = session;
	}

	boolean enCours() {
		return dechargement != null;
	}

	BlockPos emplacementActuel() {
		return emplacement;
	}

	int shulkersAvant() {
		return shulkersAvant;
	}

	/** Où est la shulker si elle n'est pas dans l'inventaire : posée à son emplacement, ou tombée au sol. Null sinon. */
	BlockPos shulkerLaissee(LocalPlayer p) {
		if (emplacement != null && p.level().getBlockState(emplacement).getBlock() instanceof ShulkerBoxBlock) {
			return emplacement;
		}
		ItemEntity auSol = shulkerAuSol(p);
		return auSol == null ? null : auSol.blockPosition();
	}

	// --- Ce qu'on range ---

	static boolean estShulker(ItemStack stack) {
		return stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock;
	}

	private static boolean aDeLaPlace(ItemStack shulker) {
		ItemContainerContents contenu = shulker.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
		return contenu.nonEmptyItemCopyStream().count() < TAILLE_SHULKER;
	}

	/** Une case de l'inventaire avec une shulker pas pleine (la barre rapide d'abord), ou -1. */
	static int caseShulker(Inventory inventory) {
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			ItemStack stack = inventory.getItem(i);
			if (estShulker(stack) && stack.getCount() == 1 && aDeLaPlace(stack)) {
				return i;
			}
		}
		return -1;
	}

	static int compterShulkers(Inventory inventory) {
		int n = 0;
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			if (estShulker(inventory.getItem(i))) {
				n++;
			}
		}
		return n;
	}

	private static int compter(Inventory inventory, Item item) {
		// Main secondaire comprise : les graines y sont pendant la récolte.
		int n = 0;
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (inventory.getItem(i).is(item)) {
				n += inventory.getItem(i).getCount();
			}
		}
		return n;
	}

	/**
	 * Ce qu'on range : ce qui est entré pendant la session (la récolte), jamais un outil ni une shulker ;
	 * des graines, seulement le surplus au-delà de {@code gardees} (pour resemer).
	 */
	static boolean rangeable(ItemStack stack, Inventory inventory, Set<Item> recolte, Set<Item> graines, int gardees) {
		if (stack.isEmpty() || estShulker(stack) || stack.isDamageableItem() || !recolte.contains(stack.getItem())) {
			return false;
		}
		return !graines.contains(stack.getItem()) || compter(inventory, stack.getItem()) - stack.getCount() >= gardees;
	}

	/** Une shulker avec de la place, et de la récolte à y mettre. */
	boolean utile(LocalPlayer p, Set<Item> recolte, Set<Item> graines, int gardees) {
		Inventory inv = p.getInventory();
		if (caseShulker(inv) < 0) {
			return false;
		}
		boolean aRanger = false;
		for (int i = 0; i < Inventory.INVENTORY_SIZE && !aRanger; i++) {
			aRanger = rangeable(inv.getItem(i), inv, recolte, graines, gardees);
		}
		return aRanger;
	}

	/** Et un endroit où la poser, d'ici ? */
	boolean possible(LocalPlayer p, Set<Item> recolte, Set<Item> graines, int gardees) {
		return utile(p, recolte, graines, gardees) && emplacement(p, session.casesASemer()) != null;
	}

	/**
	 * Où poser la shulker : une case voisine des pieds, vide (pas une plante), de l'air au-dessus (pour
	 * qu'elle s'ouvre), sur un sol plein qui n'est ni de la terre labourée ni de l'eau, hors du joueur.
	 */
	static BlockPos emplacement(LocalPlayer p, Set<BlockPos> aSemer) {
		return emplacement(p, BlockPos.containing(p.getX(), p.getY() + 0.2, p.getZ()), p.getBoundingBox(), p.getEyePosition(), aSemer);
	}

	/** Le même choix pour un joueur qui se tiendrait debout dans cette case (à un quart de bloc près). */
	static BlockPos emplacementDepuis(LocalPlayer p, BlockPos pieds, Set<BlockPos> aSemer) {
		Vec3 centre = Vec3.atBottomCenterOf(pieds);
		return emplacement(p, pieds, new AABB(centre.x - 0.45, centre.y, centre.z - 0.45, centre.x + 0.45, centre.y + 1.8, centre.z + 0.45), centre.add(0, p.getEyeHeight(), 0), aSemer);
	}

	private static BlockPos emplacement(LocalPlayer p, BlockPos pieds, AABB corps, Vec3 yeux, Set<BlockPos> aSemer) {
		Level level = p.level();
		List<BlockPos> candidats = new ArrayList<>();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (dx != 0 || dz != 0) {
					candidats.add(pieds.offset(dx, 0, dz));
				}
			}
		}
		// Les cases droites avant les diagonales.
		candidats.sort((a, b) -> Integer.compare(a.distManhattan(pieds), b.distManhattan(pieds)));
		for (BlockPos c : candidats) {
			BlockPos sol = c.below();
			if (level.getBlockState(c).isAir() && level.getBlockState(c.above()).isAir() && !aSemer.contains(c)
					&& level.getFluidState(sol).isEmpty()
					&& !(level.getBlockState(sol).getBlock() instanceof FarmlandBlock)
					&& level.getBlockState(sol).isFaceSturdy(level, sol, Direction.UP)
					&& !interactif(level.getBlockState(sol))
					&& !new AABB(c).intersects(corps)
					&& pointVisible(p, yeux, sol) != null) {
				return c;
			}
		}
		return null;
	}

	/**
	 * Un point du dessus de ce bloc que ces yeux voient, null s'il n'y en a pas : debout dans du blé mûr, la
	 * plante cache le sol d'à côté, et le clic tomberait sur elle au lieu de poser la shulker.
	 */
	private static Vec3 pointVisible(LocalPlayer p, Vec3 yeux, BlockPos sol) {
		// Le plus loin des yeux d'abord vu : c'est là que la plante sous nos pieds gêne le moins.
		Vec3 meilleur = null;
		for (double dx : new double[] {0.5, 0.75, 0.25}) {
			for (double dz : new double[] {0.5, 0.75, 0.25}) {
				Vec3 point = new Vec3(sol.getX() + dx, sol.getY() + 0.95, sol.getZ() + dz);
				if ((meilleur == null || point.distanceToSqr(yeux) > meilleur.distanceToSqr(yeux)) && voitBien(p, yeux, point, sol)) {
					meilleur = point;
				}
			}
		}
		return meilleur;
	}

	/** Vu, et encore vu si la visée tombe un peu court (elle est juste à 1,5° près). */
	private static boolean voitBien(LocalPlayer p, Vec3 yeux, Vec3 point, BlockPos sol) {
		Vec3 versLesYeux = new Vec3(yeux.x - point.x, 0, yeux.z - point.z);
		double l = versLesYeux.length();
		return voit(p, yeux, point, sol) && (l < 0.2 || voit(p, yeux, point.add(versLesYeux.scale(0.12 / l)), sol));
	}

	private static boolean voit(LocalPlayer p, Vec3 yeux, Vec3 point, BlockPos sol) {
		Vec3 fin = point.add(point.subtract(yeux).normalize().scale(0.3));
		BlockHitResult hit = p.level().clip(new ClipContext(yeux, fin, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
		return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(sol) && hit.getDirection() == Direction.UP;
	}

	/** Un clic droit sur ce sol ouvrirait un écran (coffre, établi…) au lieu de poser la shulker. */
	private static boolean interactif(BlockState sol) {
		Block b = sol.getBlock();
		return sol.hasBlockEntity() || b instanceof CraftingTableBlock || b instanceof LoomBlock || b instanceof CartographyTableBlock
				|| b instanceof StonecutterBlock || b instanceof GrindstoneBlock || b instanceof NoteBlock;
	}

	boolean commencer(LocalPlayer p) {
		echangeSac = -1;
		emplacement = emplacement(p, session.casesASemer());
		if (emplacement == null) {
			return false;
		}
		dechargement = new Dechargement();
		shulkersAvant = compterShulkers(p.getInventory());
		caseAvant = p.getInventory().getSelectedSlot();
		point = null;
		arriveA = -1;
		MoissonClient.LOGGER.info("(moisson) Inventaire plein : rangement de la récolte dans une shulker posée en {}", emplacement.toShortString());
		return true;
	}

	/** Un tick de rangement ; renvoie le rangement terminé (réussi ou non), sinon null. */
	Dechargement tick(Minecraft mc, LocalPlayer p, Set<Item> recolte, Set<Item> graines, int gardees) {
		tick++;
		Dechargement.Vue vue = new Dechargement.Vue();
		Level level = p.level();
		vue.shulkerEnMain = estShulker(p.getMainHandItem());
		vue.blocPose = level.getBlockState(emplacement).getBlock() instanceof ShulkerBoxBlock;
		vue.menuOuvert = p.containerMenu instanceof ShulkerBoxMenu;
		vue.resteATransferer = vue.menuOuvert && aTransferer(p.containerMenu, p.getInventory(), recolte, graines, gardees) != null;
		vue.placeLibre = p.getInventory().getFreeSlot() >= 0;
		vue.shulkerRamassee = compterShulkers(p.getInventory()) >= shulkersAvant;

		Dechargement.Etape avant = dechargement.etape();
		Dechargement.Ordre ordre = dechargement.tick(vue);
		if (Session.trace && dechargement.etape() != avant) {
			MoissonClient.LOGGER.info("(moisson) rangement : {} → {}, case libre {}, posée {}, menu {}", avant, dechargement.etape(),
					p.getInventory().getFreeSlot(), vue.blocPose, vue.menuOuvert);
		}
		switch (ordre) {
			case PRENDRE_SHULKER -> prendreShulker(mc, p);
			case POSER -> {
				BlockPos sol = emplacement.below();
				BlockHitResult hit = viser(p, () -> pointSurLeDessus(p, sol), sol, Direction.UP);
				if (hit != null) {
					cliquer(mc, p, hit);
					point = null;
				}
			}
			case OUVRIR -> {
				BlockHitResult hit = viser(p, () -> pointDans(emplacement), emplacement, null);
				if (hit != null) {
					cliquer(mc, p, hit);
					point = null;
				}
			}
			case TRANSFERER -> {
				Slot slot = aTransferer(p.containerMenu, p.getInventory(), recolte, graines, gardees);
				if (slot != null) {
					mc.gameMode.handleContainerInput(p.containerMenu.containerId, slot.index, 0, ContainerInput.QUICK_MOVE, p);
				}
			}
			case FERMER -> p.closeContainer();
			case CASSER -> {
				if (mc.gameMode.isDestroying()) {
					mc.gameMode.continueDestroyBlock(emplacement, Direction.UP);
					Compat.afterMiningTick(mc.level, p, emplacement, Direction.UP);
				} else {
					BlockHitResult hit = viser(p, () -> pointDans(emplacement), emplacement, null);
					if (hit != null) {
						session.outilPour(p, level.getBlockState(emplacement));
						mc.gameMode.startDestroyBlock(emplacement, hit.getDirection());
						Compat.afterMiningTick(mc.level, p, emplacement, hit.getDirection());
					}
				}
			}
			case APPROCHER -> {
				ItemEntity shulker = shulkerAuSol(p);
				if (shulker != null) {
					marcherVers(mc, p, shulker.position());
				}
			}
			case RIEN -> {
			}
		}
		if (ordre != Dechargement.Ordre.APPROCHER) {
			lacher(mc);
		}
		if (!dechargement.termine()) {
			return null;
		}
		Dechargement fini = dechargement;
		dechargement = null;
		lacher(mc);
		if (echangeSac >= 0 && p.containerMenu == p.inventoryMenu) {
			// Ce qu'on tenait (la houe…) revient dans la barre, la shulker (si elle y est) dans le sac.
			mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, echangeSac, echangeBarre, ContainerInput.SWAP, p);
		}
		echangeSac = -1;
		p.getInventory().setSelectedSlot(caseAvant);
		return fini;
	}

	/** Arrêt de sécurité pendant le rangement : on ferme le coffre, on lâche tout. */
	void interrompre(Minecraft mc, LocalPlayer p) {
		if (dechargement == null) {
			return;
		}
		dechargement = null;
		lacher(mc);
		if (mc.gameMode != null && mc.gameMode.isDestroying()) {
			mc.gameMode.stopDestroyBlock();
		}
		if (p != null && p.containerMenu instanceof ShulkerBoxMenu) {
			p.closeContainer();
		}
	}

	/**
	 * La visée douce vers un point de {@code attendu} (sur la face {@code face}, si donnée) : renvoie ce que
	 * le rayon touche au tick qui suit l'arrivée, s'il touche bien ce bloc ; sinon null (et un autre point).
	 */
	private BlockHitResult viser(LocalPlayer p, java.util.function.Supplier<Vec3> nouveauPoint, BlockPos attendu, Direction face) {
		if (point == null) {
			point = nouveauPoint.get();
			session.geste().nouveauGeste();
			arriveA = -1;
		}
		Vec3 yeux = p.getEyePosition();
		float lacet = Regard.lacet(point.x - yeux.x, point.z - yeux.z);
		float tangage = Regard.tangage(point.x - yeux.x, point.y - yeux.y, point.z - yeux.z);
		if (!Visee.arrive(p.getYRot(), p.getXRot(), lacet, tangage)) {
			float[] r = session.geste().pas(p.getYRot(), p.getXRot(), lacet, tangage, MoissonClient.config().vitesseRegard);
			session.tourner(p, r[0], r[1]);
			arriveA = -1;
			return null;
		}
		if (arriveA < 0) {
			arriveA = tick;
			return null;
		}
		BlockHitResult hit = session.rayon(p);
		if (hit == null || !hit.getBlockPos().equals(attendu) || (face != null && hit.getDirection() != face)) {
			session.viseeRatee();
			point = null;
			return null;
		}
		return hit;
	}

	/** Un point au hasard du dessus, que l'on voit ; à défaut un point sûr. */
	private Vec3 pointSurLeDessus(LocalPlayer p, BlockPos sol) {
		Vec3 point = null;
		for (int i = 0; i < 6; i++) {
			double[] q = session.geste().pointAuHasard(0, 0, 0, 1, 1, 1, 0.2);
			point = new Vec3(sol.getX() + q[0], sol.getY() + 0.95, sol.getZ() + q[2]);
			if (voitBien(p, p.getEyePosition(), point, sol)) {
				return point;
			}
		}
		Vec3 sur = pointVisible(p, p.getEyePosition(), sol);
		return sur == null ? point : sur;
	}

	private Vec3 pointDans(BlockPos pos) {
		double[] q = session.geste().pointAuHasard(0, 0, 0, 1, 1, 1, 0.2);
		return new Vec3(pos.getX() + q[0], pos.getY() + q[1], pos.getZ() + q[2]);
	}

	private static ItemEntity shulkerAuSol(LocalPlayer p) {
		ItemEntity plusProche = null;
		for (ItemEntity item : p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(6), e -> estShulker(e.getItem()))) {
			if (plusProche == null || item.distanceToSqr(p) < plusProche.distanceToSqr(p)) {
				plusProche = item;
			}
		}
		return plusProche;
	}

	/** Avance accroupi vers un point (accroupi : on ne tombe d'aucun bord, donc pas dans l'eau). */
	private void marcherVers(Minecraft mc, LocalPlayer p, Vec3 cible) {
		double dx = cible.x - p.getX();
		double dz = cible.z - p.getZ();
		if (dx * dx + dz * dz < 0.04) {
			lacher(mc);
			return;
		}
		float lacet = Regard.lacet(dx, dz);
		float[] r = session.geste().pas(p.getYRot(), p.getXRot(), lacet, 35f, 20f);
		session.tourner(p, r[0], r[1]);
		Touches.mettre(mc.options.keyShift, true);
		Touches.mettre(mc.options.keyUp, Math.abs(Regard.ecart(p.getYRot(), lacet)) < 35f);
		marche = true;
	}

	private void lacher(Minecraft mc) {
		if (marche) {
			Touches.mettre(mc.options.keyUp, false);
			Touches.mettre(mc.options.keyShift, false);
			marche = false;
		}
	}

	/** Une case de l'inventaire, dans le menu de la shulker, à ranger (et qui a de la place), ou null. */
	private static Slot aTransferer(AbstractContainerMenu menu, Inventory inventory, Set<Item> recolte, Set<Item> graines, int gardees) {
		List<Slot> shulker = new ArrayList<>();
		for (Slot slot : menu.slots) {
			if (slot.container != inventory) {
				shulker.add(slot);
			}
		}
		for (Slot slot : menu.slots) {
			if (slot.container == inventory && rangeable(slot.getItem(), inventory, recolte, graines, gardees)
					&& aDeLaPlacePour(shulker, slot.getItem())) {
				return slot;
			}
		}
		return null;
	}

	private static boolean aDeLaPlacePour(List<Slot> shulker, ItemStack stack) {
		for (Slot slot : shulker) {
			ItemStack dedans = slot.getItem();
			if (dedans.isEmpty() || ItemStack.isSameItemSameComponents(dedans, stack) && dedans.getCount() < dedans.getMaxStackSize()) {
				return true;
			}
		}
		return false;
	}

	/** Met la shulker en main : dans la barre rapide, ou échangée avec une case de la barre. */
	private void prendreShulker(Minecraft mc, LocalPlayer p) {
		Inventory inventory = p.getInventory();
		int caseS = caseShulker(inventory);
		if (caseS < 0) {
			return;
		}
		if (caseS < Inventory.getSelectionSize()) {
			inventory.setSelectedSlot(caseS);
			return;
		}
		int barre = inventory.getSelectedSlot();
		for (int i = 0; i < Inventory.getSelectionSize(); i++) {
			if (inventory.getItem(i).isEmpty()) {
				barre = i;
				break;
			}
		}
		int caseMenu = caseS < Inventory.getSelectionSize() ? InventoryMenu.USE_ROW_SLOT_START + caseS : caseS;
		mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, caseMenu, barre, ContainerInput.SWAP, p);
		inventory.setSelectedSlot(barre);
		echangeSac = caseS;
		echangeBarre = barre;
	}

	private static void cliquer(Minecraft mc, LocalPlayer p, BlockHitResult cible) {
		ItemStack enMain = p.getMainHandItem().copy();
		InteractionResult result = mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, cible);
		Compat.afterUseItemOn(p, InteractionHand.MAIN_HAND, enMain, result);
	}
}

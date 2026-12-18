package fr.piwi.moisson.test;

import fr.piwi.moisson.MoissonClient;
import fr.piwi.moisson.MoissonConfig;
import fr.piwi.moisson.Perf;
import fr.piwi.moisson.Session;
import fr.piwi.moisson.logique.Raison;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.function.BooleanSupplier;

/**
 * Un client avec Moisson se connecte à un serveur dédié (aucun mod côté serveur) et cultive une ferme par
 * famille de cultures. Tout se vérifie côté SERVEUR : les blocs (âge, espèce, orientation), l'inventaire,
 * la terre labourée intacte. Croissance aléatoire coupée (random_tick_speed 0) : seul le mod change les
 * plantes, et la terre ne sèche pas entre la récolte et le semis.
 */
public class MoissonGameTest implements FabricClientGameTest {
	private static final int SOL = 99;
	private static final int PIEDS = 100;

	private ClientGameTestContext ctx;
	private TestDedicatedServerContext server;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		this.ctx = ctx;
		MoissonConfig config = MoissonClient.config();
		config.notificationBureau = false;
		config.sonArret = false;
		config.rayonMonstres = 0;
		config.rayon = 6;
		config.hauteur = 3;

		Properties props = new Properties();
		props.setProperty("spawn-protection", "0");
		props.setProperty("difficulty", "easy");
		props.setProperty("max-tick-time", "-1");
		props.setProperty("server-port", System.getenv().getOrDefault("MOISSON_TEST_PORT", "25593"));
		try (TestDedicatedServerContext server = ctx.worldBuilder().setUseConsistentSettings(true).createServer(props);
			 Connection connection = TestCompat.connect(server)) {
			this.server = server;
			regle(GameRules.RANDOM_TICK_SPEED, 0);
			regle(GameRules.SPAWN_MOBS, false);
			regle(GameRules.ADVANCE_WEATHER, false);
			cmd("gamemode survival @a");
			cmd("time set day");
			cmd("weather clear");

			ble();
			racines();
			verruesEtFin();
			cacao();
			tiges();
			fruits();
			baies();
			poudreDOs();
			grainesDansLInventaire();
			sansGraines();
			terreRetournee();
			inventairePlein();
			arrets();
			cout();
			MoissonClient.LOGGER.info("[test] OK : tous les scénarios sont passés");
		}
	}

	// ------------------------------------------------------------------ scénarios

	/** Blé 5 × 5 autour d'un point d'eau, rien en poche : récolte, ramassage des graines, semis ; puis un 2e cycle. */
	private void ble() {
		int ox = 0;
		terrain(ox);
		List<BlockPos> mures = new ArrayList<>();
		List<BlockPos> jeunes = List.of(new BlockPos(ox - 2, PIEDS, -2), new BlockPos(ox + 2, PIEDS, 2));
		cmd(String.format("fill %d %d -2 %d %d 2 farmland[moisture=7]", ox - 2, SOL, ox + 2, SOL));
		cmd(String.format("setblock %d %d 0 water", ox, SOL));
		for (int x = ox - 2; x <= ox + 2; x++) {
			for (int z = -2; z <= 2; z++) {
				BlockPos pos = new BlockPos(x, PIEDS, z);
				if (x == ox && z == 0) {
					continue;
				}
				if (jeunes.contains(pos)) {
					setblock(pos, "wheat[age=3]");
				} else {
					setblock(pos, "wheat[age=7]");
					mures.add(pos);
				}
			}
		}
		preparer(ox, 5, null);
		activer();
		ctx.waitTicks(60);
		ctx.takeScreenshot("moisson-ble");
		attendre(() -> toutesJeunes(mures, Blocks.WHEAT) || !session().isActive(), 2400, "blé récolté et resemé");
		check(session().isActive(), "coupée pendant le blé (" + session().derniereRaison() + ")");
		check(toutesJeunes(mures, Blocks.WHEAT), "blé pas resemé partout : " + etats(mures));
		for (BlockPos pos : jeunes) {
			check(age(pos) == 3, "plante pas mûre touchée en " + pos + " : " + bloc(pos));
		}
		check(compterServeur("wheat") >= mures.size(), "blé ramassé : " + compterServeur("wheat") + " pour " + mures.size() + " plantes");
		check(terreIntacte(ox - 2, ox + 2, -2, 2, 24), "terre labourée écrasée");
		attendre(() -> session().aResemer() == 0, 200, "fin des vérifications de semis");
		check(session().replantees() >= mures.size(), "replantées côté client : " + session().replantees());
		check(session().nonConfirmees() == 0, session().nonConfirmees() + " semis non confirmés");
		int premierCycle = session().recoltes();
		MoissonClient.LOGGER.info("[test] blé, 1er cycle : {} récoltes, {} replantées, butin {}", premierCycle, session().replantees(), session().butin());

		// La repousse : sans réactiver, tout est récolté de nouveau.
		for (BlockPos pos : mures) {
			setblock(pos, "wheat[age=7]");
		}
		attendre(() -> toutesJeunes(mures, Blocks.WHEAT) && session().recoltes() >= premierCycle + mures.size() || !session().isActive(), 2400, "2e cycle de blé");
		check(session().isActive(), "coupée pendant le 2e cycle (" + session().derniereRaison() + ")");
		check(session().recoltes() >= premierCycle + mures.size(), "2e cycle : " + (session().recoltes() - premierCycle) + " récoltes");
		check(terreIntacte(ox - 2, ox + 2, -2, 2, 24), "terre labourée écrasée au 2e cycle");

		// Coupée : plus rien ne bouge.
		desactiver();
		setblock(mures.getFirst(), "wheat[age=7]");
		ctx.waitTicks(100);
		check(age(mures.getFirst()) == 7, "récolte après l'arrêt");
		MoissonClient.LOGGER.info("[test] OK blé : 2 cycles, {} récoltes", session().recoltes());
	}

	/** Carottes, pommes de terre, betteraves : chacune resemée avec la sienne. */
	private void racines() {
		int ox = 40;
		terrain(ox);
		cmd(String.format("fill %d %d -2 %d %d 2 farmland[moisture=7]", ox - 2, SOL, ox + 2, SOL));
		cmd(String.format("setblock %d %d 0 water", ox, SOL));
		List<BlockPos> carottes = rangee(ox, -2, "carrots[age=7]");
		List<BlockPos> patates = rangee(ox, 2, "potatoes[age=7]");
		List<BlockPos> betteraves = new ArrayList<>();
		for (int x = ox - 2; x <= ox + 2; x++) {
			if (x != ox) {
				BlockPos pos = new BlockPos(x, PIEDS, 0);
				setblock(pos, "beetroots[age=3]");
				betteraves.add(pos);
			}
		}
		preparer(ox, 5, null);
		activer();
		attendre(() -> (toutesJeunes(carottes, Blocks.CARROTS) && toutesJeunes(patates, Blocks.POTATOES)
				&& toutesJeunes(betteraves, Blocks.BEETROOTS)) || !session().isActive(), 2400, "racines resemées");
		check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
		check(toutesJeunes(carottes, Blocks.CARROTS), "carottes : " + etats(carottes));
		check(toutesJeunes(patates, Blocks.POTATOES), "pommes de terre : " + etats(patates));
		check(toutesJeunes(betteraves, Blocks.BEETROOTS), "betteraves : " + etats(betteraves));
		check(compterServeur("carrot") > 0 && compterServeur("potato") > 0 && compterServeur("beetroot") >= betteraves.size(),
				"butin : carottes " + compterServeur("carrot") + ", patates " + compterServeur("potato") + ", betteraves " + compterServeur("beetroot"));
		check(terreIntacte(ox - 2, ox + 2, -2, 2, 24), "terre labourée écrasée");
		desactiver();
		MoissonClient.LOGGER.info("[test] OK racines ({} récoltes, {} replantées)", session().recoltes(), session().replantees());
	}

	/** Verrues du Nether sur sable des âmes ; « s'arrêter quand c'est fini » est demandé. */
	private void verruesEtFin() {
		int ox = 80;
		terrain(ox);
		cmd(String.format("fill %d %d -1 %d %d 1 soul_sand", ox - 1, SOL, ox + 1, SOL));
		List<BlockPos> verrues = new ArrayList<>();
		for (int x = ox - 1; x <= ox + 1; x++) {
			for (int z = -1; z <= 1; z++) {
				BlockPos pos = new BlockPos(x, PIEDS, z);
				setblock(pos, "nether_wart[age=3]");
				verrues.add(pos);
			}
		}
		preparer(ox, 4, null);
		MoissonClient.config().arreterQuandFini = true;
		try {
			activer();
			attendre(() -> !session().isActive(), 2400, "fin des verrues");
			check(session().derniereRaison() == Raison.FINI, "arrêt " + session().derniereRaison() + " au lieu de FINI");
			check(toutesJeunes(verrues, Blocks.NETHER_WART), "verrues : " + etats(verrues));
			check(compterServeur("nether_wart") > 0, "pas de verrues ramassées");
		} finally {
			MoissonClient.config().arreterQuandFini = false;
		}
		MoissonClient.LOGGER.info("[test] OK verrues + arrêt FINI");
	}

	/** Cacao sur un tronc de jungle : resemé sur le bon flanc, à la bonne orientation. */
	private void cacao() {
		int ox = 120;
		terrain(ox);
		cmd(String.format("fill %d %d 0 %d %d 0 jungle_log", ox, PIEDS, ox, PIEDS + 2));
		// FACING = direction du tronc vu depuis la cabosse.
		List<BlockPos> cabosses = List.of(new BlockPos(ox, PIEDS + 1, -1), new BlockPos(ox, PIEDS + 2, 1),
				new BlockPos(ox - 1, PIEDS + 1, 0), new BlockPos(ox + 1, PIEDS, 0));
		setblock(cabosses.get(0), "cocoa[age=2,facing=south]");
		setblock(cabosses.get(1), "cocoa[age=2,facing=north]");
		setblock(cabosses.get(2), "cocoa[age=2,facing=east]");
		setblock(cabosses.get(3), "cocoa[age=2,facing=west]");
		List<Direction> sens = new ArrayList<>();
		for (BlockPos pos : cabosses) {
			sens.add(bloc(pos).getValue(HorizontalDirectionalBlock.FACING));
		}
		preparer(ox + 3, 3, null);
		activer();
		attendre(() -> toutesJeunes(cabosses, Blocks.COCOA) || !session().isActive(), 2400, "cacao resemé");
		check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
		check(toutesJeunes(cabosses, Blocks.COCOA), "cacao : " + etats(cabosses));
		for (int i = 0; i < cabosses.size(); i++) {
			check(bloc(cabosses.get(i)).getValue(HorizontalDirectionalBlock.FACING) == sens.get(i), "cabosse tournée en " + cabosses.get(i));
		}
		check(compterServeur("cocoa_beans") > 0, "pas de fèves ramassées");
		desactiver();
		MoissonClient.LOGGER.info("[test] OK cacao");
	}

	/** Canne à sucre, cactus, bambou : coupés au-dessus du premier bloc, la base reste. */
	private void tiges() {
		int ox = 160;
		terrain(ox);
		List<BlockPos> bases = new ArrayList<>();
		// Canne : sable au bord de l'eau.
		cmd(String.format("fill %d %d -3 %d %d 3 water", ox - 4, SOL, ox - 4, SOL));
		for (int z : new int[]{-2, 0, 2}) {
			setblock(new BlockPos(ox - 3, SOL, z), "sand");
			cmd(String.format("fill %d %d %d %d %d %d sugar_cane", ox - 3, PIEDS, z, ox - 3, PIEDS + 2, z));
			bases.add(new BlockPos(ox - 3, PIEDS, z));
		}
		// Cactus : sable, rien autour.
		for (int z : new int[]{-2, 2}) {
			setblock(new BlockPos(ox + 3, SOL, z), "sand");
			cmd(String.format("fill %d %d %d %d %d %d cactus", ox + 3, PIEDS, z, ox + 3, PIEDS + 2, z));
			bases.add(new BlockPos(ox + 3, PIEDS, z));
		}
		// Bambou : sur de la terre, 4 de haut ; une épée dans la barre pour le couper d'un coup.
		setblock(new BlockPos(ox, SOL, -3), "dirt");
		cmd(String.format("fill %d %d -3 %d %d -3 bamboo", ox, PIEDS, ox, PIEDS + 3));
		bases.add(new BlockPos(ox, PIEDS, -3));
		preparer(ox, 3, "stone_sword");
		activer();
		BooleanSupplier coupees = () -> {
			for (BlockPos base : bases) {
				if (!bloc(base.above()).isAir()) {
					return false;
				}
			}
			return true;
		};
		attendre(() -> (coupees.getAsBoolean() && compterServeur("cactus") >= 4 && compterServeur("sugar_cane") >= 6
				&& compterServeur("bamboo") >= 3) || !session().isActive(), 2400, "tiges coupées et ramassées");
		check(session().isActive(), "coupée (" + session().derniereRaison() + ") : un cactus a piqué ?");
		check(coupees.getAsBoolean(), "pas tout coupé");
		for (BlockPos base : bases) {
			Block b = bloc(base).getBlock();
			check(b == Blocks.SUGAR_CANE || b == Blocks.CACTUS || b == Blocks.BAMBOO, "base cassée en " + base + " : " + bloc(base));
		}
		check(compterServeur("sugar_cane") >= 6, "canne : " + compterServeur("sugar_cane"));
		check(compterServeur("cactus") >= 4, "cactus : " + compterServeur("cactus"));
		check(compterServeur("bamboo") >= 3, "bambou : " + compterServeur("bamboo"));
		desactiver();
		MoissonClient.LOGGER.info("[test] OK tiges (canne, cactus, bambou)");
	}

	/** Melon et citrouille accrochés : le fruit part, la tige reste ; une citrouille posée seule reste. */
	private void fruits() {
		int ox = 200;
		terrain(ox);
		setblock(new BlockPos(ox, SOL, 0), "farmland[moisture=7]");
		setblock(new BlockPos(ox, PIEDS, 0), "attached_melon_stem[facing=east]");
		BlockPos melon = new BlockPos(ox + 1, PIEDS, 0);
		setblock(new BlockPos(ox + 1, SOL, 0), "dirt");
		setblock(melon, "melon");
		setblock(new BlockPos(ox, SOL, 3), "farmland[moisture=7]");
		setblock(new BlockPos(ox, PIEDS, 3), "attached_pumpkin_stem[facing=west]");
		BlockPos citrouille = new BlockPos(ox - 1, PIEDS, 3);
		setblock(new BlockPos(ox - 1, SOL, 3), "dirt");
		setblock(citrouille, "pumpkin");
		BlockPos seule = new BlockPos(ox + 3, PIEDS, -3);
		setblock(seule, "pumpkin");
		preparer(ox - 3, -2, "iron_axe");
		activer();
		attendre(() -> (bloc(melon).isAir() && bloc(citrouille).isAir() && compterServeur("melon_slice") >= 3
				&& compterServeur("pumpkin") >= 1) || !session().isActive(), 2400, "fruits cueillis");
		check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
		check(bloc(melon).isAir() && bloc(citrouille).isAir(), "fruits encore là : " + bloc(melon) + ", " + bloc(citrouille));
		check(bloc(new BlockPos(ox, PIEDS, 0)).getBlock() instanceof StemBlock
				|| bloc(new BlockPos(ox, PIEDS, 0)).getBlock() instanceof AttachedStemBlock, "tige de melon cassée");
		check(bloc(new BlockPos(ox, PIEDS, 3)).getBlock() instanceof StemBlock
				|| bloc(new BlockPos(ox, PIEDS, 3)).getBlock() instanceof AttachedStemBlock, "tige de citrouille cassée");
		check(bloc(seule).getBlock() == Blocks.PUMPKIN, "citrouille sans tige cassée");
		check(compterServeur("melon_slice") >= 3, "tranches de melon : " + compterServeur("melon_slice"));
		check(compterServeur("pumpkin") >= 1, "citrouille : " + compterServeur("pumpkin"));
		desactiver();
		MoissonClient.LOGGER.info("[test] OK fruits");
	}

	/** Baies sucrées : cueillies d'un clic droit (âge 3 → 1), sans se piquer ; un buisson pas mûr reste. */
	private void baies() {
		int ox = 240;
		terrain(ox);
		cmd(String.format("fill %d %d -3 %d %d 3 grass_block", ox - 3, SOL, ox + 3, SOL));
		List<BlockPos> mures = List.of(new BlockPos(ox - 1, PIEDS, 0), new BlockPos(ox + 1, PIEDS, 0), new BlockPos(ox, PIEDS, 2));
		BlockPos jeune = new BlockPos(ox, PIEDS, -2);
		for (BlockPos pos : mures) {
			setblock(pos, "sweet_berry_bush[age=3]");
		}
		setblock(jeune, "sweet_berry_bush[age=1]");
		preparer(ox, 4, null);
		activer();
		attendre(() -> {
			for (BlockPos pos : mures) {
				if (age(pos) != 1) {
					return !session().isActive();
				}
			}
			return compterServeur("sweet_berries") >= 6 || !session().isActive();
		}, 2400, "baies cueillies");
		check(session().isActive(), "coupée (" + session().derniereRaison() + ") : un buisson a piqué ?");
		for (BlockPos pos : mures) {
			check(bloc(pos).getBlock() == Blocks.SWEET_BERRY_BUSH && age(pos) == 1, "buisson en " + pos + " : " + bloc(pos));
		}
		check(age(jeune) == 1, "buisson pas mûr touché");
		check(compterServeur("sweet_berries") >= 6, "baies : " + compterServeur("sweet_berries"));
		check(session().cueillies() >= 3, "cueillies : " + session().cueillies());
		desactiver();
		MoissonClient.LOGGER.info("[test] OK baies");
	}

	/** Poudre d'os en main : le blé qui vient d'être semé pousse, puis il est récolté. */
	private void poudreDOs() {
		int ox = 280;
		terrain(ox);
		cmd(String.format("fill %d %d 0 %d %d 0 farmland[moisture=7]", ox - 2, SOL, ox + 2, SOL));
		setblock(new BlockPos(ox, SOL, 1), "water");
		rangee(ox, 0, "wheat[age=0]");
		preparer(ox, 3, "bone_meal 64");
		MoissonClient.config().poudreDOs = true;
		try {
			activer();
			attendre(() -> session().recoltes() >= 8 || !session().isActive(), 2400, "blé poussé à la poudre d'os et récolté");
			check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
			check(session().engrais() > 0, "pas de poudre d'os utilisée");
			check(compterServeur("bone_meal") < 64, "la poudre d'os n'a pas été dépensée côté serveur");
			check(compterServeur("wheat") >= 8, "blé : " + compterServeur("wheat"));
			desactiver();
			check(terreIntacte(ox - 2, ox + 2, 0, 0, 5), "terre labourée écrasée");
		} finally {
			MoissonClient.config().poudreDOs = false;
		}
		MoissonClient.LOGGER.info("[test] OK poudre d'os ({} doses, {} récoltes)", session().engrais(), session().recoltes());
	}

	/** Barre rapide pleine, carottes au fond de l'inventaire : elles sont amenées dans la barre pour semer. */
	private void grainesDansLInventaire() {
		int ox = 320;
		terrain(ox);
		cmd(String.format("fill %d %d 0 %d %d 0 farmland[moisture=7]", ox - 1, SOL, ox + 1, SOL));
		setblock(new BlockPos(ox, SOL, 1), "water");
		List<BlockPos> carottes = rangee(ox, 0, "carrots[age=7]", 1);
		preparer(ox, 3, null);
		// Barre rapide pleine de pierre ; rien ne tombe, pour que la seule source de carottes soit l'inventaire.
		for (int slot = 0; slot < 9; slot++) {
			cmd("item replace entity @p hotbar." + slot + " with stone 64");
		}
		cmd("item replace entity @p inventory.11 with carrot 5");
		regle(GameRules.BLOCK_DROPS, false);
		try {
			ctx.waitTicks(10);
			activer();
			attendre(() -> toutesJeunes(carottes, Blocks.CARROTS) || !session().isActive(), 1200, "carottes resemées depuis l'inventaire");
			check(toutesJeunes(carottes, Blocks.CARROTS), "carottes : " + etats(carottes));
			check(compterServeur("carrot") == 5 - carottes.size(), "carottes restantes : " + compterServeur("carrot"));
			boolean dansLaBarre = server.computeOnServer(s -> {
				Inventory inv = joueur(s).getInventory();
				for (int slot = 0; slot < Inventory.SELECTION_SIZE; slot++) {
					if (inv.getItem(slot).is(item("carrot"))) {
						return true;
					}
				}
				return false;
			});
			check(dansLaBarre, "les carottes ne sont pas passées dans la barre rapide");
			desactiver();
		} finally {
			regle(GameRules.BLOCK_DROPS, true);
		}
		MoissonClient.LOGGER.info("[test] OK graines prises dans l'inventaire");
	}

	/** Rien ne tombe (block_drops coupé) et rien en poche : impossible de resemer, arrêt GRAINES. */
	private void sansGraines() {
		int ox = 360;
		terrain(ox);
		cmd(String.format("fill %d %d 0 %d %d 0 farmland[moisture=7]", ox - 1, SOL, ox + 1, SOL));
		setblock(new BlockPos(ox, SOL, 1), "water");
		List<BlockPos> ble = rangee(ox, 0, "wheat[age=7]", 1);
		preparer(ox, 3, null);
		regle(GameRules.BLOCK_DROPS, false);
		try {
			activer();
			attendre(() -> !session().isActive(), 600, "arrêt sans graines");
			check(session().derniereRaison() == Raison.GRAINES, "arrêt " + session().derniereRaison() + " au lieu de GRAINES");
			for (BlockPos pos : ble) {
				check(bloc(pos).isAir(), "blé encore là en " + pos);
			}
			check(terreIntacte(ox - 1, ox + 1, 0, 0, 3), "terre labourée écrasée");
		} finally {
			regle(GameRules.BLOCK_DROPS, true);
		}
		MoissonClient.LOGGER.info("[test] OK arrêt sans graines");
	}

	/** La terre redevient de la terre après la récolte : on oublie ce semis, sans s'acharner. */
	private void terreRetournee() {
		int ox = 400;
		terrain(ox);
		setblock(new BlockPos(ox, SOL, 0), "farmland[moisture=7]");
		setblock(new BlockPos(ox + 1, SOL, 0), "water");
		BlockPos ble = new BlockPos(ox, PIEDS, 0);
		setblock(ble, "wheat[age=7]");
		preparer(ox, 3, null);
		regle(GameRules.BLOCK_DROPS, false);
		try {
			activer();
			attendre(() -> bloc(ble).isAir(), 400, "blé cassé");
			setblock(ble.below(), "dirt");
			cmd("give @p wheat_seeds 4");
			ctx.waitTicks(150);
			check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
			check(bloc(ble).isAir(), "semé sur de la terre ? " + bloc(ble));
			check(session().aResemer() == 0, session().aResemer() + " semis encore en attente");
			check(session().nonConfirmees() == 0, "s'acharne : " + session().nonConfirmees() + " semis non confirmés");
			check(compterServeur("wheat_seeds") == 4, "graines dépensées : " + compterServeur("wheat_seeds"));
			desactiver();
		} finally {
			regle(GameRules.BLOCK_DROPS, true);
		}
		MoissonClient.LOGGER.info("[test] OK terre retournée");
	}

	/** Inventaire plein de pierre : la récolte reste au sol, arrêt INVENTAIRE. */
	private void inventairePlein() {
		int ox = 440;
		terrain(ox);
		cmd(String.format("fill %d %d 0 %d %d 0 farmland[moisture=7]", ox - 1, SOL, ox + 1, SOL));
		setblock(new BlockPos(ox, SOL, 1), "water");
		rangee(ox, 0, "wheat[age=7]", 1);
		preparer(ox, 3, null);
		cmd("give @p stone " + 64 * 36);
		ctx.waitTicks(10);
		activer();
		attendre(() -> !session().isActive(), 1200, "arrêt inventaire plein");
		check(session().derniereRaison() == Raison.INVENTAIRE, "arrêt " + session().derniereRaison() + " au lieu de INVENTAIRE");
		MoissonClient.LOGGER.info("[test] OK arrêt inventaire plein");
	}

	/** Dégâts, monstre, téléportation : la ferme se coupe toute seule. */
	private void arrets() {
		int ox = 480;
		terrain(ox);
		preparer(ox, 0, null);
		activer();
		ctx.waitTicks(20);
		cmd("damage @p 2 minecraft:generic");
		attendreArret(Raison.DEGATS);

		preparer(ox, 0, null);
		MoissonClient.config().rayonMonstres = 8;
		try {
			activer();
			ctx.waitTicks(20);
			cmd(String.format("summon zombie %d.5 %d %d.5 {NoAI:1b,PersistenceRequired:1b}", ox + 5, PIEDS, 0));
			attendreArret(Raison.MONSTRE);
		} finally {
			MoissonClient.config().rayonMonstres = 0;
			cmd("kill @e[type=zombie]");
		}

		preparer(ox, 0, null);
		activer();
		ctx.waitTicks(20);
		cmd(String.format("tp @a %d.5 %d 8.5", ox, PIEDS));
		attendreArret(Raison.TELEPORTATION);
	}

	private void cout() {
		MoissonClient.LOGGER.info("[test] coût : {} ms par tick en moyenne (max {} ms, {} ticks)",
				Perf.TICK.moyenneMs(), Perf.TICK.maxMs(), Perf.TICK.nombre());
		check(Perf.TICK.nombre() > 1000, "pas de mesures");
		check(Perf.TICK.moyenneMs() < 1.0, "tick trop cher : " + Perf.TICK.moyenneMs() + " ms");
	}

	// ------------------------------------------------------------------ outils

	/** Une dalle de pierre vide autour de (ox, 0), au niveau du sol, avec de l'air au-dessus. */
	private void terrain(int ox) {
		cmd(String.format("fill %d %d -9 %d %d 9 stone", ox - 9, SOL - 2, ox + 9, SOL));
		cmd(String.format("fill %d %d -9 %d %d 9 air", ox - 9, PIEDS, ox + 9, PIEDS + 10));
	}

	/** Une rangée de plantes en z sur la terre labourée (la case d'eau est sautée). */
	private List<BlockPos> rangee(int ox, int z, String plante) {
		return rangee(ox, z, plante, 2);
	}

	private List<BlockPos> rangee(int ox, int z, String plante, int demi) {
		List<BlockPos> liste = new ArrayList<>();
		for (int x = ox - demi; x <= ox + demi; x++) {
			BlockPos pos = new BlockPos(x, PIEDS, z);
			if (bloc(pos.below()).getBlock() != Blocks.FARMLAND) {
				continue;
			}
			setblock(pos, plante);
			liste.add(pos);
		}
		return liste;
	}

	/** Le joueur à (ox, z), soigné, inventaire vide (sauf l'objet donné), ferme auto coupée. */
	private void preparer(int ox, int z, String objet) {
		if (session().isActive()) {
			desactiver();
		}
		cmd("kill @e[type=!player]");
		cmd("clear @a");
		cmd("effect clear @a");
		cmd("effect give @a instant_health 1 5 true");
		cmd("effect give @a saturation 1 5 true");
		if (objet != null) {
			cmd("give @a " + objet);
		}
		cmd(String.format("tp @a %d.5 %d %d.5 180 30", ox, PIEDS, z));
		ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
		BlockPos ici = new BlockPos(ox, PIEDS, z);
		attendre(() -> ctx.computeOnClient(mc -> mc.level != null && mc.level.hasChunkAt(ici)
				&& mc.player.blockPosition().distManhattan(ici) <= 1), 400, "arrivée du joueur");
		ctx.waitTicks(30);
	}

	private void activer() {
		ctx.getInput().pressKey(MoissonClient.toggleKey());
		ctx.waitTicks(5);
		check(session().isActive(), "la ferme auto ne s'est pas activée (" + session().derniereRaison() + ")");
	}

	private void desactiver() {
		ctx.getInput().pressKey(MoissonClient.toggleKey());
		ctx.waitTicks(5);
		check(!session().isActive(), "la ferme auto ne s'est pas coupée");
		check(session().derniereRaison() == Raison.MANUEL, "arrêt inattendu : " + session().derniereRaison());
	}

	private void attendreArret(Raison attendue) {
		attendre(() -> !session().isActive(), 60, "arrêt " + attendue);
		check(session().derniereRaison() == attendue, "arrêt " + session().derniereRaison() + " au lieu de " + attendue);
		MoissonClient.LOGGER.info("[test] OK arrêt {}", attendue);
	}

	private void attendre(BooleanSupplier condition, int maxTicks, String quoi) {
		for (int t = 0; t < maxTicks; t += 10) {
			if (condition.getAsBoolean()) {
				return;
			}
			ctx.waitTicks(10);
		}
		check(condition.getAsBoolean(), "pas de " + quoi + " en " + maxTicks + " ticks (état : " + session().etat()
				+ ", récoltes " + session().recoltes() + ", à resemer " + session().aResemer() + ")");
	}

	private void cmd(String commande) {
		server.runCommand(commande);
	}

	private void setblock(BlockPos pos, String bloc) {
		cmd(String.format("setblock %d %d %d %s", pos.getX(), pos.getY(), pos.getZ(), bloc));
	}

	private <T> void regle(GameRule<T> regle, T valeur) {
		server.runOnServer(s -> s.getGlobalGameRules().set(regle, valeur, s));
	}

	private BlockState bloc(BlockPos pos) {
		return server.computeOnServer(s -> s.overworld().getBlockState(pos));
	}

	private int age(BlockPos pos) {
		BlockState s = bloc(pos);
		if (s.getBlock() instanceof CropBlock crop) {
			return crop.getAge(s);
		}
		if (s.getBlock() instanceof NetherWartBlock) {
			return s.getValue(NetherWartBlock.AGE);
		}
		if (s.getBlock() instanceof CocoaBlock) {
			return s.getValue(CocoaBlock.AGE);
		}
		if (s.getBlock() instanceof SweetBerryBushBlock) {
			return s.getValue(SweetBerryBushBlock.AGE);
		}
		return -1;
	}

	/** Toutes ces cases portent une jeune plante (âge 0) de cette espèce. */
	private boolean toutesJeunes(List<BlockPos> positions, Block espece) {
		for (BlockPos pos : positions) {
			BlockState s = bloc(pos);
			if (s.getBlock() != espece || age(pos) != 0) {
				return false;
			}
		}
		return true;
	}

	private String etats(List<BlockPos> positions) {
		StringBuilder sb = new StringBuilder();
		for (BlockPos pos : positions) {
			sb.append(pos.toShortString()).append('=').append(bloc(pos)).append(' ');
		}
		return sb.toString();
	}

	/** Autant de terre labourée qu'au départ dans ce rectangle (personne ne l'a écrasée en sautant). */
	private boolean terreIntacte(int x0, int x1, int z0, int z1, int attendu) {
		int n = server.computeOnServer(s -> {
			int c = 0;
			for (int x = x0; x <= x1; x++) {
				for (int z = z0; z <= z1; z++) {
					if (s.overworld().getBlockState(new BlockPos(x, SOL, z)).getBlock() == Blocks.FARMLAND) {
						c++;
					}
				}
			}
			return c;
		});
		if (n != attendu) {
			MoissonClient.LOGGER.warn("[test] terre labourée : {} au lieu de {}", n, attendu);
		}
		return n == attendu;
	}

	private static Item item(String id) {
		return BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(id));
	}

	private static ServerPlayer joueur(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	/** Nombre de cet objet dans l'inventaire, côté serveur. */
	private int compterServeur(String id) {
		Item item = item(id);
		return server.computeOnServer(s -> {
			Inventory inv = joueur(s).getInventory();
			int n = 0;
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack stack = inv.getItem(i);
				if (stack.is(item)) {
					n += stack.getCount();
				}
			}
			return n;
		});
	}

	private static Session session() {
		return MoissonClient.session();
	}

	/** Connexion au serveur de test (l'API change entre 26.1.2 et 26.3, voir TestCompat). */
	interface Connection extends AutoCloseable {
		@Override
		void close();
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}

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

import fr.piwi.moisson.Fichiers;
import fr.piwi.moisson.compat.Compat;
import fr.piwi.moisson.reglages.ModMenuIntegration;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ItemContainerContents;

import java.nio.file.Files;
import java.nio.file.Path;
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

	/** MOISSON_SCENARIOS=tiges,fruits : seulement ceux-là (tous par défaut). */
	private static final java.util.Set<String> SCENARIOS = java.util.Set.of(
			System.getenv().getOrDefault("MOISSON_SCENARIOS", "").split(",")).stream()
			.filter(x -> !x.isBlank()).collect(java.util.stream.Collectors.toSet());

	private ClientGameTestContext ctx;
	private Path journal;
	private TestDedicatedServerContext server;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		this.ctx = ctx;
		MoissonConfig config = MoissonClient.config();
		config.notificationBureau = false;
		config.sonArret = false;
		config.rayonMonstres = 0;
		config.rayon = 8;
		config.hauteur = 3;
		Session.trace = true;
		Path dossierJeu = ctx.computeOnClient(mc -> mc.gameDirectory.toPath());
		Fichiers.etatForce = dossierJeu.resolve("moisson/etat-test.json");
		journal = Fichiers.journal(dossierJeu);
		try {
			Files.deleteIfExists(journal);
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}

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

			scenario("ble", this::ble);
			scenario("grande", this::grandeFerme);
			scenario("ligne", this::ligne);
			scenario("allers", this::allersRetours);
			scenario("droite", this::ligneDroite);
			scenario("droiteretour", this::ligneAllerRetour);
			scenario("rangee", this::rangeeCommeALaMain);
			scenario("rangeetrous", this::rangeeAvecTrous);
			scenario("rangeeplein", this::rangeeInventairePlein);
			scenario("rangeeobstacles", this::rangeeAvecObstacles);
			scenario("rangeegraines", this::rangeeBonneGraine);
			scenario("racines", this::racines);
			scenario("verrues", this::verruesEtFin);
			scenario("cacao", this::cacao);
			scenario("tiges", this::tiges);
			scenario("fruits", this::fruits);
			scenario("baies", this::baies);
			scenario("poudre", this::poudreDOs);
			scenario("inventaire", this::grainesDansLInventaire);
			scenario("sansgraines", this::sansGraines);
			scenario("terre", this::terreRetournee);
			scenario("refus", this::recolteAnnulee);
			scenario("semisrefuse", this::semisRefuse);
			scenario("plein", this::inventairePlein);
			scenario("shulker", this::rangementShulker);
			scenario("shulkerchamp", this::shulkerEnPleinChamp);
			scenario("shulkersacplein", this::shulkerSansPlacePourLaReprendre);
			scenario("outil", this::outilPresqueCasse);
			scenario("chute", this::chuteDansLaRigole);
			scenario("grandchamp", this::tresGrandChamp);
			scenario("journal", this::journalEtEtat);
			scenario("shulkercoupee", this::shulkerInterrompue);
			scenario("reglages", this::ecranDeReglages);
			scenario("arrets", this::arrets);
			scenario("commande", this::commandes);
			if (SCENARIOS.isEmpty()) {
				cout();
			}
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
		// Resemé partout ET tout ramassé (le mod va chercher ce qui est tombé après avoir semé).
		attendre(() -> (toutesJeunes(mures, Blocks.WHEAT) && compterServeur("wheat") >= mures.size()) || !session().isActive(),
				4800, "blé récolté, resemé et ramassé");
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
		attendre(() -> toutesJeunes(mures, Blocks.WHEAT) && session().recoltes() >= premierCycle + mures.size() || !session().isActive(), 4800, "2e cycle de blé");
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

	/**
	 * Une vraie ferme : 15 × 15 de blé mûr d'un coup, coupée en deux par une rigole d'eau qu'il faut
	 * contourner par les bouts. Tout est récolté et resemé, sans écraser la terre, et sans saccade.
	 */
	private void grandeFerme() {
		int ox = 520;
		terrain(ox);
		cmd(String.format("fill %d %d -7 %d %d 7 farmland[moisture=7]", ox - 7, SOL, ox + 7, SOL));
		cmd(String.format("fill %d %d 0 %d %d 0 water", ox - 6, SOL, ox + 6, SOL));
		cmd(String.format("fill %d %d -7 %d %d 7 wheat[age=7]", ox - 7, PIEDS, ox + 7, PIEDS));
		cmd(String.format("fill %d %d 0 %d %d 0 air", ox - 6, PIEDS, ox + 6, PIEDS));
		List<BlockPos> ble = new ArrayList<>();
		for (int x = ox - 7; x <= ox + 7; x++) {
			for (int z = -7; z <= 7; z++) {
				if (z != 0 || Math.abs(x - ox) == 7) {
					ble.add(new BlockPos(x, PIEDS, z));
				}
			}
		}
		check(ble.size() == 212, ble.size() + " plantes");
		// Au milieu de la ferme, comme on s'en sert : la zone (rayon 8 ici) la couvre tout entière.
		preparer(ox, -1, null);
		Perf.TICK.remettreAZero();
		activer();
		ctx.waitTicks(200);
		ctx.takeScreenshot("moisson-grande-ferme");
		// Chaque tick, la caméra : jamais un saut (vitesse maximale du réglage), un regard qui varie.
		Camera camera = new Camera();
		camera.mesurer(ctx.computeOnClient(mc -> new float[] {mc.player.getYRot(), mc.player.getXRot()}));
		boolean fini = false;
		for (int t = 0; t < 15000 && !fini; t++) {
			ctx.waitTicks(1);
			camera.mesurer(ctx.computeOnClient(mc -> new float[] {mc.player.getYRot(), mc.player.getXRot()}));
			if (t % 20 == 0) {
				fini = (toutesJeunes(ble, Blocks.WHEAT) && solPropre(ox)) || !session().isActive();
			}
		}
		check(fini, "grande ferme pas finie : " + ble.stream().filter(pos -> bloc(pos).getBlock() != Blocks.WHEAT || age(pos) != 0)
				.map(pos -> pos.toShortString() + " serveur " + bloc(pos) + " / " + bloc(pos.below()) + ", client "
						+ ctx.computeOnClient(mc -> mc.level.getBlockState(pos) + " / " + mc.level.getBlockState(pos.below())))
				.toList());
		MoissonClient.LOGGER.info("[test] caméra (grande) : {}, {} visées ratées", camera, session().viseesRatees());
		check(camera.sautMax <= MoissonClient.config().vitesseRegard + 0.5f, "saut de caméra de " + camera.sautMax + "°");
		check(camera.tangages.size() >= 20, "regard figé : " + camera.tangages.size() + " tangages");
		check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
		check(terreIntacte(ox - 7, ox + 7, -7, 7, 225 - 13), "terre labourée écrasée");
		check(compterServeur("wheat") >= ble.size(), "blé : " + compterServeur("wheat"));
		MoissonClient.LOGGER.info("[test] grande ferme : {} récoltes, {} replantées, coût {} ms par tick (max {} ms)",
				session().recoltes(), session().replantees(), Perf.TICK.moyenneMs(), Perf.TICK.maxMs());
		check(Perf.TICK.moyenneMs() < 1.0, "tick trop cher : " + Perf.TICK.moyenneMs() + " ms");
		check(Perf.TICK.maxMs() < 50, "saccade : un tick à " + Perf.TICK.maxMs() + " ms");
		desactiver();
		MoissonClient.LOGGER.info("[test] OK grande ferme");
	}

	/**
	 * Une rangée de 100 blés mûrs le long d'une rigole, le joueur au milieu, rayon 50 (/moisson rayon 50 ;
	 * on mesure ce que coûte une zone aussi grande). MOISSON_VIDEO=1 : une image tous
	 * les 2 ticks (10 images/s = temps réel) pour en faire une vidéo.
	 */
	private void ligne() {
		int ox = 760;
		terrain(ox, 52);
		cmd(String.format("fill %d %d 0 %d %d 0 farmland[moisture=7]", ox - 50, SOL, ox + 49, SOL));
		cmd(String.format("fill %d %d 1 %d %d 1 water", ox - 50, SOL, ox + 49, SOL));
		cmd(String.format("fill %d %d 0 %d %d 0 wheat[age=7]", ox - 50, PIEDS, ox + 49, PIEDS));
		List<BlockPos> ble = new ArrayList<>();
		for (int x = ox - 50; x <= ox + 49; x++) {
			ble.add(new BlockPos(x, PIEDS, 0));
		}
		preparer(ox, -1, null);
		cmd("time set noon");
		MoissonConfig c = MoissonClient.config();
		int rayon = c.rayon;
		c.rayon = 50;
		boolean video = "1".equals(System.getenv("MOISSON_VIDEO"));
		try {
			Perf.TICK.remettreAZero();
			activer();
			long debut = ctx.computeOnClient(mc -> mc.level.getGameTime());
			int image = 0;
			boolean fini = false;
			for (int t = 0; t < 12000 && !fini; t += 2) {
				if (video) {
					ctx.takeScreenshot(String.format("ligne-%04d", image++));
				}
				ctx.waitTicks(2);
				if (t % 20 == 0) {
					fini = (toutesJeunes(ble, Blocks.WHEAT) && solPropre(ox, 52)) || !session().isActive();
				}
			}
			long ticks = ctx.computeOnClient(mc -> mc.level.getGameTime()) - debut;
			if (video) {
				for (int i = 0; i < 20; i++) {
					ctx.takeScreenshot(String.format("ligne-%04d", image++));
					ctx.waitTicks(2);
				}
			}
			MoissonClient.LOGGER.info("[test] ligne de 100 : {} récoltes, {} replantées, {} s de jeu, coût {} ms par tick (max {} ms), {} images",
					session().recoltes(), session().replantees(), ticks / 20, Perf.TICK.moyenneMs(), Perf.TICK.maxMs(), image);
			check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
			check(toutesJeunes(ble, Blocks.WHEAT), "pas resemé : " + ble.stream().filter(pos -> age(pos) != 0).count());
			check(terreIntacte(ox - 50, ox + 49, 0, 0, 100), "terre labourée écrasée");
			check(compterServeur("wheat") >= 100, "blé : " + compterServeur("wheat"));
			check(Perf.TICK.moyenneMs() < 1.0, "tick trop cher : " + Perf.TICK.moyenneMs() + " ms");
			desactiver();
		} finally {
			c.rayon = rayon;
		}
		MoissonClient.LOGGER.info("[test] OK ligne de 100");
	}

	/**
	 * Un champ en longueur (25 × 7) coupé par une rigole, le joueur au bord : le champ est détecté en entier
	 * (bien au-delà du rayon), parcouru en allers-retours (2 couloirs), tout est récolté, resemé, ramassé.
	 */
	private void allersRetours() {
		int ox = 900;
		terrain(ox, 16);
		cmd(String.format("fill %d %d -3 %d %d 3 farmland[moisture=7]", ox - 12, SOL, ox + 12, SOL));
		cmd(String.format("fill %d %d 0 %d %d 0 water", ox - 12, SOL, ox + 12, SOL));
		cmd(String.format("fill %d %d -3 %d %d 3 wheat[age=7]", ox - 12, PIEDS, ox + 12, PIEDS));
		cmd(String.format("fill %d %d 0 %d %d 0 air", ox - 12, PIEDS, ox + 12, PIEDS));
		List<BlockPos> ble = new ArrayList<>();
		for (int x = ox - 12; x <= ox + 12; x++) {
			for (int z = -3; z <= 3; z++) {
				if (z != 0) {
					ble.add(new BlockPos(x, PIEDS, z));
				}
			}
		}
		preparer(ox - 14, -3, "iron_hoe");
		activer();
		check(session().couloirs() == 2, "couloirs : " + session().couloirs());
		double xDepart = ctx.computeOnClient(mc -> mc.player.getX());
		double xMin = Double.MAX_VALUE;
		double xMax = -Double.MAX_VALUE;
		int demiTours = 0;
		double dernierX = ctx.computeOnClient(mc -> mc.player.getX());
		int sens = 0;
		boolean fini = false;
		Camera camera = new Camera();
		for (int t = 0; t < 14000 && !fini; t += 20) {
			for (int i = 0; i < 20; i++) {
				ctx.waitTicks(1);
				camera.mesurer(ctx.computeOnClient(mc -> new float[] {mc.player.getYRot(), mc.player.getXRot()}));
			}
			double x = ctx.computeOnClient(mc -> mc.player.getX());
			xMin = Math.min(xMin, x);
			xMax = Math.max(xMax, x);
			if (Math.abs(x - dernierX) > 2) {
				int s = x > dernierX ? 1 : -1;
				if (sens != 0 && s != sens) {
					demiTours++;
				}
				sens = s;
				dernierX = x;
			}
			fini = (toutesJeunes(ble, Blocks.WHEAT) && solPropre(ox, 16)) || !session().isActive();
			// Il suit la rangée : au bout de 15 s, il a avancé (il ne fait pas tout autour de lui d'abord).
			if (t == 300) {
				check(xMax - xDepart >= 3, "n'avance pas le long du couloir : " + (xMax - xDepart) + " blocs en 15 s");
			}
		}
		MoissonClient.LOGGER.info("[test] allers-retours : {} récoltes, {} replantées, x de {} à {}, {} demi-tours",
				session().recoltes(), session().replantees(), xMin, xMax, demiTours);
		MoissonClient.LOGGER.info("[test] caméra (allers) : {}, {} visées ratées", camera, session().viseesRatees());
		check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
		check(fini, "pas fini : " + ble.stream().filter(pos -> age(pos) != 0)
				.map(pos -> pos.toShortString() + " serveur " + bloc(pos) + " sur " + bloc(pos.below())
						+ " client " + ctx.computeOnClient(mc -> mc.level.getBlockState(pos)))
				.toList());
		check(terreIntacte(ox - 12, ox + 12, -3, 3, 25 * 6), "terre labourée écrasée");
		check(xMin <= ox - 9 && xMax >= ox + 9, "n'a pas parcouru le champ d'un bout à l'autre : x de " + xMin + " à " + xMax);
		check(demiTours >= 1, "pas d'aller-retour (" + demiTours + " demi-tours)");
		check(session().recoltesHoue() >= session().recoltes() - 2, "récoltes à la houe : " + session().recoltesHoue() + " sur " + session().recoltes());
		boolean grainesEnMainGauche = server.computeOnServer(s -> joueur(s).getOffhandItem().is(item("wheat_seeds")));
		check(grainesEnMainGauche, "les graines ne sont pas passées en main secondaire");
		desactiver();
		MoissonClient.LOGGER.info("[test] OK allers-retours");
	}

	/**
	 * Ligne droite (F7) : joueur au bout d'une bande de blé de 5 × 30, regardant le long ; une autre rangée
	 * mûre à côté (hors de la bande) doit rester intacte. Il va jusqu'au bout et s'arrête là.
	 */
	private double xLePlusLoin;

	private void ligneDroite() {
		int ox = 980;
		terrain(ox, 18);
		cmd(String.format("fill %d %d -2 %d %d 7 farmland[moisture=7]", ox - 14, SOL, ox + 15, SOL));
		cmd(String.format("fill %d %d -2 %d %d 2 wheat[age=7]", ox - 14, PIEDS, ox + 15, PIEDS));
		cmd(String.format("fill %d %d 6 %d %d 7 wheat[age=7]", ox - 14, PIEDS, ox + 15, PIEDS));
		List<BlockPos> bande = new ArrayList<>();
		List<BlockPos> voisine = new ArrayList<>();
		for (int x = ox - 14; x <= ox + 15; x++) {
			for (int z = -2; z <= 2; z++) {
				bande.add(new BlockPos(x, PIEDS, z));
			}
			voisine.add(new BlockPos(x, PIEDS, 6));
			voisine.add(new BlockPos(x, PIEDS, 7));
		}
		preparer(ox - 16, 0, "iron_hoe");
		// Regarder vers +X (le long de la bande).
		cmd(String.format(java.util.Locale.ROOT, "tp @a %.1f %d 0.5 -90 30", ox - 15.5, PIEDS));
		ctx.waitTicks(10);
		MoissonClient.config().ligneRetour = false;
		MoissonClient.config().rangee = false;
		try {
			ctx.getInput().pressKey(MoissonClient.ligneKey());
			ctx.waitTicks(5);
			check(session().isActive() && session().ligneDroite(), "la ligne droite ne s'est pas lancée (" + session().derniereRaison() + ")");
			// Le plus loin atteint : au bout, il peut revenir finir une case restée derrière.
			double[] plusLoin = {-Double.MAX_VALUE};
			attendre(() -> {
				plusLoin[0] = Math.max(plusLoin[0], ctx.computeOnClient(mc -> mc.player.getX()));
				return !session().isActive();
			}, 12000, "bout de la ligne", () -> "pas resemé " + bande.stream().filter(pos -> age(pos) != 0).count());
			xLePlusLoin = plusLoin[0];
		} finally {
			MoissonClient.config().ligneRetour = true;
			MoissonClient.config().rangee = true;
		}
		check(session().derniereRaison() == Raison.LIGNE, "arrêt " + session().derniereRaison() + " au lieu de LIGNE");
		check(toutesJeunes(bande, Blocks.WHEAT), "bande pas resemée : " + bande.stream().filter(pos -> age(pos) != 0).count());
		check(voisine.stream().allMatch(pos -> age(pos) == 7), "la rangée d'à côté a été touchée");
		double x = xLePlusLoin;
		check(x >= ox + 10, "pas allé au bout : x = " + x + " au plus loin");
		check(session().recoltesHoue() >= session().recoltes() - 2, "houe : " + session().recoltesHoue() + " sur " + session().recoltes());
		MoissonClient.LOGGER.info("[test] OK ligne droite ({} récoltes, {} replantées, arrivé en x = {})", session().recoltes(), session().replantees(), x);
	}

	/**
	 * Ligne droite avec retour (/moisson ligne) : champ de 30 × 13, joueur au coin regardant le long. Aller,
	 * décalage d'un couloir, retour à côté, et ainsi de suite jusqu'au bord : tout est récolté et resemé.
	 */
	private void ligneAllerRetour() {
		int ox = 1040;
		terrain(ox, 18);
		cmd(String.format("fill %d %d -2 %d %d 10 farmland[moisture=7]", ox - 14, SOL, ox + 15, SOL));
		cmd(String.format("fill %d %d -2 %d %d 10 wheat[age=7]", ox - 14, PIEDS, ox + 15, PIEDS));
		List<BlockPos> champ = new ArrayList<>();
		for (int x = ox - 14; x <= ox + 15; x++) {
			for (int z = -2; z <= 10; z++) {
				champ.add(new BlockPos(x, PIEDS, z));
			}
		}
		preparer(ox - 16, 0, "iron_hoe");
		cmd(String.format(java.util.Locale.ROOT, "tp @a %.1f %d 0.5 -90 30", ox - 15.5, PIEDS));
		ctx.waitTicks(10);
		MoissonClient.config().rangee = false;
		try {
			ctx.runOnClient(mc -> mc.getConnection().sendCommand("moisson ligne"));
			attendre(() -> session().isActive(), 40, "démarrage de la ligne");
			attendre(() -> !session().isActive(), 24000, "fin des allers-retours",
					() -> "lignes " + session().lignesFaites() + ", pas resemé " + champ.stream().filter(pos -> age(pos) != 0).count());
		} finally {
			MoissonClient.config().rangee = true;
		}
		check(session().derniereRaison() == Raison.LIGNE, "arrêt " + session().derniereRaison() + " au lieu de LIGNE");
		check(session().lignesFaites() >= 3, "seulement " + session().lignesFaites() + " lignes");
		check(toutesJeunes(champ, Blocks.WHEAT), "champ pas resemé : " + champ.stream().filter(pos -> age(pos) != 0).count());
		check(terreIntacte(ox - 14, ox + 15, -2, 10, 30 * 13), "terre labourée écrasée");
		MoissonClient.LOGGER.info("[test] OK ligne aller-retour ({} lignes, {} récoltes)", session().lignesFaites(), session().recoltes());
	}

	/**
	 * Rangée comme à la main (F7, réglage par défaut) : 4 rangées de 30 blés, une rigole au milieu. Chaque
	 * rangée est cassée à l'aller, resemée au retour, puis on passe à la voisine (la rigole sautée) ; tout est
	 * récolté, resemé et ramassé, à la houe, sans écraser la terre, et la caméra reste douce.
	 */
	private void rangeeCommeALaMain() {
		int ox = 1100;
		terrain(ox, 18);
		cmd(String.format("fill %d %d 0 %d %d 4 farmland[moisture=7]", ox - 14, SOL, ox + 15, SOL));
		cmd(String.format("fill %d %d 2 %d %d 2 water", ox - 14, SOL, ox + 15, SOL));
		List<BlockPos> champ = new ArrayList<>();
		for (int z : new int[] {0, 1, 3, 4}) {
			cmd(String.format("fill %d %d %d %d %d %d wheat[age=7]", ox - 14, PIEDS, z, ox + 15, PIEDS, z));
			for (int x = ox - 14; x <= ox + 15; x++) {
				champ.add(new BlockPos(x, PIEDS, z));
			}
		}
		preparer(ox - 16, 0, "iron_hoe");
		cmd("time set noon");
		cmd(String.format(java.util.Locale.ROOT, "tp @a %.1f %d 0.5 -90 30", ox - 15.5, PIEDS));
		ctx.waitTicks(10);
		ctx.getInput().pressKey(MoissonClient.ligneKey());
		ctx.waitTicks(5);
		check(session().isActive() && session().ligneDroite(), "la rangée ne s'est pas lancée (" + session().derniereRaison() + ")");
		Camera camera = new Camera();
		boolean fini = false;
		// MOISSON_VIDEO=1 : une image tous les 2 ticks (10 images/s = temps réel) sur les deux premières rangées.
		boolean video = "1".equals(System.getenv("MOISSON_VIDEO"));
		int image = 0;
		for (int t = 0; t < 20000 && !fini; t++) {
			ctx.waitTicks(1);
			camera.mesurer(ctx.computeOnClient(mc -> new float[] {mc.player.getYRot(), mc.player.getXRot()}));
			if (video && t % 2 == 0 && session().lignesFaites() <= 2) {
				ctx.takeScreenshot(String.format("rangee-%04d", image++));
			}
			if (t % 20 == 0) {
				fini = !session().isActive();
			}
		}
		MoissonClient.LOGGER.info("[test] rangée : {} récoltes, {} replantées, {} rangées, {} houe ; caméra : {}, {} visées ratées",
				session().recoltes(), session().replantees(), session().lignesFaites(), session().recoltesHoue(), camera, session().viseesRatees());
		check(fini, "pas fini : " + session().etat() + ", pas resemé " + champ.stream().filter(pos -> age(pos) != 0).count());
		check(session().derniereRaison() == Raison.LIGNE, "arrêt " + session().derniereRaison() + " au lieu de LIGNE");
		check(session().lignesFaites() == 4, session().lignesFaites() + " rangées au lieu de 4");
		check(toutesJeunes(champ, Blocks.WHEAT), "pas resemé : " + champ.stream().filter(pos -> age(pos) != 0)
				.map(pos -> pos.toShortString() + " " + bloc(pos) + " sur " + bloc(pos.below())).toList());
		check(terreIntacte(ox - 14, ox + 15, 0, 4, 30 * 5 - 30), "terre labourée écrasée");
		check(session().recoltesHoue() >= session().recoltes() - 2, "houe : " + session().recoltesHoue() + " sur " + session().recoltes());
		check(camera.sautMax <= MoissonClient.config().vitesseRegard + 0.5f, "saut de caméra de " + camera.sautMax + "°");
		attendre(() -> solPropre(ox, 18), 200, "blé ramassé");
		MoissonClient.LOGGER.info("[test] OK rangée comme à la main ({} s)", camera.ticks / 20);
	}

	/**
	 * Rangée avec des trous (cases de terre nue laissées par un arrêt précédent) : un trou devant et tout le
	 * début de la rangée derrière le point de départ. Il sème les trous avec la plante de la rangée, finit
	 * la partie derrière lui avant de passer à la rangée voisine, et tout le champ finit semé.
	 */
	private void rangeeAvecTrous() {
		int ox = 1160;
		terrain(ox, 18);
		cmd(String.format("fill %d %d 0 %d %d 1 farmland[moisture=7]", ox - 14, SOL, ox + 15, SOL));
		cmd(String.format("fill %d %d 0 %d %d 1 wheat[age=7]", ox - 14, PIEDS, ox + 15, PIEDS));
		cmd(String.format("fill %d %d 0 %d %d 0 air", ox - 14, PIEDS, ox - 8, PIEDS));
		cmd(String.format("fill %d %d 0 %d %d 0 air", ox + 2, PIEDS, ox + 5, PIEDS));
		List<BlockPos> champ = new ArrayList<>();
		for (int z = 0; z <= 1; z++) {
			for (int x = ox - 14; x <= ox + 15; x++) {
				champ.add(new BlockPos(x, PIEDS, z));
			}
		}
		preparer(ox - 7, 0, "iron_hoe");
		cmd(String.format(java.util.Locale.ROOT, "tp @a %.1f %d 0.5 -90 30", ox - 6.5, PIEDS));
		ctx.waitTicks(10);
		ctx.getInput().pressKey(MoissonClient.ligneKey());
		ctx.waitTicks(5);
		check(session().isActive() && session().ligneDroite(), "la rangée ne s'est pas lancée (" + session().derniereRaison() + ")");
		attendre(() -> !session().isActive(), 8000, "fin des rangées",
				() -> "pas semé " + champ.stream().filter(pos -> bloc(pos).getBlock() != Blocks.WHEAT).map(BlockPos::toShortString).toList());
		MoissonClient.LOGGER.info("[test] rangée avec trous : {} récoltes, {} replantées, {} rangées",
				session().recoltes(), session().replantees(), session().lignesFaites());
		check(session().derniereRaison() == Raison.LIGNE, "arrêt " + session().derniereRaison() + " au lieu de LIGNE");
		check(toutesJeunes(champ, Blocks.WHEAT), "pas semé : " + champ.stream().filter(pos -> age(pos) != 0)
				.map(pos -> pos.toShortString() + " " + bloc(pos)).toList());
		check(terreIntacte(ox - 14, ox + 15, 0, 1, 60), "terre labourée écrasée");
		MoissonClient.LOGGER.info("[test] OK rangée avec trous");
	}

	/**
	 * Rangée, inventaire presque plein (comme sur un vrai serveur avec des pommes de terre) : quand plus rien
	 * ne rentre, il ne s'arrête pas en laissant des cases cassées sans semis. Il fait demi-tour, resème tout
	 * ce qu'il a cassé, puis s'arrête (INVENTAIRE) : aucune case de terre nue.
	 */
	private void rangeeInventairePlein() {
		int ox = 1220;
		terrain(ox, 18);
		cmd(String.format("fill %d %d 0 %d %d 0 farmland[moisture=7]", ox - 14, SOL, ox + 15, SOL));
		cmd(String.format("fill %d %d 0 %d %d 0 wheat[age=7]", ox - 14, PIEDS, ox + 15, PIEDS));
		List<BlockPos> rangee = new ArrayList<>();
		for (int x = ox - 14; x <= ox + 15; x++) {
			rangee.add(new BlockPos(x, PIEDS, 0));
		}
		preparer(ox - 16, 0, "iron_hoe");
		// Des graines d'avance (comme ses pommes de terre), puis de la pierre : il reste une case libre.
		cmd("give @p wheat_seeds 64");
		cmd("give @p stone " + 64 * 33);
		cmd(String.format(java.util.Locale.ROOT, "tp @a %.1f %d 0.5 -90 30", ox - 15.5, PIEDS));
		ctx.waitTicks(10);
		ctx.getInput().pressKey(MoissonClient.ligneKey());
		ctx.waitTicks(5);
		check(session().isActive(), "la rangée ne s'est pas lancée (" + session().derniereRaison() + ")");
		attendre(() -> !session().isActive(), 6000, "arrêt inventaire plein");
		MoissonClient.LOGGER.info("[test] rangée inventaire plein : {} récoltes, {} replantées, arrêt {}",
				session().recoltes(), session().replantees(), session().derniereRaison());
		check(session().derniereRaison() == Raison.INVENTAIRE, "arrêt " + session().derniereRaison() + " au lieu de INVENTAIRE");
		check(session().recoltes() > 0 && session().recoltes() < 30, session().recoltes() + " récoltes");
		List<String> nues = rangee.stream().filter(pos -> bloc(pos).getBlock() != Blocks.WHEAT).map(BlockPos::toShortString).toList();
		check(nues.isEmpty(), "cases cassées laissées sans semis : " + nues);
		MoissonClient.LOGGER.info("[test] OK rangée inventaire plein");
	}

	/**
	 * F7 sur un champ 9 × 9 plein d'obstacles : la source d'eau au milieu, un muret et un buisson de baies en
	 * travers d'autres rangées. Il en fait le tour, finit chaque rangée, ne se pique pas et s'arrête au bord.
	 */
	private void rangeeAvecObstacles() {
		int ox = 1340;
		terrain(ox);
		cmd(String.format("fill %d %d -4 %d %d 4 farmland[moisture=7]", ox - 4, SOL, ox + 4, SOL));
		cmd(String.format("fill %d %d -4 %d %d 4 wheat[age=7]", ox - 4, PIEDS, ox + 4, PIEDS));
		BlockPos muret = new BlockPos(ox - 1, PIEDS, 2);
		BlockPos buisson = new BlockPos(ox + 1, PIEDS, -2);
		setblock(new BlockPos(ox, PIEDS, 0), "air");
		setblock(new BlockPos(ox, SOL, 0), "water");
		setblock(muret, "cobblestone_wall");
		setblock(buisson, "sweet_berry_bush[age=1]");
		List<BlockPos> ble = new ArrayList<>();
		for (int x = ox - 4; x <= ox + 4; x++) {
			for (int z = -4; z <= 4; z++) {
				BlockPos pos = new BlockPos(x, PIEDS, z);
				if (!pos.equals(muret) && !pos.equals(buisson) && !(x == ox && z == 0)) {
					ble.add(pos);
				}
			}
		}
		preparer(ox - 6, -4, "iron_hoe");
		cmd("give @p wheat_seeds 16");
		cmd(String.format(java.util.Locale.ROOT, "tp @a %.1f %d -3.5 -90 30", ox - 5.5, PIEDS));
		ctx.waitTicks(10);
		ctx.getInput().pressKey(MoissonClient.ligneKey());
		ctx.waitTicks(5);
		check(session().isActive(), "la rangée ne s'est pas lancée (" + session().derniereRaison() + ")");
		attendre(() -> !session().isActive(), 6000, "fin des rangées avec obstacles", () -> "rangées " + session().lignesFaites() + ", blé " + etats(ble));
		MoissonClient.LOGGER.info("[test] rangée avec obstacles : {} récoltes, {} replantées, {} rangées, arrêt {}",
				session().recoltes(), session().replantees(), session().lignesFaites(), session().derniereRaison());
		check(session().derniereRaison() == Raison.LIGNE, "arrêt " + session().derniereRaison() + " au lieu de LIGNE");
		check(session().lignesFaites() == 9, session().lignesFaites() + " rangées au lieu de 9");
		check(toutesJeunes(ble, Blocks.WHEAT), "pas resemé : " + ble.stream().filter(pos -> age(pos) != 0)
				.map(pos -> pos.toShortString() + " " + bloc(pos) + " sur " + bloc(pos.below())).toList());
		MoissonClient.LOGGER.info("[test] OK rangée avec obstacles");
	}

	/**
	 * Une rangée de blé, puis une de jeunes carottes avec deux trous : les trous reçoivent des carottes, pas
	 * le blé de la rangée d'avant. Avec « resemer » coupé, il ne sème rien.
	 */
	private void rangeeBonneGraine() {
		int ox = 1380;
		terrain(ox);
		cmd(String.format("fill %d %d 0 %d %d 1 farmland[moisture=7]", ox - 4, SOL, ox + 4, SOL));
		cmd(String.format("fill %d %d 0 %d %d 0 wheat[age=7]", ox - 4, PIEDS, ox + 4, PIEDS));
		cmd(String.format("fill %d %d 1 %d %d 1 carrots[age=1]", ox - 4, PIEDS, ox + 4, PIEDS));
		List<BlockPos> trous = List.of(new BlockPos(ox - 2, PIEDS, 1), new BlockPos(ox + 2, PIEDS, 1));
		trous.forEach(pos -> setblock(pos, "air"));
		preparer(ox - 6, 0, "iron_hoe");
		cmd("give @p wheat_seeds 32");
		cmd("give @p carrot 16");
		cmd(String.format(java.util.Locale.ROOT, "tp @a %.1f %d 0.5 -90 30", ox - 5.5, PIEDS));
		ctx.waitTicks(10);
		ctx.getInput().pressKey(MoissonClient.ligneKey());
		ctx.waitTicks(5);
		attendre(() -> !session().isActive(), 4000, "fin des deux rangées");
		check(trous.stream().allMatch(pos -> bloc(pos).getBlock() == Blocks.CARROTS), "trous : " + trous.stream().map(this::bloc).toList());

		setblock(trous.getFirst(), "air");
		MoissonClient.config().replanter = false;
		try {
			cmd(String.format(java.util.Locale.ROOT, "tp @a %.1f %d 1.5 -90 30", ox - 5.5, PIEDS));
			ctx.waitTicks(10);
			ctx.getInput().pressKey(MoissonClient.ligneKey());
			ctx.waitTicks(5);
			attendre(() -> !session().isActive(), 4000, "fin de la rangée sans semis");
		} finally {
			MoissonClient.config().replanter = true;
		}
		check(bloc(trous.getFirst()).isAir(), "semé alors que « resemer » est coupé");
		MoissonClient.LOGGER.info("[test] OK rangée, bonne graine");
	}

	/**
	 * F8 au milieu d'un champ de terre labourée 13 × 13, sac presque plein, la shulker au fond du sac : il va
	 * poser la shulker au bord du champ, revient, finit le champ, et la houe est de retour dans la barre.
	 */
	private void shulkerEnPleinChamp() {
		int ox = 1420;
		terrain(ox);
		cmd(String.format("fill %d %d -6 %d %d 6 farmland[moisture=7]", ox - 6, SOL, ox + 6, SOL));
		cmd(String.format("fill %d %d -6 %d %d 6 wheat[age=7]", ox - 6, PIEDS, ox + 6, PIEDS));
		List<BlockPos> ble = new ArrayList<>();
		for (int x = ox - 6; x <= ox + 6; x++) {
			for (int z = -6; z <= 6; z++) {
				ble.add(new BlockPos(x, PIEDS, z));
			}
		}
		preparer(ox, 0, "iron_hoe");
		for (int i = 1; i < 9; i++) {
			cmd("item replace entity @a hotbar." + i + " with stone 64");
		}
		// Trois cases libres : elles se remplissent vite, plusieurs rangements de suite.
		for (int i = 0; i < 23; i++) {
			cmd("item replace entity @a inventory." + i + " with stone 64");
		}
		cmd("item replace entity @a inventory.25 with shulker_box");
		ctx.waitTicks(10);
		activer();
		attendre(() -> (toutesJeunes(ble, Blocks.WHEAT) && session().shulkersRemplis() >= 1) || !session().isActive(), 14000, "champ fini avec rangement",
				() -> "shulkers " + session().shulkersRemplis() + ", pas resemé " + ble.stream().filter(pos -> age(pos) != 0).count());
		check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
		check(session().shulkersRemplis() >= 1, "rien rangé");
		check(compterServeur("shulker_box") == 1, "shulkers dans l'inventaire : " + compterServeur("shulker_box"));
		check(terreIntacte(ox - 6, ox + 6, -6, 6, 169), "terre labourée écrasée (ou shulker posée dessus)");
		boolean houe = server.computeOnServer(srv -> {
			Inventory inv = joueur(srv).getInventory();
			for (int i = 0; i < 9; i++) {
				if (inv.getItem(i).is(item("iron_hoe"))) {
					return true;
				}
			}
			return false;
		});
		check(houe, "la houe n'est pas revenue dans la barre rapide");
		desactiver();
		MoissonClient.LOGGER.info("[test] OK shulker en plein champ ({} rangements)", session().shulkersRemplis());
	}

	/** Le sac se remplit pendant que la shulker est posée : elle reste posée (à l'abri), et le message dit où. */
	private void shulkerSansPlacePourLaReprendre() {
		int ox = 1460;
		terrain(ox);
		cmd(String.format("fill %d %d -1 %d %d 1 farmland[moisture=7]", ox - 1, SOL, ox + 1, SOL));
		cmd(String.format("fill %d %d -1 %d %d 1 wheat[age=7]", ox - 1, PIEDS, ox + 1, PIEDS));
		preparer(ox, 3, "shulker_box");
		cmd("give @p stone " + 64 * 33);
		ctx.waitTicks(10);
		activer();
		java.util.function.BooleanSupplier posee = () -> server.computeOnServer(srv -> {
			for (BlockPos pos : BlockPos.betweenClosed(ox - 5, PIEDS, -5, ox + 5, PIEDS + 1, 6)) {
				if (srv.overworld().getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.ShulkerBoxBlock) {
					return true;
				}
			}
			return false;
		});
		boolean vue = false;
		boolean ouvert = false;
		boolean rempli = false;
		for (int t = 0; t < 4800 && session().isActive(); t++) {
			ctx.waitTicks(1);
			vue |= posee.getAsBoolean();
			ouvert |= ctx.computeOnClient(mc -> mc.player.containerMenu != mc.player.inventoryMenu);
			if (ouvert && !rempli && ctx.computeOnClient(mc -> mc.player.containerMenu == mc.player.inventoryMenu)) {
				// La shulker est refermée ; juste avant qu'elle soit cassée, le butin d'à côté remplit le sac.
				rempli = true;
				// (Au tick même de la fermeture, le jeu perdrait la mise à jour de la case.)
				ctx.waitTicks(5);
				cmd("give @a cobblestone 640");
			}
		}
		check(vue, "la shulker n'a jamais été posée");
		check(session().derniereRaison() == Raison.SHULKER, "arrêt " + session().derniereRaison() + " au lieu de SHULKER");
		check(posee.getAsBoolean(), "la shulker n'est plus posée");
		check(session().detailArret() != null, "le message ne dit pas où est la shulker");
		cmd(String.format("fill %d %d -5 %d %d 6 air replace shulker_box", ox - 5, PIEDS, ox + 5, PIEDS + 1));
		MoissonClient.LOGGER.info("[test] OK shulker laissée posée, sac plein");
	}

	/** Une hache à trois points de la casse en main : le melon est cueilli sans elle. */
	private void outilPresqueCasse() {
		int ox = 1500;
		terrain(ox);
		BlockPos melon = new BlockPos(ox + 1, PIEDS, 0);
		setblock(new BlockPos(ox + 1, SOL, 0), "dirt");
		setblock(melon, "melon");
		setblock(new BlockPos(ox, SOL, 0), "farmland[moisture=7]");
		setblock(new BlockPos(ox, PIEDS, 0), "attached_melon_stem[facing=east]");
		preparer(ox - 2, -2, "iron_axe[damage=247]");
		activer();
		attendre(() -> bloc(melon).isAir() || !session().isActive(), 2400, "melon cueilli");
		check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
		int usure = server.computeOnServer(srv -> joueur(srv).getInventory().getItem(0).getDamageValue());
		check(compterServeur("iron_axe") == 1 && usure == 247, "la hache presque cassée a servi (usure " + usure + ")");
		desactiver();
		MoissonClient.LOGGER.info("[test] OK outil presque cassé épargné");
	}

	/**
	 * Poussé quinze fois dans la rigole pendant les allers-retours : il en ressort chaque fois en quelques
	 * secondes et sans écraser une seule case de terre labourée.
	 */
	private void chuteDansLaRigole() {
		int ox = 1540;
		terrain(ox, 14);
		cmd(String.format("fill %d %d -3 %d %d 3 farmland[moisture=7]", ox - 10, SOL, ox + 10, SOL));
		cmd(String.format("fill %d %d 0 %d %d 0 water", ox - 10, SOL, ox + 10, SOL));
		cmd(String.format("fill %d %d -3 %d %d 3 wheat[age=7]", ox - 10, PIEDS, ox + 10, PIEDS));
		cmd(String.format("fill %d %d 0 %d %d 0 air", ox - 10, PIEDS, ox + 10, PIEDS));
		preparer(ox - 12, -3, "iron_hoe");
		cmd("give @p wheat_seeds 64");
		MoissonClient.config().arretTeleportation = false;
		int pire = 0;
		try {
			activer();
			for (int i = 0; i < 15; i++) {
				ctx.waitTicks(30);
				cmd(String.format(java.util.Locale.ROOT, "tp @a %.1f %.1f 0.5", ox - 7 + i + 0.5, SOL + 0.2));
				ctx.waitTicks(3);
				int t = 0;
				while (ctx.computeOnClient(mc -> mc.player.getY() < PIEDS - 0.2) && t < 200) {
					ctx.waitTicks(1);
					t++;
				}
				check(t < 200, "resté dans la rigole en " + (ox - 7 + i));
				check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
				pire = Math.max(pire, t);
			}
		} finally {
			MoissonClient.config().arretTeleportation = true;
		}
		check(terreIntacte(ox - 10, ox + 10, -3, 3, 21 * 6), "terre labourée écrasée en sortant de l'eau");
		desactiver();
		MoissonClient.LOGGER.info("[test] OK quinze chutes dans la rigole (sortie en {} ticks au pire), terre intacte", pire);
	}

	/**
	 * F8 au centre d'un champ de 121 × 121 (14 641 plantes) : le champ est détecté en entier, il rejoint le
	 * premier couloir au coin, à 85 blocs, et aucun tick ne fait sauter une image.
	 */
	private void tresGrandChamp() {
		int ox = 1700;
		int d = 60;
		cmd(String.format("forceload add %d %d %d %d", ox - d - 4, -d - 4, ox + d + 4, d + 4));
		for (int y : new int[] {SOL - 1, SOL}) {
			cmd(String.format("fill %d %d %d %d %d %d stone", ox - d - 4, y, -d - 4, ox + d + 4, y, d + 4));
		}
		for (int y = PIEDS; y <= PIEDS + 3; y++) {
			cmd(String.format("fill %d %d %d %d %d %d air", ox - d - 4, y, -d - 4, ox + d + 4, y, d + 4));
		}
		cmd(String.format("fill %d %d %d %d %d %d farmland[moisture=7]", ox - d, SOL, -d, ox + d, SOL, d));
		cmd(String.format("fill %d %d %d %d %d %d wheat[age=7]", ox - d, PIEDS, -d, ox + d, PIEDS, d));
		preparer(ox, 0, "iron_hoe");
		// Tout le champ doit être chargé chez le client avant d'activer.
		attendre(() -> ctx.computeOnClient(mc -> mc.level.getBlockState(new BlockPos(ox - d, PIEDS, -d)).getBlock() == Blocks.WHEAT
				&& mc.level.getBlockState(new BlockPos(ox + d, PIEDS, d)).getBlock() == Blocks.WHEAT), 1200, "champ chargé");
		activer();
		Perf.TICK.remettreAZero();
		attendre(() -> session().recoltes() >= 20 || !session().isActive(), 3000, "premier couloir d'un très grand champ");
		check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
		double[] depart = ctx.computeOnClient(mc -> new double[] {Math.abs(mc.player.getX() - ox), Math.abs(mc.player.getZ())});
		MoissonClient.LOGGER.info("[test] très grand champ : {} couloirs, à {} × {} blocs du centre, {} ms par tick (max {} ms)",
				session().couloirs(), Math.round(depart[0]), Math.round(depart[1]), Perf.TICK.moyenneMs(), Perf.TICK.maxMs());
		check(Math.max(depart[0], depart[1]) > 45, "il n'a pas rejoint le premier couloir");
		check(session().passage() <= 2, "des couloirs ont été sautés (point " + session().passage() + ")");
		check(Perf.TICK.moyenneMs() < 4, "tick trop cher : " + Perf.TICK.moyenneMs() + " ms");
		check(Perf.TICK.maxMs() < 60, "un tick de " + Perf.TICK.maxMs() + " ms");
		desactiver();
		cmd(String.format("forceload remove %d %d %d %d", ox - d - 4, -d - 4, ox + d + 4, d + 4));
		MoissonClient.LOGGER.info("[test] OK très grand champ");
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
				&& toutesJeunes(betteraves, Blocks.BEETROOTS) && solPropre(ox)) || !session().isActive(), 4800, "racines resemées et ramassées");
		check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
		check(toutesJeunes(carottes, Blocks.CARROTS), "carottes : " + etats(carottes));
		check(toutesJeunes(patates, Blocks.POTATOES), "pommes de terre : " + etats(patates));
		check(toutesJeunes(betteraves, Blocks.BEETROOTS), "betteraves : " + etats(betteraves));
		// Chaque plante donne au moins un de ses fruits ; une carotte ou une patate par case est resemée.
		int carottesRamassees = session().butin().getOrDefault(item("carrot"), 0);
		int patatesRamassees = session().butin().getOrDefault(item("potato"), 0);
		check(carottesRamassees >= carottes.size() && patatesRamassees >= patates.size() && compterServeur("beetroot") >= betteraves.size(),
				"butin : carottes " + carottesRamassees + ", patates " + patatesRamassees + ", betteraves " + compterServeur("beetroot"));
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
			attendre(() -> !session().isActive(), 4800, "fin des verrues");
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
		attendre(() -> (toutesJeunes(cabosses, Blocks.COCOA) && solPropre(ox)) || !session().isActive(), 4800, "cacao resemé et ramassé");
		check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
		check(toutesJeunes(cabosses, Blocks.COCOA), "cacao : " + etats(cabosses));
		for (int i = 0; i < cabosses.size(); i++) {
			check(bloc(cabosses.get(i)).getValue(HorizontalDirectionalBlock.FACING) == sens.get(i), "cabosse tournée en " + cabosses.get(i));
		}
		check(session().butin().getOrDefault(item("cocoa_beans"), 0) >= cabosses.size(), "fèves ramassées : " + session().butin());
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
		// Le cactus qui retombe sur un cactus brûle (vanilla) : on n'en exige qu'un.
		attendre(() -> (coupees.getAsBoolean() && compterServeur("cactus") >= 1 && compterServeur("sugar_cane") >= 6
				&& compterServeur("bamboo") >= 3 && solPropre(ox)) || !session().isActive(), 4800, "tiges coupées et ramassées",
				() -> "coupées " + coupees.getAsBoolean() + ", canne " + compterServeur("sugar_cane") + ", cactus " + compterServeur("cactus")
						+ ", bambou " + compterServeur("bamboo") + ", sol propre " + solPropre(ox) + ", bases " + etats(bases)
						+ ", au-dessus " + etats(bases.stream().map(BlockPos::above).toList()));
		check(session().isActive(), "coupée (" + session().derniereRaison() + ") : un cactus a piqué ?");
		check(coupees.getAsBoolean(), "pas tout coupé");
		for (BlockPos base : bases) {
			Block b = bloc(base).getBlock();
			check(b == Blocks.SUGAR_CANE || b == Blocks.CACTUS || b == Blocks.BAMBOO, "base cassée en " + base + " : " + bloc(base));
		}
		check(compterServeur("sugar_cane") >= 6, "canne : " + compterServeur("sugar_cane"));
		check(compterServeur("cactus") >= 1, "cactus : " + compterServeur("cactus"));
		check(compterServeur("bamboo") >= 3, "bambou : " + compterServeur("bamboo"));
		desactiver();
		MoissonClient.LOGGER.info("[test] OK tiges (canne, cactus, bambou)");
	}

	/** Melon et citrouille accrochés : le fruit part, la tige reste ; une citrouille posée seule reste. */
	private void fruits() {
		int ox = 200;
		terrain(ox);
		// Le fruit d'abord : setblock ajuste la tige à ses voisins, sans fruit elle redeviendrait une tige libre.
		BlockPos melon = new BlockPos(ox + 1, PIEDS, 0);
		setblock(new BlockPos(ox + 1, SOL, 0), "dirt");
		setblock(melon, "melon");
		setblock(new BlockPos(ox, SOL, 0), "farmland[moisture=7]");
		setblock(new BlockPos(ox, PIEDS, 0), "attached_melon_stem[facing=east]");
		BlockPos citrouille = new BlockPos(ox - 1, PIEDS, 3);
		setblock(new BlockPos(ox - 1, SOL, 3), "dirt");
		setblock(citrouille, "pumpkin");
		setblock(new BlockPos(ox, SOL, 3), "farmland[moisture=7]");
		setblock(new BlockPos(ox, PIEDS, 3), "attached_pumpkin_stem[facing=west]");
		check(bloc(new BlockPos(ox, PIEDS, 0)).getBlock() instanceof AttachedStemBlock, "tige de melon pas accrochée : " + bloc(new BlockPos(ox, PIEDS, 0)));
		BlockPos seule = new BlockPos(ox + 3, PIEDS, -3);
		setblock(seule, "pumpkin");
		preparer(ox - 3, -2, "iron_axe");
		activer();
		attendre(() -> (bloc(melon).isAir() && bloc(citrouille).isAir() && compterServeur("melon_slice") >= 3
				&& compterServeur("pumpkin") >= 1) || !session().isActive(), 4800, "fruits cueillis");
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
			return (compterServeur("sweet_berries") >= 6 && solPropre(ox)) || !session().isActive();
		}, 4800, "baies cueillies");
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
			attendre(() -> (session().recoltes() >= 8 && compterServeur("wheat") >= 8) || !session().isActive(), 4800,
					"blé poussé à la poudre d'os, récolté et ramassé");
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
			attendre(() -> toutesJeunes(carottes, Blocks.CARROTS) || !session().isActive(), 2400, "carottes resemées depuis l'inventaire", () -> etats(carottes) + " carottes " + compterServeur("carrot"));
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

	/**
	 * Un plugin qui annule la récolte (le blé revient mûr aussitôt) : le mod essaie 3 fois puis laisse la
	 * case tranquille, sans s'arrêter ni s'acharner.
	 */
	private void recolteAnnulee() {
		int ox = 560;
		terrain(ox);
		setblock(new BlockPos(ox, SOL, 0), "farmland[moisture=7]");
		setblock(new BlockPos(ox + 1, SOL, 0), "water");
		BlockPos ble = new BlockPos(ox, PIEDS, 0);
		setblock(ble, "wheat[age=7]");
		preparer(ox, 3, null);
		regle(GameRules.BLOCK_DROPS, false);
		try {
			activer();
			int restaurations = 0;
			int dernier = 0;
			for (int t = 0; t < 600; t++) {
				ctx.waitTicks(1);
				if (age(ble) != 7) {
					setblock(ble, "wheat[age=7]");
					restaurations++;
					dernier = t;
				}
			}
			MoissonClient.LOGGER.info("[test] récolte annulée {} fois, dernière au tick {}, refusées : {}", restaurations, dernier, session().recoltesRefusees());
			check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
			check(session().recoltesRefusees() == 1, "récoltes refusées : " + session().recoltesRefusees());
			check(restaurations >= 3 && restaurations <= 4, "s'acharne ou abandonne trop tôt : " + restaurations + " récoltes annulées");
			check(dernier < 400, "encore une récolte au tick " + dernier);
			desactiver();
		} finally {
			regle(GameRules.BLOCK_DROPS, true);
		}
		MoissonClient.LOGGER.info("[test] OK récolte annulée par le serveur");
	}

	/** Un plugin qui refuse le semis (la jeune pousse disparaît) : 3 essais, puis « semis refusé » au panneau. */
	private void semisRefuse() {
		int ox = 600;
		terrain(ox);
		setblock(new BlockPos(ox, SOL, 0), "farmland[moisture=7]");
		setblock(new BlockPos(ox + 1, SOL, 0), "water");
		BlockPos ble = new BlockPos(ox, PIEDS, 0);
		setblock(ble, "wheat[age=7]");
		preparer(ox, 3, "wheat_seeds 10");
		regle(GameRules.BLOCK_DROPS, false);
		try {
			activer();
			int refus = 0;
			for (int t = 0; t < 600; t++) {
				ctx.waitTicks(1);
				if (bloc(ble).getBlock() == Blocks.WHEAT && age(ble) == 0) {
					setblock(ble, "air");
					refus++;
				}
			}
			MoissonClient.LOGGER.info("[test] semis refusé {} fois, non confirmés : {}", refus, session().nonConfirmees());
			check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
			check(refus == 3, refus + " semis tentés au lieu de 3");
			check(session().nonConfirmees() == 1, "semis non confirmés : " + session().nonConfirmees());
			check(compterServeur("wheat_seeds") == 10 - refus, "graines : " + compterServeur("wheat_seeds"));
			check(session().aResemer() == 0, "semis encore en attente");
			desactiver();
		} finally {
			regle(GameRules.BLOCK_DROPS, true);
		}
		MoissonClient.LOGGER.info("[test] OK semis refusé par le serveur");
	}

	/**
	 * Inventaire presque plein de pierre, une shulker vide dans le sac : la récolte part dans la shulker
	 * (posée à côté, jamais sur la terre labourée), la shulker revient dans l'inventaire, la ferme continue.
	 */
	private void rangementShulker() {
		int ox = 640;
		terrain(ox);
		cmd(String.format("fill %d %d -1 %d %d 1 farmland[moisture=7]", ox - 1, SOL, ox + 1, SOL));
		setblock(new BlockPos(ox, SOL, 0), "water");
		List<BlockPos> ble = new ArrayList<>();
		for (int x = ox - 1; x <= ox + 1; x++) {
			for (int z = -1; z <= 1; z++) {
				if (x != ox || z != 0) {
					BlockPos pos = new BlockPos(x, PIEDS, z);
					setblock(pos, "wheat[age=7]");
					ble.add(pos);
				}
			}
		}
		preparer(ox, 3, "shulker_box");
		// 33 piles de pierre : il reste deux cases vides, que le blé et les graines remplissent.
		cmd("give @p stone " + 64 * 33);
		ctx.waitTicks(10);
		activer();
		attendre(() -> (toutesJeunes(ble, Blocks.WHEAT) && session().shulkersRemplis() >= 1 && solPropre(ox)) || !session().isActive(),
				4800, "récolte rangée en shulker", () -> "shulkers remplies " + session().shulkersRemplis());
		check(session().isActive(), "coupée (" + session().derniereRaison() + ")");
		check(toutesJeunes(ble, Blocks.WHEAT), "blé pas resemé : " + etats(ble));
		check(terreIntacte(ox - 1, ox + 1, -1, 1, 8), "terre labourée écrasée (ou shulker posée dessus)");
		// La shulker est revenue dans l'inventaire, avec du blé dedans ; aucune shulker posée dans le monde.
		int bleDansShulker = server.computeOnServer(srv -> {
			Inventory inv = joueur(srv).getInventory();
			int n = 0;
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack st = inv.getItem(i);
				if (st.is(item("shulker_box"))) {
					for (ItemStack dedans : st.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItemCopyStream().toList()) {
						if (dedans.is(item("wheat"))) {
							n += dedans.getCount();
						}
					}
				}
			}
			return n;
		});
		check(compterServeur("shulker_box") == 1, "shulkers dans l'inventaire : " + compterServeur("shulker_box"));
		check(bleDansShulker > 0, "pas de blé dans la shulker");
		boolean posee = server.computeOnServer(srv -> {
			for (BlockPos pos : BlockPos.betweenClosed(ox - 4, SOL, -4, ox + 4, PIEDS + 2, 4)) {
				if (srv.overworld().getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.ShulkerBoxBlock) {
					return true;
				}
			}
			return false;
		});
		check(!posee, "une shulker est restée posée");
		desactiver();
		MoissonClient.LOGGER.info("[test] OK rangement en shulker ({} blés dedans)", bleDansShulker);
	}

	/**
	 * Un coup reçu pendant le rangement, la shulker posée : arrêt DÉGÂTS, et le message dit où elle est
	 * restée (on ne la perd pas de vue).
	 */
	private void shulkerInterrompue() {
		int ox = 680;
		terrain(ox);
		cmd(String.format("fill %d %d -1 %d %d 1 farmland[moisture=7]", ox - 1, SOL, ox + 1, SOL));
		setblock(new BlockPos(ox, SOL, 0), "water");
		for (int x = ox - 1; x <= ox + 1; x++) {
			for (int z = -1; z <= 1; z++) {
				if (x != ox || z != 0) {
					setblock(new BlockPos(x, PIEDS, z), "wheat[age=7]");
				}
			}
		}
		preparer(ox, 3, "shulker_box");
		cmd("give @p stone " + 64 * 33);
		ctx.waitTicks(10);
		activer();
		BlockPos[] posee = {null};
		for (int t = 0; t < 4800 && posee[0] == null && session().isActive(); t++) {
			ctx.waitTicks(1);
			posee[0] = server.computeOnServer(srv -> {
				for (BlockPos pos : BlockPos.betweenClosed(ox - 4, PIEDS, -4, ox + 4, PIEDS + 1, 5)) {
					if (srv.overworld().getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.ShulkerBoxBlock) {
						return pos.immutable();
					}
				}
				return null;
			});
		}
		check(posee[0] != null, "la shulker n'a jamais été posée (" + session().derniereRaison() + ")");
		cmd("damage @p 2 minecraft:generic");
		attendre(() -> !session().isActive(), 60, "arrêt pendant le rangement");
		check(session().derniereRaison() == Raison.DEGATS, "arrêt " + session().derniereRaison());
		String attendu = posee[0].getX() + " " + posee[0].getY() + " " + posee[0].getZ();
		check(session().detailArret().contains(attendu), "le message ne dit pas où est la shulker : « " + session().detailArret() + " » (" + attendu + ")");
		MoissonClient.LOGGER.info("[test] OK shulker interrompue : {}", session().detailArret());
		setblock(posee[0], "air");
		cmd("kill @e[type=item]");
	}

	/** Une session lancée puis coupée à la main est dans le journal, et l'état pour le widget dit « arrêtée ». */
	private void journalEtEtat() {
		// Sa propre session (le scénario d'avant peut s'être arrêté pour une autre raison).
		int ox = 1280;
		terrain(ox);
		cmd(String.format("fill %d %d -1 %d %d 1 farmland[moisture=7]", ox - 1, SOL, ox + 1, SOL));
		cmd(String.format("fill %d %d -1 %d %d 1 wheat[age=7]", ox - 1, PIEDS, ox + 1, PIEDS));
		preparer(ox, 3, null);
		activer();
		attendre(() -> session().recoltes() >= 2 && !session().butin().isEmpty(), 600, "premières récoltes ramassées");
		desactiver();
		Fichiers.attendreEcritures();
		try {
			List<String> lignes = Files.readAllLines(journal);
			check(!lignes.isEmpty(), "journal vide");
			com.google.gson.JsonObject derniere = com.google.gson.JsonParser.parseString(lignes.getLast()).getAsJsonObject();
			check("MANUEL".equals(derniere.get("raison").getAsString()), "raison dans le journal : " + derniere.get("raison"));
			check(derniere.get("recoltes").getAsInt() > 0, "récoltes dans le journal : " + derniere.get("recoltes"));
			check(derniere.getAsJsonObject("butin").size() > 0, "butin vide dans le journal");
			com.google.gson.JsonObject etat = com.google.gson.JsonParser.parseString(Files.readString(Fichiers.etatForce)).getAsJsonObject();
			check(!etat.get("actif").getAsBoolean(), "l'état dit encore « actif »");
			check("MANUEL".equals(etat.get("raison").getAsString()), "raison dans l'état : " + etat.get("raison"));
			MoissonClient.LOGGER.info("[test] OK journal ({} sessions, dernière : {})", lignes.size(), lignes.getLast());
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	/** L'écran de réglages s'ouvre par /moisson reglages (Lunar cache le bouton de Mod Menu) et par Mod Menu. */
	private void ecranDeReglages() {
		check(net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("cloth-config"), "Cloth Config absent du client de test");
		ctx.runOnClient(mc -> mc.getConnection().sendCommand("ezfarming reglages"));
		ctx.waitTicks(10);
		String parCommande = ctx.computeOnClient(mc -> String.valueOf(Compat.screen(mc)));
		check(parCommande.contains("clothconfig"), "/moisson reglages n'a pas ouvert l'écran : " + parCommande);
		ctx.takeScreenshot("moisson-reglages");
		ctx.runOnClient(mc -> Compat.setScreen(mc, null));
		ctx.waitTicks(5);
		ctx.runOnClient(mc -> Compat.setScreen(mc, new ModMenuIntegration().getModConfigScreenFactory().create(null)));
		ctx.waitTicks(10);
		String ecran = ctx.computeOnClient(mc -> String.valueOf(Compat.screen(mc)));
		check(ecran.contains("clothconfig"), "pas d'écran Cloth Config par Mod Menu : " + ecran);
		ctx.runOnClient(mc -> Compat.setScreen(mc, null));
		ctx.waitTicks(5);
		MoissonClient.LOGGER.info("[test] OK écran de réglages");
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
		attendre(() -> !session().isActive(), 2400, "arrêt inventaire plein");
		check(session().derniereRaison() == Raison.INVENTAIRE, "arrêt " + session().derniereRaison() + " au lieu de INVENTAIRE");
		MoissonClient.LOGGER.info("[test] OK arrêt inventaire plein");
	}

	/** /moisson go et /moisson stop : lancer et couper sans la touche (une touche morte ne marche pas). */
	private void commandes() {
		terrain(940);
		preparer(940, 0, null);
		ctx.runOnClient(mc -> mc.getConnection().sendCommand("ezfarming go"));
		attendre(() -> session().isActive(), 40, "démarrage par /moisson go");
		ctx.runOnClient(mc -> mc.getConnection().sendCommand("ezfarming stop"));
		attendre(() -> !session().isActive(), 40, "arrêt par /moisson stop");
		check(session().derniereRaison() == Raison.MANUEL, "arrêt " + session().derniereRaison());
		MoissonClient.LOGGER.info("[test] OK commandes /moisson go et stop");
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
			cmd(String.format(java.util.Locale.ROOT, "summon zombie %.1f %d 0.5 {NoAI:1b,PersistenceRequired:1b}", ox + 5.5, PIEDS));
			attendreArret(Raison.MONSTRE);
		} finally {
			MoissonClient.config().rayonMonstres = 0;
			cmd("kill @e[type=zombie]");
		}

		preparer(ox, 0, null);
		activer();
		ctx.waitTicks(20);
		cmd(String.format(java.util.Locale.ROOT, "tp @a %.1f %d 8.5", ox + 0.5, PIEDS));
		attendreArret(Raison.TELEPORTATION);
	}

	private void cout() {
		MoissonClient.LOGGER.info("[test] coût : {} ms par tick en moyenne (max {} ms, {} ticks)",
				Perf.TICK.moyenneMs(), Perf.TICK.maxMs(), Perf.TICK.nombre());
		check(Perf.TICK.nombre() > 1000, "pas de mesures");
		check(Perf.TICK.moyenneMs() < 1.0, "tick trop cher : " + Perf.TICK.moyenneMs() + " ms");
	}

	// ------------------------------------------------------------------ outils

	private void scenario(String nom, Runnable r) {
		if (SCENARIOS.isEmpty() || SCENARIOS.contains(nom)) {
			MoissonClient.LOGGER.info("[test] --- {}", nom);
			r.run();
		}
	}

	/** Plus aucun objet par terre autour de (ox, 0) : le mod a tout ramassé. */
	private boolean solPropre(int ox) {
		return solPropre(ox, 10);
	}

	private boolean solPropre(int ox, int demi) {
		return server.computeOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
				new net.minecraft.world.phys.AABB(ox - demi, SOL - 2, -10, ox + demi + 1, PIEDS + 12, 11)).isEmpty());
	}

	/** Une dalle de pierre vide autour de (ox, 0), au niveau du sol, avec de l'air au-dessus. */
	private void terrain(int ox) {
		terrain(ox, 9);
	}

	/** Dalle de (2 × demi + 1) blocs en x sur 19 en z. */
	private void terrain(int ox, int demi) {
		// Loin du point d'apparition, les chunks ne sont pas chargés : fill n'y ferait rien.
		cmd(String.format("forceload add %d -9 %d 9", ox - demi, ox + demi));
		cmd(String.format("fill %d %d -9 %d %d 9 stone", ox - demi, SOL - 2, ox + demi, SOL));
		cmd(String.format("fill %d %d -9 %d %d 9 air", ox - demi, PIEDS, ox + demi, PIEDS + 10));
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
		cmd(String.format(java.util.Locale.ROOT, "tp @a %.1f %d %.1f 180 30", ox + 0.5, PIEDS, z + 0.5));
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
		attendre(condition, maxTicks, quoi, () -> "");
	}

	/** Attend la condition ; sinon échoue avec l'état de la session et {@code detail}. */
	private void attendre(BooleanSupplier condition, int maxTicks, String quoi, java.util.function.Supplier<String> detail) {
		for (int t = 0; t < maxTicks; t += 10) {
			if (condition.getAsBoolean()) {
				return;
			}
			ctx.waitTicks(10);
		}
		check(condition.getAsBoolean(), "pas de " + quoi + " en " + maxTicks + " ticks (état : " + session().etat()
				+ ", récoltes " + session().recoltes() + ", à resemer " + session().aResemer() + ", hors d'atteinte "
				+ session().horsDAtteinte() + ") " + detail.get());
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

	/** La caméra mesurée à chaque tick : vitesse (degrés par tick) et à-coups (changement de vitesse d'un tick à l'autre). */
	private static final class Camera {
		float[] avant;
		float[] pas = {0, 0};
		float sautMax;
		float accelMax;
		int aCoups;
		int ticks;
		final java.util.Set<Integer> tangages = new java.util.HashSet<>();

		void mesurer(float[] a) {
			if (avant != null) {
				float[] p = {fr.piwi.moisson.logique.Regard.ecart(avant[0], a[0]), a[1] - avant[1]};
				float saut = (float) Math.hypot(p[0], p[1]);
				float accel = (float) Math.hypot(p[0] - pas[0], p[1] - pas[1]);
				sautMax = Math.max(sautMax, saut);
				accelMax = Math.max(accelMax, accel);
				if (accel > 6f) {
					aCoups++;
				}
				pas = p;
			}
			tangages.add(Math.round(a[1]));
			avant = a;
			ticks++;
		}

		@Override
		public String toString() {
			return String.format(java.util.Locale.ROOT, "vitesse max %.1f°/tick, à-coup max %.1f°/tick², %d à-coups (> 6), %d tangages, %d ticks (%.0f s)",
					sautMax, accelMax, aCoups, tangages.size(), ticks, ticks / 20.0);
		}
	}
}

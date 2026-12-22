package fr.piwi.moisson;

import fr.piwi.moisson.compat.Compat;
import fr.piwi.moisson.logique.Chemin;
import fr.piwi.moisson.logique.Garde;
import fr.piwi.moisson.logique.Planificateur;
import fr.piwi.moisson.logique.Raison;
import fr.piwi.moisson.logique.Regard;
import fr.piwi.moisson.logique.RegardVivant;
import fr.piwi.moisson.logique.Rythme;
import fr.piwi.moisson.logique.Tache;
import fr.piwi.moisson.logique.Visee;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * La ferme automatique, côté Minecraft. À chaque tick : les arrêts de sécurité, puis une tâche à portée de
 * bras (resemer, récolter, cueillir, poudre d'os), sinon marcher vers la plus proche ou vers ce qui est
 * tombé. Les paquets envoyés sont ceux d'un joueur qui casse et clique à la main : le serveur n'a besoin
 * d'aucun mod.
 */
public final class Session {
	/** Cases explorées au plus pour un chemin (la zone par défaut en compte ~4 000). */
	/** Cases explorées au plus par une recherche de chemin ; davantage quand la zone est plus grande que ça. */
	private static final int LIMITE_CHEMIN = 8000;
	private static final int LIMITE_CHEMIN_MAX = 40_000;
	/** Lectures de bloc par tick, au plus, quand la zone est trop grande pour être relue d'un coup. */
	private static final int BUDGET_SCAN = 20_000;
	/** Après un retour au départ impossible, on ne le recherche pas avant ce délai. */
	private static final int RETOUR_BLOQUE = 200;
	private static final int PERIODE_SCAN = 10;
	private static final int PURGE_MASQUEES = 6000;
	/** Un semis est vérifié ce nombre de ticks après le clic (le serveur a pu le refuser). */
	private static final int CONFIRMATION = 30;
	private static final int ESSAIS_SEMIS = 3;
	/** Une case à resemer occupée ou impropre pendant ce temps est oubliée. */
	private static final int OUBLI_SEMIS = 40;
	/** Sans progrès vers l'étape du chemin : un saut, puis on renonce à cette cible un moment. */
	private static final int BLOQUE_SAUT = 20;
	private static final int BLOQUE_ABANDON = 60;
	private static final int IGNORE_TICKS = 600;
	/** Inventaire sans case vide et un objet sous les pieds qui ne rentre pas : plein. */
	private static final int PLEIN_TICKS = 40;
	private static final int SANS_GRAINES_TICKS = 60;
	/** Pour ramasser un objet tout près ; au-delà, il ne rentre pas ou on ne l'atteint pas. */
	private static final int APPROCHE_MAX = 60;
	/** Une plante de nouveau mûre moins de ce délai après sa récolte (sans semis entre deux) : refusée. */
	private static final int REFUS_DELAI = 60;
	/** Une cible que le rayon ne touche pas après ce nombre de points essayés : on va ailleurs un moment. */
	private static final int ESSAIS_VISEE = 3;
	private static final int IGNORE_VISEE = 100;
	/** Arrivé sans rien pouvoir faire pendant ce temps : on change de place. */
	private static final int SUR_PLACE_MAX = 40;
	private int ticksSurPlace;
	private static final int REFUS_MAX = 3;
	/** Une case refusée REFUS_MAX fois est laissée 5 minutes. */
	private static final int REFUS_IGNORE = 6000;

	/** Pour les tests en jeu : chaque geste dans le journal. */
	public static boolean trace;

	private final Random random = new Random();
	private final Garde.Etat garde = new Garde.Etat();
	/** La main sur la souris : visée qui ralentit en arrivant, un peu différente à chaque geste. */
	/** La main sur la souris, commune à toutes les visées (voir Visee.Main). */
	private final Visee.Main main = new Visee.Main();
	private long dernierTour = -1;
	private final Visee geste = new Visee(random, main);
	private final Rythme rythme = new Rythme(random);
	private final Rangement rangement = new Rangement(this);
	/** Trop de rangements ratés : pas d'autre essai pendant cette session (on ne pose pas dix shulkers). */
	private boolean rangementHS;
	private int rangementEchecs;
	private static final int RANGEMENT_ESSAIS = 3;
	/** Ce qu'il faut savoir en plus à l'arrêt (où est restée une shulker), null sinon. */
	private Component detailArret;
	/** Les graines (on en garde sur soi pour resemer ; le surplus va dans la shulker). */
	private static final java.util.Set<Item> GRAINES = java.util.Set.of(Items.WHEAT_SEEDS, Items.CARROT, Items.POTATO,
			Items.BEETROOT_SEEDS, Items.NETHER_WART, Items.COCOA_BEANS);
	/** La caméra quand on attend la repousse. */
	private final RegardVivant vivant = new RegardVivant(random);
	/** La tête pendant la marche : tourne vers la prochaine étape sans à-coup. */
	private final Visee tete = new Visee(random, main);
	/** Distance à laquelle on considère l'étape atteinte, tirée à chaque étape. */
	private double seuilEtape = 0.3;
	private boolean vivantAncre;
	private float vivantLacet;
	private float vivantTangage;
	/** Le point visé sur la cible en cours (au hasard sur la plante, jamais deux fois le même). */
	private Vec3 pointVise;
	/** Tick où la caméra est arrivée sur le point ; on agit au tick suivant (le serveur a l'orientation). */
	private long arriveA = -1;
	private int essaisVisee;
	/** Visées où le rayon tombait sur autre chose que la cible (on a changé de point ou de place). */
	private int viseesRatees;
	/** Pour une cible : les cases (pieds) d'où le rayon touchait autre chose ; on ira la viser d'ailleurs. */
	private final Map<Long, java.util.Set<Long>> masquees = new HashMap<>();
	/** Le tangage de la marche (on regarde le champ devant soi, plus ou moins bas), qui change de temps en temps. */
	private float tangageMarche = 28f;
	private long changerTangageA;
	/** La case d'arrivée du retour au départ, tirée près du point d'activation. */
	private BlockPos retour;

	private boolean active;
	private Raison derniereRaison;
	private ClientLevel monde;
	private Vec3 dernierePos;
	private float derniereVie;
	private int dernierHurt;
	private long tick;
	private String etat = "";

	// Zone
	private BlockPos origine;
	private int minX, maxX, minY, maxY, minZ, maxZ;

	// Travail
	private final List<Tache> taches = new ArrayList<>();
	private final Map<Long, Semis> aSemer = new LinkedHashMap<>();
	/** Cibles laissées de côté jusqu'au tick indiqué (hors d'atteinte, objet qui ne rentre pas…). */
	private final Map<Long, Long> ignorees = new HashMap<>();
	private Tache visee;
	private BlockPos casse;
	private Direction faceCasse;
	private int ticksCasse;
	private int maxTicksCasse;
	private Cultures.Famille familleCasse;
	private BlockState etatCasse;
	private int pause;
	private int restoreSlot = -1;
	private BlockPos derniereCasse;
	private long tickDerniereCasse;
	/**
	 * Récoltes récentes pas encore resemées : position → {tick de la récolte, refus déjà vus}. Une plante
	 * de nouveau mûre juste après, sans qu'on ait semé, c'est le serveur qui a annulé la récolte (plugin,
	 * zone protégée) : au bout de REFUS_MAX, on laisse la case tranquille un long moment.
	 */
	private final Map<Long, long[]> recentes = new HashMap<>();
	private int recoltesRefusees;

	// Marche
	private List<Chemin.Case> chemin;
	private int etape;
	private double meilleureDistance;
	private int ticksSansProgres;
	private boolean marche;
	/** Allers-retours : les points de passage (début et fin de chaque couloir), et le prochain à atteindre. */
	private List<fr.piwi.moisson.logique.Sillons.Point> passage;
	private int iPassage;
	private int champCases;
	/** Le champ détecté (pour refaire une passe quand il a repoussé). */
	private int champX0, champZ0, champX1, champZ1;
	/** Objet au sol tout près : on marche droit dessus (le centre de la case ne suffit pas toujours). */
	private Tache approche;
	private int ticksApproche;
	private int ticksPlein;
	private int ticksSansGraines;

	// Bilan
	private int recoltes;
	private int replantees;
	private int nonConfirmees;
	private int cueillies;
	private int engrais;
	private final Map<Item, Integer> butin = new LinkedHashMap<>();
	private long debutMs;
	private String serveur = "?";
	int shulkersRemplis;
	private final Map<Item, Integer> inventairePrecedent = new HashMap<>();

	/** Une case récoltée à resemer. {@code verifierA} = 0 tant que le clic n'est pas fait. */
	private static final class Semis {
		final BlockPos pos;
		final BlockState jeune;
		final Item graine;
		int essais;
		long verifierA;
		/** Depuis quand la case est occupée (ou la terre impropre) ; -1 si elle est libre. */
		long empecheDepuis = -1;

		Semis(BlockPos pos, BlockState jeune, Item graine) {
			this.pos = pos;
			this.jeune = jeune;
			this.graine = graine;
		}
	}

	// ------------------------------------------------------------------ état pour le panneau et les tests

	public boolean isActive() {
		return active;
	}

	public Raison derniereRaison() {
		return derniereRaison;
	}

	public int recoltes() {
		return recoltes;
	}

	public int replantees() {
		return replantees;
	}

	public int nonConfirmees() {
		return nonConfirmees;
	}

	public int cueillies() {
		return cueillies;
	}

	public int engrais() {
		return engrais;
	}

	public int aResemer() {
		return aSemer.size();
	}

	public int viseesRatees() {
		return viseesRatees;
	}

	public int recoltesRefusees() {
		return recoltesRefusees;
	}

	public int horsDAtteinte() {
		return (int) ignorees.values().stream().filter(t -> t > tick).count();
	}

	/** Allers-retours : le couloir en cours (à partir de 1) et leur nombre ; 0 hors de ce mode. */
	public int couloir() {
		return passage == null ? 0 : Math.min(iPassage / 2 + 1, passage.size() / 2);
	}

	/** Le point de passage en cours (deux par couloir : le début, la fin). */
	public int passage() {
		return iPassage;
	}

	public int couloirs() {
		return passage == null ? 0 : passage.size() / 2;
	}

	public String etat() {
		return etat;
	}

	public Map<Item, Integer> butin() {
		return butin;
	}

	// ------------------------------------------------------------------ marche / arrêt

	/**
	 * /moisson go : la commande s'exécute pendant que le chat est ouvert ; on démarre au tick suivant, une
	 * fois le chat fermé (sinon la ferme se mettrait aussitôt en pause).
	 */
	private boolean demarrageDemande;
	/** Ligne droite : demandée (touche F7 ou /moisson ligne), et en cours. */
	private boolean ligneDemandee;
	private boolean ligneDroite;

	/** F7 : la ligne droite devant soi (ou coupe la ferme si elle tourne). */
	void toggleLigne(Minecraft mc) {
		if (active) {
			arreter(mc, Raison.MANUEL);
		} else {
			ligneDemandee = true;
			demarrer(mc);
		}
	}

	/** /moisson ligne : démarre au tick suivant, une fois le chat fermé. */
	public void demarrerLigneDepuisCommande() {
		if (!active) {
			ligneDemandee = true;
			demarrageDemande = true;
		}
	}

	public boolean ligneDroite() {
		return ligneDroite;
	}

	/** Ligne droite : combien de lignes commencées (aller, retour…). */
	public int lignesFaites() {
		return lignes;
	}

	public void demarrerDepuisCommande() {
		if (!active) {
			demarrageDemande = true;
		}
	}

	public void arreterDepuisCommande() {
		demarrageDemande = false;
		ligneDemandee = false;
		if (active) {
			arreter(Minecraft.getInstance(), Raison.MANUEL);
		}
	}

	void toggle(Minecraft mc) {
		if (active) {
			arreter(mc, Raison.MANUEL);
		} else {
			demarrer(mc);
		}
	}

	private void demarrer(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			return;
		}
		MoissonConfig c = MoissonClient.config();
		active = true;
		derniereRaison = null;
		monde = mc.level;
		dernierePos = p.position();
		derniereVie = p.getHealth();
		dernierHurt = p.hurtTime;
		tick = 0;
		// Tout ce qui se compte en ticks repart de zéro avec le compteur (sinon, après une session longue, le
		// clic suivant ou le regard tenu attendraient l'heure de l'ancienne session).
		couloirBalaye = -1;
		prochainCoup = 0;
		tenirRegardJusqua = 0;
		dernierGesteBalayage = 0;
		cibleBalayage = null;
		pointBalayage = null;
		balayageHS = false;
		attenteFinDeLigne = 0;
		dernierTour = -1;
		main.repos();
		changerTangageA = 0;
		tickDerniereCasse = -1000;
		rangeeActive = false;
		cibleRangee = null;
		pointRangee = null;
		trajet = Trajet.AUCUN;
		repriseApresRangement = null;
		accroupiGarde = false;
		sortieDeLEau = false;
		rangementCherche = 0;
		rangementEchecs = 0;
		retourBloqueJusqua = 0;
		prochainEchange = 0;
		rechercheRatee = false;
		scanX = Integer.MIN_VALUE;
		objetsAuSol.clear();
		origine = pieds(p);
		minX = origine.getX() - c.rayon;
		maxX = origine.getX() + c.rayon;
		minZ = origine.getZ() - c.rayon;
		maxZ = origine.getZ() + c.rayon;
		minY = origine.getY() - c.hauteur;
		maxY = origine.getY() + c.hauteur;
		passage = null;
		iPassage = 0;
		ligneDroite = ligneDemandee;
		ligneDemandee = false;
		if (ligneDroite) {
			if (!tracerLigne(p, c)) {
				active = false;
				p.sendOverlayMessage(Component.translatable("moisson.ligne.rien"));
				return;
			}
		} else if (c.allersRetours) {
			int[] champ = detecterChamp(p, c);
			if (champ != null) {
				// La zone s'étend au champ entier (une marge pour marcher autour) ; le carré du rayon reste
				// couvert (cannes, cactus, cacao en îlots séparés).
				minX = Math.min(minX, champ[0] - 1);
				maxX = Math.max(maxX, champ[2] + 1);
				minZ = Math.min(minZ, champ[1] - 1);
				maxZ = Math.max(maxZ, champ[3] + 1);
				champCases = champ[4];
				nouvellePasse(p, c);
				MoissonClient.LOGGER.info("(moisson) Champ détecté : {}..{} × {}..{} ({} cases), {} couloirs",
						champ[0], champ[2], champ[1], champ[3], champ[4], passage.size() / 2);
			}
		}
		taches.clear();
		aSemer.clear();
		ignorees.clear();
		visee = null;
		casse = null;
		pause = 0;
		restoreSlot = -1;
		chemin = null;
		approche = null;
		ticksPlein = 0;
		ticksSansGraines = 0;
		recoltes = replantees = nonConfirmees = cueillies = engrais = recoltesRefusees = viseesRatees = recoltesHoue = 0;
		pointVise = null;
		arriveA = -1;
		vivantAncre = false;
		retour = null;
		rangementHS = false;
		masquees.clear();
		detailArret = null;
		recentes.clear();
		butin.clear();
		inventairePrecedent.clear();
		debutMs = System.currentTimeMillis();
		serveur = serveur(mc);
		shulkersRemplis = 0;
		compterInventaire(p, inventairePrecedent);
		scanner(p);
		p.sendOverlayMessage(Component.translatable("moisson.on", maxX - minX + 1, maxZ - minZ + 1, taches.size()));
		MoissonClient.LOGGER.info("Ferme auto activée en {} (zone {}x{}, {} cibles)", origine, maxX - minX + 1, maxZ - minZ + 1, taches.size());
		ecrireEtat(mc, null);
	}

	void arreter(Minecraft mc, Raison raison) {
		if (!active) {
			return;
		}
		active = false;
		derniereRaison = raison;
		lacher(mc);
		LocalPlayer p = mc.player;
		if (casse != null && mc.gameMode != null) {
			mc.gameMode.stopDestroyBlock();
		}
		casse = null;
		approche = null;
		if (p != null && rangement.enCours()) {
			BlockPos laissee = rangement.shulkerLaissee(p);
			if (laissee != null && detailArret == null) {
				detailArret = Component.translatable("moisson.detail.shulker", laissee.getX(), laissee.getY(), laissee.getZ());
			}
		}
		rangement.interrompre(mc, p);
		if (p != null && restoreSlot >= 0) {
			p.getInventory().setSelectedSlot(restoreSlot);
		}
		restoreSlot = -1;
		etat = "";
		ecrireEtat(mc, raison);
		ecrireJournal(mc, raison);
		MoissonClient.LOGGER.info("(moisson) Ferme auto arrêtée ({}) : {} récoltes, {} replantées, {} non confirmées",
				raison, recoltes, replantees, nonConfirmees);
		if (p != null) {
			Component message = messageArret(raison);
			p.sendOverlayMessage(message);
			if (raison.prevenir()) {
				p.sendSystemMessage(message);
			}
		}
		MoissonConfig c = MoissonClient.config();
		if (raison.prevenir()) {
			if (c.sonArret) {
				Compat.sonArret(mc);
			}
			if (c.notificationBureau) {
				Notification.bureau("EZfarming", messageArret(raison).getString());
			}
		}
	}

	/**
	 * Allers-retours, pendant un couloir : seulement ce qui est dans la fenêtre devant soi (on suit la rangée
	 * au lieu de tout faire autour de soi). Toujours vrai entre deux couloirs et hors de ce mode.
	 */
	private boolean dansFenetre(LocalPlayer p, Tache t, MoissonConfig c) {
		if (passage == null || iPassage >= passage.size()) {
			return true;
		}
		if (iPassage % 2 == 0) {
			// En route vers le début d'un couloir : on y va, sans s'arrêter en chemin.
			return false;
		}
		fr.piwi.moisson.logique.Sillons.Point de = passage.get(iPassage - 1);
		fr.piwi.moisson.logique.Sillons.Point a = passage.get(iPassage);
		double lx = a.x() - de.x();
		double lz = a.z() - de.z();
		double l = Math.hypot(lx, lz);
		if (l < 1e-6) {
			return true;
		}
		// En balayage, la visée précise ne reprend que ce qui est resté derrière ; le reste passe sous le viseur.
		boolean balaye = c.balayage && !balayageHS;
		return Planificateur.dansFenetre(t, p.getX(), p.getZ(), lx / l, lz / l, de.x(), de.z(), c.ecartCouloirs / 2.0 + 0.1,
				balaye ? -2.5 : -1.0, balaye ? -1.0 : 2.0);
	}

	// ------------------------------------------------------------------ balayage d'une rangée

	/** Vitesse maximale de la tête en rangée (degrés par tick) : la visée y freine bien avant. */
	private static final float VITESSE_BALAYAGE = 16f;
	/** La plante (ou la case à resemer) que le regard suit dans la bande, et le point visé dessus. */
	private Tache cibleBalayage;
	private Vec3 pointBalayage;
	private long dernierGesteBalayage;
	private long tenirRegardJusqua;
	private long prochainCoup;
	/** Le balayage n'avance plus dans ce couloir (obstacle) : la marche normale prend le relais jusqu'au suivant. */
	private boolean balayageHS;
	private int couloirBalaye = -1;
	private double meilleureAvance;
	private int ticksSansAvance;

	/** L'axe du couloir en cours : {ux, uz, début x, début z, fin x, fin z}, ou null. */
	private double[] axeCouloir() {
		if (!enCouloir()) {
			return null;
		}
		fr.piwi.moisson.logique.Sillons.Point de = passage.get(iPassage - 1);
		fr.piwi.moisson.logique.Sillons.Point a = passage.get(iPassage);
		double lx = a.x() - de.x();
		double lz = a.z() - de.z();
		double l = Math.hypot(lx, lz);
		return l < 1e-6 ? null : new double[] {lx / l, lz / l, de.x(), de.z(), a.x(), a.z()};
	}

	/**
	 * Un tick de balayage : la caméra va et vient sur la bande du couloir (de gauche à droite, de près à
	 * loin), et ce qui passe sous le viseur est traité (plante mûre cassée, case vide resemée). On avance
	 * dans l'axe du couloir (en pas de côté si l'on regarde ailleurs) quand il n'y a plus rien juste devant.
	 * Faux : la marche normale reprend la main ce tick (objet à ramasser, plante restée derrière, obstacle).
	 */
	private boolean balayer(Minecraft mc, LocalPlayer p, MoissonConfig c) {
		double[] a = axeCouloir();
		if (a == null) {
			return false;
		}
		if (couloirBalaye != iPassage) {
			couloirBalaye = iPassage;
			cibleBalayage = null;
			pointBalayage = null;
			balayageHS = false;
			dernierGesteBalayage = tick;
			meilleureAvance = -Double.MAX_VALUE;
			ticksSansAvance = 0;
		}
		if (balayageHS) {
			return false;
		}
		double ux = a[0];
		double uz = a[1];
		double largeur = c.ecartCouloirs / 2.0 + 0.1;
		for (Tache t : taches) {
			// Ce qui est resté derrière (plus d'un bloc) : la visée précise s'en charge. Les objets tombés sont
			// ramassés en marchant, et au bout du couloir pour ceux d'à côté.
			if ((t.genre() == Tache.Genre.RECOLTER || t.genre() == Tache.Genre.REPLANTER)
					&& Planificateur.dansFenetre(t, p.getX(), p.getZ(), ux, uz, a[2], a[3], largeur, -2.5, -1.0) && faisable(p, t)) {
				return false;
			}
		}
		// Le regard : sur la prochaine plante à faire dans la bande, celle que la tête atteint le plus vite
		// (près du viseur, plutôt près de soi) ; il va de l'une à l'autre sans balayer le vide. Juste après
		// une plante cassée, il reste sur place : le clic suivant tombe sur la terre (on resème).
		if (tick >= tenirRegardJusqua) {
			choisirCibleBalayage(p, a, largeur);
		}
		float cibleLacet;
		float cibleTangage;
		if (pointBalayage != null) {
			float[] ang = angles(p, pointBalayage);
			cibleLacet = ang[0];
			cibleTangage = ang[1];
		} else {
			// Rien à faire à portée : devant soi, vers le bas, là où arrivera la suite.
			cibleLacet = Regard.lacet(ux, uz);
			cibleTangage = 48f;
		}
		float[] r = tete.pas(p.getYRot(), p.getXRot(), cibleLacet, cibleTangage, Math.min(VITESSE_BALAYAGE, c.vitesseRegard));
		tourner(p, r[0], r[1]);
		vivantAncre = false;
		etat = "récolte";
		// Le clic : sur ce que le viseur touche, par rafales (comme un clic tenu, 4 à 7 par seconde).
		if (tick >= prochainCoup && pause == 0) {
			BlockHitResult hit = rayon(p);
			if (hit != null && gesteSousViseur(mc, p, c, hit, a, largeur)) {
				prochainCoup = tick + delaiRangee(c, 2);
				dernierGesteBalayage = tick;
			}
		}
		// La marche : on reste tant qu'il y a du travail juste devant.
		boolean travail = false;
		for (Tache t : taches) {
			double min = t.genre() == Tache.Genre.REPLANTER ? -1.0 : -0.2;
			if ((t.genre() == Tache.Genre.RECOLTER || t.genre() == Tache.Genre.REPLANTER)
					&& Planificateur.dansFenetre(t, p.getX(), p.getZ(), ux, uz, a[2], a[3], largeur, min, 1.4) && faisable(p, t)) {
				travail = true;
				break;
			}
		}
		// Du travail devant que le balayage n'atteint pas (trop sur le côté) : au bout de 1,5 s sans geste, on
		// avance quand même ; ce qui reste passera derrière et la visée précise le reprendra.
		if (travail && tick - dernierGesteBalayage > 30) {
			travail = false;
		}
		marche = true;
		Touches.mettre(mc.options.keyShift, presDUnTrou(pieds(p)));
		double dx = a[4] - p.getX();
		double dz = a[5] - p.getZ();
		double d = Math.hypot(dx, dz);
		if (travail) {
			Touches.mettre(mc.options.keyUp, false);
			Touches.mettre(mc.options.keyDown, false);
			Touches.mettre(mc.options.keyLeft, false);
			Touches.mettre(mc.options.keyRight, false);
			ticksSansAvance = 0;
			return true;
		}
		if (d <= 1.2 || piqueDevant(p, dx / d, dz / d)) {
			// Au bout du couloir (ou devant un buisson qui pique) : la suite (couloir suivant, ligne de retour).
			iPassage++;
			lacher(mc);
			return true;
		}
		double avance = (p.getX() - a[2]) * ux + (p.getZ() - a[3]) * uz;
		if (avance > meilleureAvance + 0.05) {
			meilleureAvance = avance;
			ticksSansAvance = 0;
		} else if (++ticksSansAvance > 60) {
			// Bloqué (un obstacle dans l'axe) : la marche normale contournera, jusqu'au couloir suivant.
			balayageHS = true;
			lacher(mc);
			return false;
		}
		// Vers la fin du couloir, quelle que soit la direction du regard : avant/arrière et pas de côté.
		double rel = Math.toRadians(Regard.ecart(p.getYRot(), Regard.lacet(dx, dz)));
		double av = Math.cos(rel);
		double cote = Math.sin(rel);
		Touches.mettre(mc.options.keyUp, av > 0.38);
		Touches.mettre(mc.options.keyDown, av < -0.38);
		Touches.mettre(mc.options.keyRight, cote > 0.38);
		Touches.mettre(mc.options.keyLeft, cote < -0.38);
		return true;
	}

	/**
	 * La cible du regard en rangée : on garde celle en cours tant qu'elle reste à faire et dans la bande ;
	 * sinon la plus rapide à atteindre pour la tête (écart d'angle avec le viseur, plus un peu pour ce qui
	 * est loin devant), parmi celles que les yeux voient vraiment d'ici.
	 */
	private void choisirCibleBalayage(LocalPlayer p, double[] a, double largeur) {
		if (cibleBalayage != null && pointBalayage != null) {
			Tache t = cibleBalayage;
			boolean encore = taches.stream().anyMatch(x -> x.genre() == t.genre() && x.cle() == t.cle())
					&& Planificateur.dansFenetre(t, p.getX(), p.getZ(), a[0], a[1], a[2], a[3], largeur, -1.0, 2.6);
			if (encore) {
				return;
			}
		}
		cibleBalayage = null;
		pointBalayage = null;
		List<Tache> candidates = new ArrayList<>();
		for (Tache t : taches) {
			if ((t.genre() == Tache.Genre.RECOLTER || t.genre() == Tache.Genre.REPLANTER) && !ignoree(t)
					&& Planificateur.dansFenetre(t, p.getX(), p.getZ(), a[0], a[1], a[2], a[3], largeur, -1.0, 2.6) && faisable(p, t)) {
				candidates.add(t);
			}
		}
		if (candidates.isEmpty()) {
			return;
		}
		Vec3 yeux = p.getEyePosition();
		float lacet = p.getYRot();
		float tangage = p.getXRot();
		java.util.function.ToDoubleFunction<Tache> cout = t -> {
			double dx = t.x() + 0.5 - yeux.x;
			double dy = t.y() + 0.3 - yeux.y;
			double dz = t.z() + 0.5 - yeux.z;
			double ecart = Math.hypot(Regard.ecart(lacet, Regard.lacet(dx, dz)), Regard.tangage(dx, dy, dz) - tangage);
			double devant = (t.x() + 0.5 - p.getX()) * a[0] + (t.z() + 0.5 - p.getZ()) * a[1];
			return ecart + 8.0 * Math.max(0.0, devant);
		};
		candidates.sort(java.util.Comparator.comparingDouble(cout));
		for (int i = 0; i < Math.min(4, candidates.size()); i++) {
			Vec3 point = pointVisible(p, candidates.get(i));
			if (point != null) {
				cibleBalayage = candidates.get(i);
				pointBalayage = point;
				// D'une plante à la voisine : la main continue sur sa lancée.
				tete.nouveauGeste(true);
				return;
			}
		}
	}

	/** Ce que le viseur touche, dans la bande du couloir : une plante mûre (cassée) ou une case à resemer (semée). */
	private boolean gesteSousViseur(Minecraft mc, LocalPlayer p, MoissonConfig c, BlockHitResult hit, double[] a, double largeur) {
		BlockPos pos = hit.getBlockPos();
		if (!p.isWithinBlockInteractionRange(pos, 0.0)) {
			return false;
		}
		Tache ici = Tache.bloc(Tache.Genre.RECOLTER, pos.getX(), pos.getY(), pos.getZ());
		if (!Planificateur.dansFenetre(ici, p.getX(), p.getZ(), a[0], a[1], a[2], a[3], largeur, -1.0, 2.6)) {
			return false;
		}
		BlockState s = monde.getBlockState(pos);
		Cultures.Famille f = Cultures.famille(s);
		if (f != null && f != Cultures.Famille.BAIES && Cultures.activee(f, c) && Cultures.mure(monde, pos, s, f) && !ignoree(ici)) {
			// Le serveur vient peut-être de remettre cette plante (récolte refusée) : on le compte avant de recasser.
			if (refusee(pos) || changerOutil(p, s, f, c)) {
				return false;
			}
			taches.removeIf(t -> t.genre() == Tache.Genre.RECOLTER && t.cle() == ici.cle());
			commencerCasse(mc, p, pos, hit.getDirection());
			tenirRegardJusqua = tick + 3 + random.nextInt(2);
			return true;
		}
		if (hit.getDirection() == Direction.UP) {
			BlockPos case_ = pos.above();
			Semis semis = aSemer.get(case_.asLong());
			if (semis != null && semis.verifierA == 0 && monde.getBlockState(case_).isAir()
					&& Cultures.support(case_, semis.jeune).equals(pos) && Cultures.solOk(monde, case_, semis.jeune)) {
				InteractionHand main = prendre(mc, p, semis.graine);
				if (main == null) {
					return false;
				}
				taches.removeIf(t -> t.genre() == Tache.Genre.REPLANTER && t.cle() == Tache.cleBloc(case_.getX(), case_.getY(), case_.getZ()));
				semer(mc, p, case_, main, hit);
				return true;
			}
		}
		return false;
	}

	/** Dans un couloir (allers-retours ou ligne droite), en train de suivre la rangée. */
	private boolean enCouloir() {
		return passage != null && iPassage < passage.size() && iPassage % 2 == 1;
	}

	/** Entre deux clics en rangée ou en couloir : les délais des réglages, le plus long raccourci de {@code moins} ticks. */
	private int delaiRangee(MoissonConfig c, int moins) {
		return rythme.delai(c.delaiMin, Math.max(c.delaiMin, c.delaiMax - moins));
	}

	/** Le délai entre deux gestes : en rangée, deux fois plus court (on enchaîne les plantes), jamais nul. */
	private int delaiEntreGestes(MoissonConfig c) {
		if (enCouloir()) {
			return rythme.delai(Math.max(1, c.delaiMin / 2), Math.max(1, c.delaiMax / 2));
		}
		return rythme.delai(c.delaiMin, c.delaiMax);
	}

	private boolean masqueeDepuis(Tache t, long casePieds) {
		java.util.Set<Long> cases = masquees.get(cleIgnore(t));
		return cases != null && cases.contains(casePieds);
	}

	/** Ce qui est entré dans l'inventaire pendant la session (la récolte), shulkers exclues. */
	private java.util.Set<Item> recolte() {
		return butin.keySet();
	}

	/** Les cases qu'on doit encore resemer (on n'y pose pas de shulker). */
	java.util.Set<BlockPos> casesASemer() {
		java.util.Set<BlockPos> cases = new java.util.HashSet<>();
		for (Semis semis : aSemer.values()) {
			cases.add(semis.pos);
		}
		return cases;
	}

	Visee geste() {
		return geste;
	}

	void viseeRatee() {
		viseesRatees++;
	}

	/** La pioche pour la shulker, la hache pour un melon… si la barre rapide en a une. */
	void outilPour(LocalPlayer p, BlockState s) {
		meilleurOutil(p, s);
	}

	public int shulkersRemplis() {
		return shulkersRemplis;
	}

	/** Récoltes (et cueillettes) par heure depuis l'activation (0 la première minute). */
	public long parHeure() {
		return Rapport.parHeure(recoltes + cueillies, System.currentTimeMillis() - debutMs);
	}

	private void ecrireEtat(Minecraft mc, Raison raison) {
		Fichiers.ecrireEtat(Fichiers.etat(mc.gameDirectory.toPath()), new Rapport.Etat(1, active, System.currentTimeMillis(), debutMs,
				serveur, etat, recoltes, replantees, aSemer.size(), nonConfirmees, recoltesRefusees, cueillies, engrais, parHeure(),
				Rapport.raison(raison), raison == null ? null : messageArret(raison).getString(),
				shulkersRemplis, Rapport.butinLisible(butin)));
	}

	private void ecrireJournal(Minecraft mc, Raison raison) {
		long fin = System.currentTimeMillis();
		Fichiers.ajouterAuJournal(Fichiers.journal(mc.gameDirectory.toPath()), new Rapport.Session(
				Rapport.date(debutMs), Rapport.date(fin), (fin - debutMs) / 1000, serveur,
				net.minecraft.SharedConstants.getCurrentVersion().name(), MoissonClient.VERSION,
				recoltes, replantees, nonConfirmees, recoltesRefusees, cueillies, engrais, parHeure(),
				Rapport.raison(raison), shulkersRemplis, Rapport.butinParId(butin)));
	}

	private static String serveur(Minecraft mc) {
		if (mc.getCurrentServer() != null) {
			return mc.getCurrentServer().ip;
		}
		return mc.hasSingleplayerServer() ? "solo" : "?";
	}

	/** Le message d'arrêt, avec la position de la shulker si elle est restée dehors. */
	private Component messageArret(Raison raison) {
		net.minecraft.network.chat.MutableComponent m = Component.translatable(raison.cle(), recoltes, replantees);
		if (detailArret != null) {
			m.append(" — ").append(detailArret);
		}
		return m;
	}

	/** Pour les tests : le détail du dernier arrêt (position de la shulker), "" s'il n'y en a pas. */
	public String detailArret() {
		return detailArret == null ? "" : detailArret.getString();
	}

	/** Le jeu se ferme : on relâche tout. */
	void fermetureDuJeu(Minecraft mc) {
		arreter(mc, Raison.DECONNEXION);
	}

	// ------------------------------------------------------------------ tick

	void tick(Minecraft mc) {
		long debut = System.nanoTime();
		tickInterne(mc);
		if (trace && System.nanoTime() - debut > 20_000_000L) {
			MoissonClient.LOGGER.info("(moisson) tick lent : {} ms, tick {}, état {}, passage {}, chemin {}, {} tâches",
					(System.nanoTime() - debut) / 1_000_000, tick, etat, iPassage, chemin == null ? "-" : chemin.size(), taches.size());
		}
		// La tête lancée qui n'a plus de cible ce tick (nouvelle étape, autre état) ne se fige pas d'un coup :
		// elle finit son mouvement en freinant, comme une main qui lâche la souris. Pas pendant une visée
		// (elle y arrive déjà lentement, et le clic suit).
		LocalPlayer joueur = mc.player;
		if (active && joueur != null && visee == null && dernierTour != tick) {
			float v = (float) Math.hypot(main.vLacet, main.vTangage);
			if (v > 3f) {
				float f = (v - 3f) / v;
				tourner(joueur, joueur.getYRot() + main.vLacet * f, joueur.getXRot() + main.vTangage * f);
			}
		}
		// Garde-fou, quel que soit l'état : en marchant au bord d'une rigole ou d'un trou, on s'accroupit,
		// comme on le fait à la main. Tomber dans l'eau oblige à sauter pour en sortir, et le saut écrase
		// la terre labourée à l'atterrissage.
		LocalPlayer p = mc.player;
		if (active && p != null && p.onGround() && !p.isInWater() && !mc.options.keyJump.isDown()
				&& (mc.options.keyUp.isDown() || mc.options.keyDown.isDown() || mc.options.keyLeft.isDown() || mc.options.keyRight.isDown())
				&& (rangeeActive ? presDuBord(p) : presDUnTrou(pieds(p)))) {
			accroupiGarde = true;
			Touches.mettre(mc.options.keyShift, true);
		}
	}

	private void tickInterne(Minecraft mc) {
		if (dernierTour < tick) {
			// La caméra n'a pas bougé au dernier tick : la main est au repos.
			if (trace && active && Math.hypot(main.vLacet, main.vTangage) > 6) {
				MoissonClient.LOGGER.info("(moisson) arrêt net de la caméra à {}°/tick, état {}, visée {}",
						String.format(java.util.Locale.ROOT, "%.1f", Math.hypot(main.vLacet, main.vTangage)), etat, visee != null);
			}
			main.repos();
		}
		if (demarrageDemande && !Compat.screenOpen(mc)) {
			demarrageDemande = false;
			if (!active) {
				demarrer(mc);
			} else {
				ligneDemandee = false;
			}
		}
		if (!active) {
			return;
		}
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null || mc.gameMode == null) {
			arreter(mc, Raison.DECONNEXION);
			return;
		}
		tick++;
		if (tick % 20 == 0) {
			ecrireEtat(mc, null);
		}
		if (trace && tick % 40 == 0) {
			long mures = taches.stream().filter(t -> t.genre() == Tache.Genre.RECOLTER).count();
			long aSemerFaisables = taches.stream().filter(t -> t.genre() == Tache.Genre.REPLANTER && faisable(p, t)).count();
			long objets = taches.stream().filter(t -> t.genre() == Tache.Genre.RAMASSER).count();
			MoissonClient.LOGGER.info("(moisson) suivi : pos {} {}, état {}, passage {}/{}, couloir {}, balayageHS {}, visée {}, chemin {}, approche {}, pause {}, mûres {}, à semer {}, objets {}, graines main gauche {}",
					String.format(java.util.Locale.ROOT, "%.1f", p.getX()), String.format(java.util.Locale.ROOT, "%.1f", p.getZ()), etat,
					iPassage, passage == null ? 0 : passage.size(), enCouloir(), balayageHS, visee, chemin == null ? "-" : etape + "/" + chemin.size(),
					approche != null, pause, mures, aSemerFaisables, objets, p.getOffhandItem());
		}
		if (trace && mc.options.keyJump.isDown() != traceSaut) {
			traceSaut = !traceSaut;
			if (traceSaut) {
				MoissonClient.LOGGER.info("(moisson) saut en {}, état {}, trajet {}, chemin {}, étape {}, sans progrès {}, dans l'eau {}", p.position(), etat,
						trajet, chemin, etape, ticksSansProgres, p.isInWater());
			}
		}
		if (trace) {
			boolean eau = p.isInWater();
			if (eau != traceEau) {
				MoissonClient.LOGGER.info("(moisson) {} l'eau en {}, état {}, passage {}, couloir {}, balayage HS {}, saut {}, accroupi {}",
						eau ? "tombe dans" : "sort de", p.position(), etat, iPassage, enCouloir(), balayageHS,
						mc.options.keyJump.isDown(), mc.options.keyShift.isDown());
				traceEau = eau;
			}
			if (p.onGround() && p.fallDistance > 0.5) {
				MoissonClient.LOGGER.info("(moisson) atterrit de {} en {} sur {}", p.fallDistance, p.position(),
						monde.getBlockState(BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ())));
			}
		}
		Raison raison = surveiller(p, mc.level);
		if (raison == Raison.DEGATS && trace) {
			MoissonClient.LOGGER.info("(moisson) dégâts en {} ({}), état {}, source {}, marche {}, approche {}", p.position(),
					monde.getBlockState(pieds(p)), etat, p.getLastDamageSource(), marche, approche);
		}
		if (raison != null) {
			arreter(mc, raison);
			return;
		}
		if (rangement.enCours()) {
			etat = "range";
			lacher(mc);
			fr.piwi.moisson.logique.Dechargement fini = rangement.tick(mc, p, recolte(), GRAINES, MoissonClient.config().grainesGardees);
			if (fini != null) {
				if (repriseApresRangement != null) {
					// On reprend là où l'on en était dans le champ.
					aller(p, repriseApresRangement, Trajet.REVENIR);
					repriseApresRangement = null;
				}
				if (fini.reussi()) {
					shulkersRemplis++;
					MoissonClient.LOGGER.info("(moisson) Récolte rangée dans une shulker ({} en tout)", shulkersRemplis);
				} else {
					rangementHS = ++rangementEchecs >= RANGEMENT_ESSAIS;
					rangementCherche = 0;
					MoissonClient.LOGGER.info("(moisson) Rangement en shulker raté (étape {}, échec à {})", fini.etape(), fini.echecA());
					// La shulker n'est pas revenue : on s'arrête en disant où elle est, plutôt que partir sans elle.
					if (Rangement.compterShulkers(p.getInventory()) < rangement.shulkersAvant()) {
						BlockPos laissee = rangement.shulkerLaissee(p);
						if (laissee != null) {
							detailArret = Component.translatable("moisson.detail.shulker", laissee.getX(), laissee.getY(), laissee.getZ());
						}
						arreter(mc, Raison.SHULKER);
						return;
					}
				}
				suivreButin(p);
			}
			return;
		}
		if (Compat.screenOpen(mc)) {
			// Inventaire, chat, pause : on attend sans rien toucher.
			lacher(mc);
			etat = "pause";
			return;
		}
		MoissonConfig c = MoissonClient.config();
		suivreButin(p);
		verifierSemis(p);
		if (volumeZone() > 2L * BUDGET_SCAN) {
			// Un grand champ se relit par tranches, un peu à chaque tick ; la liste, elle, est toujours à jour.
			avancerScan(BUDGET_SCAN);
			if (tick % PERIODE_SCAN == 1) {
				majTaches(p);
			}
		} else if (tick % PERIODE_SCAN == 1) {
			scanner(p);
		}
		if (tick % PURGE_MASQUEES == 0) {
			// D'où l'on voyait mal une plante il y a cinq minutes, on la voit peut-être (la voisine a été cassée).
			masquees.clear();
		}
		if (casse != null) {
			continuerCasse(mc, p);
			return;
		}
		// Plus une case vide : la récolte part dans une shulker (entre deux gestes, comme on le ferait).
		// Seulement quand quelque chose est par terre et ne rentre plus : un joueur ne vide pas son sac pour rien.
		if ((p.isInWater() || sortieDeLEau && !p.onGround()) && sortirDeLEau(mc, p)) {
			return;
		}
		if (sortieDeLEau) {
			sortieDeLEau = false;
			lacher(mc);
		}
		if (trajet != Trajet.AUCUN) {
			suivreTrajet(mc, p, c);
			return;
		}
		if (visee == null && !objetsAuSol.isEmpty() && p.getInventory().getFreeSlot() < 0 && ranger(mc, p, c, !rangeeActive)) {
			return;
		}
		if (pause > 0) {
			pause--;
		}

		// 0. Ligne droite comme à la main : une rangée, cassée à l'aller, resemée au retour.
		if (rangeeActive && visee == null && rangee(mc, p, c)) {
			verifierPlein(mc, p, c);
			if (active) {
				verifierFin(mc, p, c);
			}
			return;
		}
		if (!active || trajet != Trajet.AUCUN) {
			return;
		}
		Touches.mettre(mc.options.keySprint, false);

		// 0 bis. Dans un couloir : on balaie la rangée du regard.
		if (c.balayage && enCouloir() && visee == null && balayer(mc, p, c)) {
			verifierPlein(mc, p, c);
			if (active) {
				verifierFin(mc, p, c);
			}
			return;
		}
		// Seul le balayage marche en pas de côté ou à reculons : hors de lui, ces touches sont relâchées
		// (restées enfoncées pendant une visée précise, elles faisaient dériver le joueur jusque dans l'eau).
		Touches.mettre(mc.options.keyDown, false);
		Touches.mettre(mc.options.keyLeft, false);
		Touches.mettre(mc.options.keyRight, false);

		// 1. Une tâche à portée de bras.
		if (pause == 0) {
			if (visee != null && !encoreValable(p, visee)) {
				visee = null;
			}
			if (visee == null) {
				Vec3 yeux = p.getEyePosition();
				long ici = pieds(p).asLong();
				visee = Planificateur.aPortee(taches, yeux.x, yeux.y, yeux.z, p.getYRot(), c.portee,
						t -> faisable(p, t) && !masqueeDepuis(t, ici) && dansFenetre(p, t, c));
				if (visee != null) {
					commencerVisee(p, visee);
				}
			}
			if (visee != null) {
				lacher(mc);
				chemin = null;
				approche = null;
				vivantAncre = false;
				etat = "vise";
				gesteVers(mc, p, c);
				return;
			}
		}

		// 2. Sinon, marcher vers la prochaine.
		if (pause == 0 || marche) {
			marcher(mc, p, c);
		}
		verifierPlein(mc, p, c);
		if (!active) {
			return;
		}
		verifierFin(mc, p, c);
	}

	/** Les arrêts de sécurité (la garde), et la mémoire du tick d'avant. */
	private Raison surveiller(LocalPlayer p, ClientLevel level) {
		MoissonConfig c = MoissonClient.config();
		float vie = p.getHealth() + p.getAbsorptionAmount();
		garde.mort = p.isDeadOrDying();
		garde.vie = vie;
		// L'absorption qui expire n'est pas un coup ; un coup qu'elle encaisse se voit à hurtTime.
		garde.touche = p.getHealth() < derniereVie - 0.01f || p.hurtTime > dernierHurt;
		garde.deplacement = p.position().distanceTo(dernierePos);
		garde.mondeChange = level != monde;
		garde.monstre = Double.MAX_VALUE;
		if (c.rayonMonstres > 0) {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(c.rayonMonstres + 1),
					e -> e instanceof Enemy && e.isAlive())) {
				garde.monstre = Math.min(garde.monstre, e.distanceTo(p));
			}
		}
		derniereVie = p.getHealth();
		dernierHurt = p.hurtTime;
		dernierePos = p.position();
		return Garde.verifier(garde, c.garde());
	}

	// ------------------------------------------------------------------ ce qu'il y a à faire

	/** Relit la zone : plantes mûres, cases à resemer, objets tombés. */
	private void scanner(LocalPlayer p) {
		scanX = Integer.MIN_VALUE;
		avancerScan(Integer.MAX_VALUE);
		majTaches(p);
	}

	/** Ce que le dernier passage complet a trouvé à récolter ou à engraisser, sans les refus ni les mises de côté. */
	private List<Tache> tachesBlocs = new ArrayList<>();
	private List<Tache> scanEnCours = new ArrayList<>();
	private int scanX = Integer.MIN_VALUE;
	/** Les objets au sol de la zone, même si l'on ne les ramasse pas (inventaire plein, rangement). */
	private final List<Tache> objetsAuSol = new ArrayList<>();

	private long volumeZone() {
		return (long) (maxX - minX + 1) * (maxZ - minZ + 1) * (maxY - minY + 1);
	}

	/** Lit des colonnes de la zone, {@code budget} blocs au plus (une rangée entière au moins) ; la suite au prochain appel. */
	private void avancerScan(int budget) {
		if (scanX < minX || scanX > maxX) {
			scanX = minX;
			scanEnCours = new ArrayList<>();
		}
		MoissonConfig c = MoissonClient.config();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int parRangee = (maxZ - minZ + 1) * (maxY - minY + 1);
		int lus = 0;
		while (scanX <= maxX) {
			for (int z = minZ; z <= maxZ; z++) {
				for (int y = minY; y <= maxY; y++) {
					pos.set(scanX, y, z);
					Tache t = tacheIci(pos, monde.getBlockState(pos), c);
					if (t != null) {
						scanEnCours.add(t);
					}
				}
			}
			scanX++;
			lus += parRangee;
			if (lus > budget - parRangee) {
				break;
			}
		}
		if (scanX > maxX) {
			tachesBlocs = scanEnCours;
			scanEnCours = new ArrayList<>();
			scanX = Integer.MIN_VALUE;
		}
	}

	/** Ce qu'il y a à faire sur ce bloc : récolter, cueillir ou engraisser ; null s'il n'y a rien. */
	private Tache tacheIci(BlockPos pos, BlockState s, MoissonConfig c) {
		if (s.isAir()) {
			return null;
		}
		Cultures.Famille f = Cultures.famille(s);
		if (f == null || !Cultures.activee(f, c)) {
			return null;
		}
		int x = pos.getX();
		int y = pos.getY();
		int z = pos.getZ();
		if (Cultures.mure(monde, pos, s, f)) {
			Tache.Genre g = f == Cultures.Famille.BAIES ? Tache.Genre.CUEILLIR : Tache.Genre.RECOLTER;
			if (f == Cultures.Famille.CACAO) {
				// Depuis l'extérieur : le côté opposé au tronc.
				Direction d = s.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
				return Tache.bloc(g, x, y, z, d.getStepX(), d.getStepZ());
			}
			return Tache.bloc(g, x, y, z);
		}
		return c.poudreDOs && Cultures.aEngraisser(s) ? Tache.bloc(Tache.Genre.ENGRAIS, x, y, z) : null;
	}

	/** La liste des tâches du moment : les blocs du dernier passage toujours à faire, les semis, les objets. */
	private void majTaches(LocalPlayer p) {
		MoissonConfig c = MoissonClient.config();
		taches.clear();
		ignorees.values().removeIf(t -> t <= tick);
		boolean engraisDispo = c.poudreDOs && compter(p, Items.BONE_MEAL) > 0;
		for (Tache vue : tachesBlocs) {
			BlockPos pos = new BlockPos(vue.bx(), vue.by(), vue.bz());
			Tache t = tacheIci(pos, monde.getBlockState(pos), c);
			if (t == null || (t.genre() == Tache.Genre.ENGRAIS ? !engraisDispo : refusee(pos)) || ignoree(t)) {
				continue;
			}
			taches.add(t);
		}
		// Les refus se cumulent sur plusieurs récoltes : on garde la trace 2 minutes.
		recentes.values().removeIf(r -> tick - r[0] > 2400);
		for (Semis semis : aSemer.values()) {
			Tache t = tacheSemis(semis);
			if (semis.verifierA == 0 && !ignoree(t)) {
				taches.add(t);
			}
		}
		objetsAuSol.clear();
		AABB zone = new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1).inflate(1);
		for (ItemEntity item : monde.getEntitiesOfClass(ItemEntity.class, zone, ItemEntity::isAlive)) {
			Tache t = new Tache(Tache.Genre.RAMASSER, item.getX(), item.getY(), item.getZ(), item.getId());
			objetsAuSol.add(t);
			if (c.ramasser && !ignoree(t)) {
				taches.add(t);
			}
		}
	}

	/**
	 * Cette plante mûre vient-elle d'être récoltée par nous, sans semis depuis ? Alors le serveur a annulé
	 * la récolte : on compte, et au bout de REFUS_MAX fois on laisse la case de côté.
	 */
	private boolean refusee(BlockPos pos) {
		long cle = pos.asLong();
		long[] r = recentes.get(cle);
		// r = {tick de la récolte, refus vus, déjà compté pour cette récolte}
		if (r == null || r[2] == 1 || tick - r[0] > REFUS_DELAI) {
			return false;
		}
		// Trop tôt pour juger : le client ne voit le buisson cueilli (ou la plante cassée) qu'une fois la
		// réponse du serveur arrivée. On n'y touche pas en attendant (sinon on recasserait sans compter).
		if (tick - r[0] < 10) {
			return true;
		}
		r[1]++;
		r[2] = 1;
		if (r[1] < REFUS_MAX) {
			MoissonClient.LOGGER.info("(moisson) Récolte annulée par le serveur en {} ({}/{})", pos.toShortString(), r[1], REFUS_MAX);
			return false;
		}
		recentes.remove(cle);
		recoltesRefusees++;
		ignorees.put(Tache.cleBloc(pos.getX(), pos.getY(), pos.getZ()), tick + REFUS_IGNORE);
		MoissonClient.LOGGER.info("(moisson) Récolte refusée {} fois en {} : case laissée 5 min", REFUS_MAX, pos.toShortString());
		return true;
	}

	/** Une récolte (ou cueillette) vient d'être faite ici : on surveille qu'elle n'est pas annulée. */
	private void noterRecolte(BlockPos pos) {
		long[] r = recentes.computeIfAbsent(pos.asLong(), k -> new long[3]);
		r[0] = tick;
		r[2] = 0;
	}

	/** La tâche de semis de cette case (le cacao se sème depuis l'extérieur du tronc). */
	private static Tache tacheSemis(Semis semis) {
		BlockPos pos = semis.pos;
		if (semis.jeune.getBlock() instanceof CocoaBlock) {
			Direction d = semis.jeune.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
			return Tache.bloc(Tache.Genre.REPLANTER, pos.getX(), pos.getY(), pos.getZ(), d.getStepX(), d.getStepZ());
		}
		return Tache.bloc(Tache.Genre.REPLANTER, pos.getX(), pos.getY(), pos.getZ());
	}

	private boolean ignoree(Tache t) {
		Long jusqua = ignorees.get(cleIgnore(t));
		return jusqua != null && jusqua > tick;
	}

	private static long cleIgnore(Tache t) {
		// Les objets au sol (identifiants d'entité) et les blocs (positions) ne se mélangent pas.
		return t.genre().surUnBloc() ? t.cle() : ~t.cle();
	}

	/** La tâche est encore à faire et encore à portée (sinon on en choisit une autre). */
	private boolean encoreValable(LocalPlayer p, Tache t) {
		return taches.contains(t) && faisable(p, t)
				&& Planificateur.distanceBloc(p.getEyePosition().x, p.getEyePosition().y, p.getEyePosition().z, t.bx(), t.by(), t.bz())
				<= MoissonClient.config().portee + 0.3;
	}

	/** Peut-on la faire maintenant (graine ou poudre d'os dans l'inventaire, terre encore bonne…) ? */
	private boolean faisable(LocalPlayer p, Tache t) {
		BlockPos pos = new BlockPos(t.bx(), t.by(), t.bz());
		return switch (t.genre()) {
			case REPLANTER -> {
				Semis semis = aSemer.get(pos.asLong());
				yield semis != null && semis.verifierA == 0 && monde.getBlockState(pos).isAir()
						&& Cultures.solOk(monde, pos, semis.jeune) && compter(p, semis.graine) > 0;
			}
			case RECOLTER -> {
				BlockState s = monde.getBlockState(pos);
				Cultures.Famille f = Cultures.famille(s);
				yield f != null && Cultures.mure(monde, pos, s, f);
			}
			case CUEILLIR -> monde.getBlockState(pos).getBlock() instanceof SweetBerryBushBlock
					&& monde.getBlockState(pos).getValue(SweetBerryBushBlock.AGE) >= SweetBerryBushBlock.MAX_AGE;
			case ENGRAIS -> Cultures.aEngraisser(monde.getBlockState(pos)) && compter(p, Items.BONE_MEAL) > 0;
			case RAMASSER -> false;
		};
	}

	// ------------------------------------------------------------------ gestes

	/** Une nouvelle cible : un point au hasard dessus, une autre « main », l'outil choisi tout de suite. */
	private void commencerVisee(LocalPlayer p, Tache t) {
		geste.nouveauGeste(enCouloir());
		pointVise = pointVisible(p, t);
		arriveA = -1;
		essaisVisee = 0;
		if (pointVise == null) {
			laisserDIci(p, t);
			return;
		}
		BlockPos pos = new BlockPos(t.bx(), t.by(), t.bz());
		if (t.genre() == Tache.Genre.RECOLTER) {
			BlockState s = monde.getBlockState(pos);
			Cultures.Famille f = Cultures.famille(s);
			if (MoissonClient.config().meilleurOutil && besoinOutil(f)) {
				meilleurOutil(p, s);
			} else if (MoissonClient.config().houe && f == Cultures.Famille.SEMIS) {
				prendreHoue(p);
			}
		}
	}

	/**
	 * Le geste vers la cible visée : la main d'abord (graine, poudre d'os), la caméra qui y va, puis au tick
	 * suivant l'arrivée, le clic là où le rayon des yeux touche vraiment. S'il touche autre chose (une
	 * plante devant, le tronc), on essaie un autre point, puis on laisse cette cible pour un moment.
	 */
	private void gesteVers(Minecraft mc, LocalPlayer p, MoissonConfig c) {
		Tache t = visee;
		if (t == null || pointVise == null) {
			visee = null;
			return;
		}
		InteractionHand main = mainPour(mc, p, t);
		float[] angles = angles(p, pointVise);
		if (!Visee.arrive(p.getYRot(), p.getXRot(), angles[0], angles[1])) {
			float[] r = geste.pas(p.getYRot(), p.getXRot(), angles[0], angles[1], c.vitesseRegard);
			tourner(p, r[0], r[1]);
			arriveA = -1;
			return;
		}
		if (main == null) {
			// La graine arrive dans la barre rapide (échange envoyé) : on attend qu'elle y soit.
			return;
		}
		if (arriveA < 0) {
			arriveA = tick;
			return;
		}
		BlockHitResult hit = rayon(p);
		if (!touche(p, hit, t)) {
			viseesRatees++;
			if (++essaisVisee >= ESSAIS_VISEE) {
				if (trace) {
					MoissonClient.LOGGER.info("(moisson) {} : le rayon touche {} au lieu de la cible, laissée un moment",
							t.genre(), hit == null ? "rien" : hit.getBlockPos().toShortString());
				}
				// D'ici, la cible est masquée : on retient la case, la marche en cherchera une autre.
				masquees.computeIfAbsent(cleIgnore(t), k -> new java.util.HashSet<>()).add(pieds(p).asLong());
				ignorees.put(cleIgnore(t), tick + IGNORE_VISEE / 5);
				taches.remove(t);
				visee = null;
				return;
			}
			geste.nouveauGeste();
			pointVise = pointVisible(p, t);
			arriveA = -1;
			if (pointVise == null) {
				laisserDIci(p, t);
			}
			return;
		}
		executer(mc, p, t, main, hit);
		visee = null;
		pause = delaiEntreGestes(c);
	}

	/**
	 * Un point de la cible que les yeux voient vraiment d'ici (le rayon y arrive sans toucher autre chose),
	 * essayé avant de tourner la tête : un joueur ne vise pas ce qu'il ne voit pas. Null s'il n'y en a pas.
	 */
	private Vec3 pointVisible(LocalPlayer p, Tache t) {
		Vec3 yeux = p.getEyePosition();
		for (int essai = 0; essai < 8; essai++) {
			Vec3 point = pointAuHasard(t);
			Vec3 fin = point.add(point.subtract(yeux).normalize().scale(0.3));
			BlockHitResult hit = monde.clip(new ClipContext(yeux, fin, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
			if (hit.getType() == HitResult.Type.BLOCK && touche(p, hit, t)) {
				return point;
			}
		}
		return null;
	}

	/** D'ici, la cible est masquée : on retient la case, la marche en cherchera une autre (sans geste inutile). */
	private void laisserDIci(LocalPlayer p, Tache t) {
		viseesRatees++;
		masquees.computeIfAbsent(cleIgnore(t), k -> new java.util.HashSet<>()).add(pieds(p).asLong());
		ignorees.put(cleIgnore(t), tick + IGNORE_VISEE / 5);
		taches.remove(t);
		visee = null;
		pointVise = null;
	}

	/**
	 * Tourne la caméra vers (lacet, tangage) comme une souris : l'écart est arrondi à un nombre entier de
	 * « points » de souris, à la sensibilité du joueur (voir Souris). Toutes les rotations passent ici.
	 */
	void tourner(LocalPlayer p, float lacet, float tangage) {
		double pas = fr.piwi.moisson.logique.Souris.pas(Minecraft.getInstance().options.sensitivity().get());
		float dl = fr.piwi.moisson.logique.Souris.arrondir(Regard.ecart(p.getYRot(), lacet), pas);
		float dt = fr.piwi.moisson.logique.Souris.arrondir(Math.clamp(tangage, -90f, 90f) - p.getXRot(), pas);
		float avant = p.getXRot();
		p.setYRot(p.getYRot() + dl);
		p.setXRot(Math.clamp(p.getXRot() + dt, -90f, 90f));
		if (trace) {
			double aCoup = Math.hypot(dl - main.vLacet, (p.getXRot() - avant) - main.vTangage);
			if (aCoup > 6) {
				MoissonClient.LOGGER.info("(moisson) à-coup caméra {} (vitesse {} {} → {} {}), état {}, visée {}, balayage {}",
						String.format(java.util.Locale.ROOT, "%.1f", aCoup), main.vLacet, main.vTangage, dl, p.getXRot() - avant,
						etat, visee != null, cibleBalayage != null);
			}
		}
		// La vitesse réelle de la caméra (après l'arrondi de la souris), d'où partira le prochain pas.
		main.vLacet = dl;
		main.vTangage = p.getXRot() - avant;
		dernierTour = tick;
	}

	/** Lacet et tangage pour regarder ce point depuis les yeux. */
	private static float[] angles(LocalPlayer p, Vec3 point) {
		Vec3 yeux = p.getEyePosition();
		double dx = point.x - yeux.x;
		double dy = point.y - yeux.y;
		double dz = point.z - yeux.z;
		return new float[] {Regard.lacet(dx, dz), Regard.tangage(dx, dy, dz)};
	}

	/** Ce que le viseur touche vraiment, avec l'orientation actuelle (celle que le serveur connaît). */
	BlockHitResult rayon(LocalPlayer p) {
		Vec3 yeux = p.getEyePosition();
		Vec3 fin = yeux.add(p.getViewVector(1.0f).scale(p.blockInteractionRange() + 0.5));
		BlockHitResult hit = monde.clip(new ClipContext(yeux, fin, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
		return hit.getType() == HitResult.Type.BLOCK ? hit : null;
	}

	/** Le rayon touche-t-il ce qu'il faut : la plante, ou pour semer la bonne face du support ? */
	private boolean touche(LocalPlayer p, BlockHitResult hit, Tache t) {
		if (hit == null || !p.isWithinBlockInteractionRange(hit.getBlockPos(), 0.0)) {
			return false;
		}
		BlockPos pos = new BlockPos(t.bx(), t.by(), t.bz());
		if (t.genre() == Tache.Genre.REPLANTER) {
			Semis semis = aSemer.get(pos.asLong());
			return semis != null && hit.getBlockPos().equals(Cultures.support(pos, semis.jeune))
					&& hit.getDirection() == Cultures.faceSupport(semis.jeune);
		}
		return hit.getBlockPos().equals(pos);
	}

	/**
	 * Un point au hasard sur la cible, loin des bords : dans la forme de la plante, ou pour semer sur la
	 * face du support (juste sous sa surface, pour que le rayon entre par cette face).
	 */
	private Vec3 pointAuHasard(Tache t) {
		BlockPos pos = new BlockPos(t.bx(), t.by(), t.bz());
		if (t.genre() == Tache.Genre.REPLANTER) {
			Semis semis = aSemer.get(pos.asLong());
			if (semis != null) {
				BlockPos support = Cultures.support(pos, semis.jeune);
				Direction face = Cultures.faceSupport(semis.jeune);
				VoxelShape forme = monde.getBlockState(support).getShape(monde, support);
				AABB b = forme.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : forme.bounds();
				double[] q = geste.pointAuHasard(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, 0.2);
				// Sur la face : la coordonnée de cette face, 5 centièmes à l'intérieur.
				switch (face.getAxis()) {
					case X -> q[0] = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? b.maxX - 0.05 : b.minX + 0.05;
					case Y -> q[1] = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? b.maxY - 0.05 : b.minY + 0.05;
					case Z -> q[2] = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? b.maxZ - 0.05 : b.minZ + 0.05;
				}
				return new Vec3(support.getX() + q[0], support.getY() + q[1], support.getZ() + q[2]);
			}
		}
		VoxelShape forme = monde.getBlockState(pos).getShape(monde, pos);
		AABB b = forme.isEmpty() ? new AABB(0.2, 0, 0.2, 0.8, 0.8, 0.8) : forme.bounds();
		double[] q = geste.pointAuHasard(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, 0.2);
		return new Vec3(pos.getX() + q[0], pos.getY() + q[1], pos.getZ() + q[2]);
	}

	/**
	 * La main qui fera le geste, avec ce qu'il faut dedans (pris pendant qu'on vise, comme on fait défiler
	 * la barre en tournant la tête) ; null tant qu'une graine est en route vers la barre rapide.
	 */
	private InteractionHand mainPour(Minecraft mc, LocalPlayer p, Tache t) {
		return switch (t.genre()) {
			case REPLANTER -> {
				Semis semis = aSemer.get(BlockPos.asLong(t.bx(), t.by(), t.bz()));
				yield semis == null ? InteractionHand.MAIN_HAND : prendre(mc, p, semis.graine);
			}
			case ENGRAIS -> prendre(mc, p, Items.BONE_MEAL);
			case CUEILLIR -> mainSans(p, Items.BONE_MEAL);
			default -> InteractionHand.MAIN_HAND;
		};
	}

	private void executer(Minecraft mc, LocalPlayer p, Tache t, InteractionHand main, BlockHitResult hit) {
		MultiPlayerGameMode gameMode = mc.gameMode;
		BlockPos pos = new BlockPos(t.bx(), t.by(), t.bz());
		taches.remove(t);
		switch (t.genre()) {
			case RECOLTER -> commencerCasse(mc, p, pos, hit.getDirection());
			case REPLANTER -> semer(mc, p, pos, main, hit);
			case CUEILLIR -> {
				if (cliquer(p, gameMode, main, hit)) {
					cueillies++;
				}
				if (trace) {
					MoissonClient.LOGGER.info("(moisson) cueilli en {} depuis {}", pos.toShortString(), p.position());
				}
				noterRecolte(pos);
			}
			case ENGRAIS -> {
				// Compté au clic : en 26.1.2 le client ne dit pas « consommé » pour la poudre d'os.
				cliquer(p, gameMode, main, hit);
				engrais++;
			}
			case RAMASSER -> {
			}
		}
	}

	private Vec3 pointCasse;

	private void commencerCasse(Minecraft mc, LocalPlayer p, BlockPos pos, Direction face) {
		BlockState s = monde.getBlockState(pos);
		Cultures.Famille f = Cultures.famille(s);
		if (f == null) {
			return;
		}
		float progres = s.getDestroyProgress(p, monde, pos);
		if (progres <= 0) {
			ignorees.put(Tache.cleBloc(pos.getX(), pos.getY(), pos.getZ()), tick + IGNORE_TICKS);
			return;
		}
		casse = pos;
		pointCasse = visee != null && pointVise != null ? pointVise : Vec3.atCenterOf(pos);
		faceCasse = face;
		familleCasse = f;
		etatCasse = s;
		ticksCasse = 0;
		maxTicksCasse = 3 * Mth.ceil(1.0f / progres) + 20;
		etat = "récolte";
		mc.gameMode.startDestroyBlock(pos, face);
		Compat.afterMiningTick(monde, p, pos, faceCasse);
		if (monde.getBlockState(pos).getBlock() != s.getBlock()) {
			casseFinie(pos);
		}
	}

	/** Un bloc qui ne part pas d'un coup (melon, citrouille, cactus, bambou) : on continue de taper. */
	private void continuerCasse(Minecraft mc, LocalPlayer p) {
		BlockPos pos = casse;
		if (monde.getBlockState(pos).getBlock() != etatCasse.getBlock()) {
			casseFinie(pos);
			return;
		}
		lacher(mc);
		if (++ticksCasse > maxTicksCasse || !p.isWithinBlockInteractionRange(pos, 0.5)) {
			if (trace) {
				MoissonClient.LOGGER.info("(moisson) casse abandonnée en {} après {} ticks", pos.toShortString(), ticksCasse);
			}
			mc.gameMode.stopDestroyBlock();
			ignorees.put(Tache.cleBloc(pos.getX(), pos.getY(), pos.getZ()), tick + IGNORE_TICKS);
			casse = null;
			return;
		}
		// La main tient la souris sur le bloc, avec un léger tremblé.
		if (pointCasse != null) {
			float[] a = angles(p, pointCasse);
			float[] r = geste.pas(p.getYRot(), p.getXRot(), a[0] + (random.nextFloat() - 0.5f) * 0.6f,
					a[1] + (random.nextFloat() - 0.5f) * 0.4f, MoissonClient.config().vitesseRegard);
			tourner(p, r[0], r[1]);
		}
		if (mc.gameMode.continueDestroyBlock(pos, faceCasse)) {
			Compat.afterMiningTick(monde, p, pos, faceCasse);
		}
		if (monde.getBlockState(pos).getBlock() != etatCasse.getBlock()) {
			casseFinie(pos);
		}
	}

	private void casseFinie(BlockPos pos) {
		// Le serveur peut refuser une casse prédite par le client (le bloc revient) : refaite juste après au
		// même endroit, elle ne compte qu'une fois.
		if (!pos.equals(derniereCasse) || tick - tickDerniereCasse > 40) {
			recoltes++;
		}
		derniereCasse = pos.immutable();
		tickDerniereCasse = tick;
		LocalPlayer joueur = Minecraft.getInstance().player;
		if (joueur != null && joueur.getMainHandItem().is(net.minecraft.tags.ItemTags.HOES)) {
			recoltesHoue++;
		}
		noterRecolte(pos);
		if (trace) {
			MoissonClient.LOGGER.info("(moisson) récolté {} en {}", etatCasse, pos.toShortString());
		}
		MoissonConfig c = MoissonClient.config();
		if (c.replanter && (familleCasse == Cultures.Famille.SEMIS || familleCasse == Cultures.Famille.CACAO)) {
			BlockState jeune = Cultures.jeunePlante(etatCasse);
			aSemer.put(pos.asLong(), new Semis(pos.immutable(), jeune, Cultures.graine(etatCasse)));
			// Tout de suite dans la liste : on resème avant de partir plus loin.
			taches.add(tacheSemis(aSemer.get(pos.asLong())));
		}
		casse = null;
		pause = delaiEntreGestes(c);
	}

	private void semer(Minecraft mc, LocalPlayer p, BlockPos pos, InteractionHand main, BlockHitResult hit) {
		Semis semis = aSemer.get(pos.asLong());
		if (semis == null) {
			return;
		}
		etat = "sème";
		cliquer(p, mc.gameMode, main, hit);
		if (trace) {
			MoissonClient.LOGGER.info("(moisson) semé {} en {}", semis.graine, pos.toShortString());
		}
		// Semé : si la plante redevient mûre (poudre d'os), ce n'est pas un refus du serveur.
		recentes.remove(pos.asLong());
		semis.essais++;
		semis.verifierA = tick + CONFIRMATION;
	}

	/** Un clic droit là où le viseur touche, comme le jeu le fait (le geste du bras compris). */
	private boolean cliquer(LocalPlayer p, MultiPlayerGameMode gameMode, InteractionHand main, BlockHitResult cible) {
		ItemStack tenu = p.getItemInHand(main).copy();
		InteractionResult result = gameMode.useItemOn(p, main, cible);
		Compat.afterUseItemOn(p, main, tenu, result);
		return result.consumesAction();
	}

	/**
	 * Le semis a-t-il pris ? Le client place la plante tout de suite (prédiction) ; si le serveur refuse
	 * (plugin, protection), elle disparaît. On regarde donc un peu plus tard.
	 */
	private void verifierSemis(LocalPlayer p) {
		var it = aSemer.values().iterator();
		while (it.hasNext()) {
			Semis semis = it.next();
			BlockState ici = monde.getBlockState(semis.pos);
			if (semis.verifierA == 0) {
				// Plus rien à semer ici : quelqu'un l'a fait, ou la terre n'en veut plus (piétinée, retournée).
				// Plus rien à semer ici (quelqu'un l'a fait, la terre est piétinée ou retournée) — mais seulement si
				// ça dure : juste après une casse, le serveur peut remettre la plante un instant (resynchronisation).
				if (!ici.isAir() || !Cultures.solOk(monde, semis.pos, semis.jeune)) {
					if (semis.empecheDepuis < 0) {
						semis.empecheDepuis = tick;
					} else if (tick - semis.empecheDepuis > OUBLI_SEMIS) {
						if (trace) {
							MoissonClient.LOGGER.info("(moisson) semis oublié en {} : {}, support {} = {}", semis.pos.toShortString(), ici,
									Cultures.support(semis.pos, semis.jeune).toShortString(), monde.getBlockState(Cultures.support(semis.pos, semis.jeune)));
						}
						it.remove();
					}
				} else {
					semis.empecheDepuis = -1;
				}
				continue;
			}
			if (tick < semis.verifierA) {
				continue;
			}
			if (ici.getBlock() == semis.jeune.getBlock()) {
				replantees++;
				it.remove();
			} else if (ici.isAir() && semis.essais < ESSAIS_SEMIS && Cultures.solOk(monde, semis.pos, semis.jeune)) {
				semis.verifierA = 0;
			} else {
				nonConfirmees++;
				MoissonClient.LOGGER.info("(moisson) Semis non confirmé en {} : {} après {} essais", semis.pos, ici, semis.essais);
				it.remove();
			}
		}
	}

	// ------------------------------------------------------------------ inventaire

	private static int compter(LocalPlayer p, Item item) {
		int n = 0;
		Inventory inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (s.is(item)) {
				n += s.getCount();
			}
		}
		return n;
	}

	/**
	 * La main qui tient l'objet : main secondaire, main principale, une case de la barre rapide qu'on
	 * sélectionne, ou une case de l'inventaire qu'on échange avec la barre rapide (null : à reprendre au tick
	 * suivant, le temps que l'échange arrive).
	 */
	private long prochainEchange;

	private InteractionHand prendre(Minecraft mc, LocalPlayer p, Item item) {
		if (p.getOffhandItem().is(item)) {
			return InteractionHand.OFF_HAND;
		}
		// Houe en main et main secondaire libre : les graines y vont (comme la touche F dans l'inventaire),
		// on resème ensuite d'un clic droit sans lâcher la houe.
		if (MoissonClient.config().houe && GRAINES.contains(item) && p.getMainHandItem().is(net.minecraft.tags.ItemTags.HOES)
				&& p.getOffhandItem().isEmpty()) {
			if (tick < prochainEchange) {
				// L'échange précédent n'a pas pris (le serveur l'a refusé) : on ne le renvoie pas à chaque tick.
				return null;
			}
			Inventory inv = p.getInventory();
			for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
				if (inv.getItem(slot).is(item)) {
					int caseMenu = slot < Inventory.SELECTION_SIZE ? net.minecraft.world.inventory.InventoryMenu.USE_ROW_SLOT_START + slot : slot;
					mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, caseMenu, 40, ContainerInput.SWAP, p);
					prochainEchange = tick + 10;
					return null;
				}
			}
		}
		if (p.getMainHandItem().is(item)) {
			return InteractionHand.MAIN_HAND;
		}
		Inventory inv = p.getInventory();
		for (int slot = 0; slot < Inventory.SELECTION_SIZE; slot++) {
			if (inv.getItem(slot).is(item)) {
				selectionner(inv, slot);
				return InteractionHand.MAIN_HAND;
			}
		}
		if (tick < prochainEchange) {
			return null;
		}
		for (int slot = Inventory.SELECTION_SIZE; slot < Inventory.INVENTORY_SIZE; slot++) {
			if (inv.getItem(slot).is(item)) {
				prochainEchange = tick + 10;
				int vers = caseLibreBarre(inv);
				// Menu de l'inventaire : les cases 9 à 35 sont celles de l'inventaire, le bouton = case de la barre.
				mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, slot, vers, ContainerInput.SWAP, p);
				return null;
			}
		}
		return null;
	}

	/** Une case de la barre rapide où amener une graine : vide si possible, jamais celle en main. */
	private static int caseLibreBarre(Inventory inv) {
		for (int slot = 0; slot < Inventory.SELECTION_SIZE; slot++) {
			if (inv.getItem(slot).isEmpty()) {
				return slot;
			}
		}
		// Barre pleine : on prend la place d'un objet ordinaire, pas celle d'un outil.
		for (int slot = Inventory.SELECTION_SIZE - 1; slot >= 0; slot--) {
			if (slot != inv.getSelectedSlot() && !inv.getItem(slot).isDamageableItem() && !Rangement.estShulker(inv.getItem(slot))) {
				return slot;
			}
		}
		return inv.getSelectedSlot() == Inventory.SELECTION_SIZE - 1 ? Inventory.SELECTION_SIZE - 2 : Inventory.SELECTION_SIZE - 1;
	}

	private void selectionner(Inventory inv, int slot) {
		if (inv.getSelectedSlot() != slot) {
			if (restoreSlot < 0) {
				restoreSlot = inv.getSelectedSlot();
			}
			inv.setSelectedSlot(slot);
		}
	}

	/** Une main qui ne tient pas cet objet (pour cueillir sans mettre de poudre d'os sur le buisson). */
	private InteractionHand mainSans(LocalPlayer p, Item item) {
		if (!p.getMainHandItem().is(item)) {
			return InteractionHand.MAIN_HAND;
		}
		if (!p.getOffhandItem().is(item)) {
			return InteractionHand.OFF_HAND;
		}
		Inventory inv = p.getInventory();
		for (int slot = 0; slot < Inventory.SELECTION_SIZE; slot++) {
			if (!inv.getItem(slot).is(item)) {
				selectionner(inv, slot);
				return InteractionHand.MAIN_HAND;
			}
		}
		return InteractionHand.MAIN_HAND;
	}

	/** La houe de la barre rapide (le plus de Fortune, jamais une presque cassée), si on n'en tient pas déjà une. */
	private boolean prendreHoue(LocalPlayer p) {
		if (houeUtilisable(p.getMainHandItem())) {
			return false;
		}
		Inventory inv = p.getInventory();
		int meilleure = -1;
		int fortune = -1;
		for (int slot = 0; slot < Inventory.SELECTION_SIZE; slot++) {
			ItemStack stack = inv.getItem(slot);
			if (houeUtilisable(stack) && fortune(stack) > fortune) {
				meilleure = slot;
				fortune = fortune(stack);
			}
		}
		if (meilleure >= 0) {
			selectionner(inv, meilleure);
		}
		return meilleure >= 0;
	}

	/** Une plante qui use ce qu'on tient, ou se casse plus vite avec le bon outil. */
	private static boolean besoinOutil(Cultures.Famille f) {
		return f == Cultures.Famille.FRUIT || f == Cultures.Famille.TIGE || f == Cultures.Famille.CACAO;
	}

	/**
	 * Le bon outil en main pour cette plante. Vrai si l'on vient de changer de case : le serveur ne
	 * l'apprend qu'au tick suivant, donc on casse à ce moment-là (sinon la Fortune ne compterait pas).
	 */
	private boolean changerOutil(LocalPlayer p, BlockState s, Cultures.Famille f, MoissonConfig c) {
		if (f == Cultures.Famille.SEMIS && c.houe) {
			return prendreHoue(p);
		}
		return c.meilleurOutil && besoinOutil(f) && meilleurOutil(p, s);
	}

	private static boolean houeUtilisable(ItemStack stack) {
		return stack.is(net.minecraft.tags.ItemTags.HOES)
				&& (!stack.isDamageableItem() || stack.getMaxDamage() - stack.getDamageValue() > 5);
	}

	private static int fortune(ItemStack stack) {
		for (var e : stack.getEnchantments().entrySet()) {
			if (e.getKey().is(net.minecraft.world.item.enchantment.Enchantments.FORTUNE)) {
				return e.getIntValue();
			}
		}
		return 0;
	}

	/** Récoltes faites houe en main (pour les tests et le bilan). */
	private int recoltesHoue;

	public int recoltesHoue() {
		return recoltesHoue;
	}

	/** La hache pour un melon, l'épée pour un bambou… si la barre rapide en a une. */
	private boolean meilleurOutil(LocalPlayer p, BlockState s) {
		Inventory inv = p.getInventory();
		int avant = inv.getSelectedSlot();
		int meilleur = avant;
		// Celui qu'on tient aussi peut être au bord de la casse : n'importe quoi d'autre vaut mieux.
		float vitesse = presqueCasse(inv.getItem(meilleur)) ? -1 : inv.getItem(meilleur).getDestroySpeed(s);
		for (int slot = 0; slot < Inventory.SELECTION_SIZE; slot++) {
			ItemStack stack = inv.getItem(slot);
			if (!presqueCasse(stack) && !Rangement.estShulker(stack) && stack.getDestroySpeed(s) > vitesse) {
				meilleur = slot;
				vitesse = stack.getDestroySpeed(s);
			}
		}
		selectionner(inv, meilleur);
		return inv.getSelectedSlot() != avant;
	}

	/** Encore 5 points au plus (une épée en perd deux par bloc). */
	private static boolean presqueCasse(ItemStack stack) {
		return stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() <= 5;
	}

	private static void compterInventaire(LocalPlayer p, Map<Item, Integer> dans) {
		dans.clear();
		Inventory inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (!s.isEmpty()) {
				dans.merge(s.getItem(), s.getCount(), Integer::sum);
			}
		}
	}

	/** Ce qui entre dans l'inventaire pendant la session (les graines resemées n'en sortent pas du butin). */
	private void suivreButin(LocalPlayer p) {
		Map<Item, Integer> maintenant = new HashMap<>();
		compterInventaire(p, maintenant);
		for (Map.Entry<Item, Integer> e : maintenant.entrySet()) {
			int gain = e.getValue() - inventairePrecedent.getOrDefault(e.getKey(), 0);
			if (gain > 0 && !Rangement.estShulker(new ItemStack(e.getKey()))) {
				butin.merge(e.getKey(), gain, Integer::sum);
			}
		}
		inventairePrecedent.clear();
		inventairePrecedent.putAll(maintenant);
	}

	// ------------------------------------------------------------------ marche

	/** La case des pieds (debout sur de la terre labourée, haute de 15/16, les pieds sont au-dessus). */
	/**
	 * La case où le joueur se tient. Accroupi au bord d'une rigole, son centre peut dépasser au-dessus de
	 * l'eau : c'est alors la case voisine qui le porte (sinon le chemin partirait de l'eau et il resterait
	 * suspendu au bord).
	 */
	private BlockPos pieds(LocalPlayer p) {
		BlockPos ici = BlockPos.containing(p.getX(), p.getY() + 0.2, p.getZ());
		if (monde == null || !p.onGround()) {
			return ici;
		}
		Terrain t = new Terrain();
		if (t.debout(ici.getX(), ici.getY(), ici.getZ())) {
			return ici;
		}
		BlockPos meilleure = ici;
		double meilleureDistance = Double.MAX_VALUE;
		double demi = p.getBbWidth() / 2.0;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				int x = ici.getX() + dx;
				int z = ici.getZ() + dz;
				// Seules les cases que la boîte du joueur recouvre peuvent le porter.
				boolean sous = p.getX() + demi > x && p.getX() - demi < x + 1 && p.getZ() + demi > z && p.getZ() - demi < z + 1;
				if (!sous || !t.debout(x, ici.getY(), z)) {
					continue;
				}
				double d = Math.hypot(x + 0.5 - p.getX(), z + 0.5 - p.getZ());
				if (d < meilleureDistance) {
					meilleureDistance = d;
					meilleure = new BlockPos(x, ici.getY(), z);
				}
			}
		}
		return meilleure;
	}

	private void marcher(Minecraft mc, LocalPlayer p, MoissonConfig c) {
		if (approche != null) {
			approcher(mc, p, c);
			return;
		}
		if (chemin == null || etape >= chemin.size()) {
			chemin = null;
			boolean enRoute = planifierLigne(p, c);
			if (!enRoute && rechercheRatee) {
				rechercheRatee = false;
				return;
			}
			if (!enRoute && ligneDroite && passage != null && iPassage >= passage.size()) {
				// Au bout de la ligne : la suivante à côté, dans l'autre sens ; sinon on s'arrête.
				if (c.ligneRetour && !c.rangee && ligneSuivante(c)) {
					enRoute = planifierLigne(p, c);
				}
				// Une case de la ligne encore à faire (restée derrière, semis pas encore possible au passage) :
				// on y retourne avant de s'arrêter. La zone ne contient que la ligne.
				boolean resteTravail = taches.stream().anyMatch(t -> ((t.genre() == Tache.Genre.RECOLTER || t.genre() == Tache.Genre.REPLANTER)
						&& !ignoree(t) && faisable(p, t))
						|| (t.genre() == Tache.Genre.RAMASSER && !ignoree(t) && p.distanceToSqr(t.x(), t.y(), t.z()) < 36));
				// Des semis pas encore confirmés par le serveur : on attend sur place (sans repartir).
				boolean attenteSemis = aSemer.values().stream().anyMatch(semis -> semis.verifierA > 0);
				if (!enRoute && (resteTravail || attenteSemis)) {
					if (resteTravail) {
						enRoute = planifier(p, c);
					}
					// Déjà à portée (rien à marcher) : la visée s'en charge aux ticks suivants. Au plus 10 s
					// sans pouvoir rien faire, puis on s'arrête quand même.
					if (!enRoute && ++attenteFinDeLigne < FIN_DE_LIGNE_MAX) {
						return;
					}
				}
				if (!enRoute) {
					arreter(mc, Raison.LIGNE);
					return;
				}
				attenteFinDeLigne = 0;
			}
			if (!enRoute && !ligneDroite) {
				enRoute = planifier(p, c);
			}
			if (!enRoute) {
				lacher(mc);
				etat = "attend";
				attendreVivant(p, c);
				return;
			}
			vivantAncre = false;
			if (approche != null) {
				approcher(mc, p, c);
				return;
			}
		}
		Chemin.Case cible = chemin.get(etape);
		double cx = cible.x() + 0.5;
		double cz = cible.z() + 0.5;
		double dx = cx - p.getX();
		double dz = cz - p.getZ();
		double distance = Math.sqrt(dx * dx + dz * dz);
		if (distance < seuilEtape && Math.abs(p.getY() + 0.2 - cible.y()) < 0.8) {
			etape++;
			nouvelleEtape();
			ticksSansProgres = 0;
			meilleureDistance = Double.MAX_VALUE;
			if (etape >= chemin.size()) {
				chemin = null;
				lacher(mc);
				return;
			}
			cible = chemin.get(etape);
			dx = cible.x() + 0.5 - p.getX();
			dz = cible.z() + 0.5 - p.getZ();
			distance = Math.sqrt(dx * dx + dz * dz);
		}
		if (distance < meilleureDistance - 0.02) {
			meilleureDistance = distance;
			ticksSansProgres = 0;
		} else if (++ticksSansProgres > BLOQUE_ABANDON) {
			abandonnerChemin(mc, p, c);
			return;
		}
		etat = "marche";
		// Les yeux sur le champ devant soi, plus ou moins bas, et ça change de temps en temps.
		if (tick >= changerTangageA) {
			tangageMarche = 15f + random.nextFloat() * 25f;
			changerTangageA = tick + 30 + random.nextInt(60);
		}
		float lacet = Regard.lacet(dx, dz);
		float[] r = tete.pas(p.getYRot(), p.getXRot(), lacet, tangageMarche, Math.min(20f, c.vitesseRegard));
		tourner(p, r[0], r[1]);
		boolean aligne = Math.abs(Regard.ecart(p.getYRot(), lacet)) < 35f;
		// Garde-fou : le corps, un demi-bloc plus loin dans le sens de la marche, toucherait un buisson de
		// baies ou un cactus → on n'avance pas (l'étape est atteinte si on y est presque).
		double yaw = Math.toRadians(p.getYRot());
		if (piqueDevant(p, -Math.sin(yaw), Math.cos(yaw))) {
			Touches.mettre(mc.options.keyUp, false);
			marche = true;
			if (distance < 0.6) {
				etape++;
				nouvelleEtape();
			}
			return;
		}
		Touches.mettre(mc.options.keyUp, aligne);
		// Près d'un trou (l'eau d'irrigation) : accroupi, on ne peut pas tomber du bord.
		// Dans l'eau, jamais accroupi (on coulerait) : on nage vers le bord en sautant.
		boolean dansLEau = p.isInWater();
		Touches.mettre(mc.options.keyShift, !dansLEau && (presDUnTrou(cible) || presDUnTrou(pieds(p))));
		BlockPos ici = pieds(p);
		boolean monte = cible.y() > ici.getY() && p.onGround() && !dansLEau;
		// Un saut qui retombe sur de la terre labourée l'écrase une fois sur deux ou plus, et la case est perdue.
		// Pour se décoincer, on ne saute donc que loin de toute terre labourée (depuis le bord en pierre du
		// champ, on retomberait dessus) et jamais au bord d'une rigole. Monter d'un bloc reste permis.
		boolean decoince = ticksSansProgres == BLOQUE_SAUT && p.onGround() && !terreAutour(ici) && !presDUnTrou(ici);
		// Dans l'eau, on nage vers le haut jusqu'à en être sorti : la touche tenue, on se hisse sur le bord sans
		// retomber dessus (vérifié par le test « chute » : quinze sorties, pas une case écrasée).
		Touches.mettre(mc.options.keyJump, monte || decoince || dansLEau);
		marche = true;
	}

	/** On vient de tomber dans l'eau : on en sort avant toute autre chose, jusqu'à avoir les pieds au sec. */
	private boolean sortieDeLEau;

	/**
	 * Hors de l'eau, vers la case praticable la plus proche : regard et marche vers elle, saut tenu pour
	 * remonter, relâché dès que le bord est assez près pour s'y hisser.
	 * Faux s'il n'y a aucun bord à portée.
	 */
	private boolean sortirDeLEau(Minecraft mc, LocalPlayer p) {
		Terrain terrain = new Terrain();
		BlockPos ici = BlockPos.containing(p.getX(), p.getY() + 0.2, p.getZ());
		BlockPos bord = null;
		double pres = Double.MAX_VALUE;
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				for (int dy = 0; dy <= 1; dy++) {
					BlockPos q = ici.offset(dx, dy, dz);
					double d = Math.hypot(q.getX() + 0.5 - p.getX(), q.getZ() + 0.5 - p.getZ());
					if (d < pres && terrain.debout(q.getX(), q.getY(), q.getZ())) {
						pres = d;
						bord = q;
					}
				}
			}
		}
		if (bord == null) {
			return false;
		}
		if (!sortieDeLEau) {
			lacher(mc);
			sortieDeLEau = true;
			visee = null;
			approche = null;
			chemin = null;
		}
		etat = "marche";
		marche = true;
		double dx = bord.getX() + 0.5 - p.getX();
		double dz = bord.getZ() + 0.5 - p.getZ();
		float lacet = Regard.lacet(dx, dz);
		float[] r = tete.pas(p.getYRot(), p.getXRot(), lacet, 20f, Math.min(20f, MoissonClient.config().vitesseRegard));
		tourner(p, r[0], r[1]);
		double rel = Math.toRadians(Regard.ecart(p.getYRot(), lacet));
		// Contre le bord, le jeu relance la montée à chaque tick : on y appuie une fois, on se laisse porter, et on
		// avance de nouveau une fois au-dessus. Appuyer tout du long ferait monter de 0,6 bloc, et une chute de
		// plus d'un demi-bloc peut écraser la terre labourée.
		double sousLeBord = bord.getY() - 0.06 - p.getY();
		boolean pousse = dx * dx + dz * dz > 0.04 && (sousLeBord <= 0 || p.getDeltaMovement().y < 0.2);
		Touches.mettre(mc.options.keyUp, pousse && Math.cos(rel) > 0.38);
		Touches.mettre(mc.options.keyDown, pousse && Math.cos(rel) < -0.38);
		Touches.mettre(mc.options.keyRight, pousse && Math.sin(rel) > 0.38);
		Touches.mettre(mc.options.keyLeft, pousse && Math.sin(rel) < -0.38);
		Touches.mettre(mc.options.keyShift, false);
		Touches.mettre(mc.options.keySprint, false);
		// À moins de 0,6 bloc sous le bord, le jeu hisse le joueur tout seul : plus besoin de sauter.
		Touches.mettre(mc.options.keyJump, p.isInWater() && p.getY() < bord.getY() - 0.62);
		return true;
	}

	/** De la terre labourée sous cette case ou une de ses huit voisines ? */
	private boolean terreAutour(BlockPos pieds) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (monde.getBlockState(pieds.offset(dx, -1, dz)).getBlock() instanceof FarmlandBlock) {
					return true;
				}
			}
		}
		return false;
	}

	private void nouvelleEtape() {
		seuilEtape = 0.22 + random.nextDouble() * 0.18;
		// En marchant, la tête suit le chemin sans s'arrêter à chaque case.
		tete.nouveauGeste(true);
	}

	/** Rien à faire : la caméra vit un peu (comme Hameçon), le joueur n'est pas une statue. */
	private void attendreVivant(LocalPlayer p, MoissonConfig c) {
		if (!c.cameraVivante) {
			return;
		}
		if (vivantAncre && (Math.abs(Regard.ecart(p.getYRot(), vivantLacet)) > 1.5f || Math.abs(p.getXRot() - vivantTangage) > 1.5f)) {
			// Le joueur a bougé la souris : la caméra vit désormais autour de là où il regarde.
			vivantAncre = false;
		}
		if (!vivantAncre) {
			vivant.ancrer(p.getYRot(), p.getXRot());
			vivantLacet = p.getYRot();
			vivantTangage = p.getXRot();
			vivantAncre = true;
		}
		// La caméra vivante suit sa propre trajectoire ; le joueur s'en approche au pas de la souris.
		float[] a = vivant.tick(vivantLacet, vivantTangage, c.amplitudeCamera);
		vivantLacet = a[0];
		vivantTangage = a[1];
		tourner(p, a[0], a[1]);
	}

	private boolean presDUnTrou(Chemin.Case c) {
		return presDUnTrou(new BlockPos(c.x(), c.y(), c.z()));
	}

	/**
	 * Au bord d'un trou (une rigole) ET tout près de ce bord : le corps à moins de 15 cm de la limite de la
	 * case. Au milieu de la rangée qui longe l'eau, on marche debout (comme à la main) ; on s'accroupit
	 * seulement si l'on dérive vers le bord.
	 */
	private boolean presDuBord(LocalPlayer p) {
		BlockPos ici = pieds(p);
		Terrain t = new Terrain();
		double demi = p.getBbWidth() / 2.0 + 0.15;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			int x = ici.getX() + d.getStepX();
			int z = ici.getZ() + d.getStepZ();
			int y = ici.getY();
			if (t.debout(x, y, z) || !t.libre(x, y, z) || t.debout(x, y - 1, z)) {
				continue;
			}
			double bord = switch (d) {
				case EAST -> ici.getX() + 1 - p.getX();
				case WEST -> p.getX() - ici.getX();
				case SOUTH -> ici.getZ() + 1 - p.getZ();
				default -> p.getZ() - ici.getZ();
			};
			if (bord < demi) {
				return true;
			}
		}
		return false;
	}

	private boolean presDUnTrou(BlockPos pieds) {
		Terrain t = new Terrain();
		for (Direction d : Direction.Plane.HORIZONTAL) {
			int x = pieds.getX() + d.getStepX();
			int z = pieds.getZ() + d.getStepZ();
			int y = pieds.getY();
			if (!t.debout(x, y, z) && t.libre(x, y, z) && !t.debout(x, y - 1, z)) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ allers-retours

	/**
	 * Le champ où l'on active : en partant des cases cultivées près du joueur, toutes celles qui se touchent
	 * (plantes, terre labourée ou sable des âmes nus, rigoles d'eau entre deux rangées), jusqu'aux bords.
	 * Renvoie {x0, z0, x1, z1, nombre de cases}, ou null s'il n'y a pas de champ sous les pieds.
	 */
	private int[] detecterChamp(LocalPlayer p, MoissonConfig c) {
		BlockPos ici = pieds(p);
		int y = ici.getY();
		long depart = Long.MIN_VALUE;
		for (int r = 0; r <= 4 && depart == Long.MIN_VALUE; r++) {
			for (int dx = -r; dx <= r && depart == Long.MIN_VALUE; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) == r && estChamp(ici.getX() + dx, y, ici.getZ() + dz, false)) {
						depart = BlockPos.asLong(ici.getX() + dx, y, ici.getZ() + dz);
						break;
					}
				}
			}
		}
		if (depart == Long.MIN_VALUE) {
			return null;
		}
		java.util.ArrayDeque<Long> file = new java.util.ArrayDeque<>();
		java.util.Set<Long> vus = new java.util.HashSet<>();
		file.add(depart);
		vus.add(depart);
		int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE, n = 0;
		while (!file.isEmpty() && n < 40_000) {
			long k = file.poll();
			int x = BlockPos.getX(k);
			int z = BlockPos.getZ(k);
			n++;
			x0 = Math.min(x0, x);
			z0 = Math.min(z0, z);
			x1 = Math.max(x1, x);
			z1 = Math.max(z1, z);
			for (Direction d : Direction.Plane.HORIZONTAL) {
				int nx = x + d.getStepX();
				int nz = z + d.getStepZ();
				long nk = BlockPos.asLong(nx, y, nz);
				if (Math.abs(nx - ici.getX()) <= c.tailleChampMax && Math.abs(nz - ici.getZ()) <= c.tailleChampMax
						&& !vus.contains(nk) && estChamp(nx, y, nz, true)) {
					vus.add(nk);
					file.add(nk);
				}
			}
		}
		champX0 = x0;
		champZ0 = z0;
		champX1 = x1;
		champZ1 = z1;
		return new int[] {x0, z0, x1, z1, n};
	}

	/**
	 * Une case du champ, les pieds à la hauteur {@code y} (à un bloc près) : une plante connue, ou un sol
	 * cultivable nu (terre labourée, sable des âmes) ; avec {@code eau}, aussi une rigole d'eau bordée de
	 * terre labourée (pas un lac).
	 */
	private boolean estChamp(int x, int y, int z, boolean eau) {
		for (int dy = -1; dy <= 1; dy++) {
			BlockPos pos = new BlockPos(x, y + dy, z);
			BlockState s = monde.getBlockState(pos);
			if (Cultures.famille(s) != null) {
				return true;
			}
			BlockState sol = monde.getBlockState(pos.below());
			if (s.isAir() && (sol.getBlock() instanceof FarmlandBlock || sol.getBlock() == Blocks.SOUL_SAND)) {
				return true;
			}
			if (eau && sol.getFluidState().isSource() && s.isAir()) {
				int voisins = 0;
				for (Direction d : Direction.Plane.HORIZONTAL) {
					if (monde.getBlockState(pos.below().relative(d)).getBlock() instanceof FarmlandBlock) {
						voisins++;
					}
				}
				if (voisins >= 2) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Ligne droite : dans la direction du regard (arrondie au point cardinal), jusqu'où va le champ devant
	 * soi (une rigole d'un ou deux blocs ne l'arrête pas). La zone devient la bande de cette ligne.
	 */
	private boolean tracerLigne(LocalPlayer p, MoissonConfig c) {
		ligneSens = Direction.fromYRot(p.getYRot());
		ligneCote = null;
		rangeeCote = null;
		rangeeActive = false;
		rangeePlante = null;
		rangeePlantePrecedente = null;
		rangeePleine = false;
		lignes = 0;
		BlockPos ici = pieds(p);
		ligneY = ici.getY();
		BlockPos fin = boutDeLigne(ici, ligneSens, c);
		if (fin == null) {
			return false;
		}
		poserLigne(ici, fin, c, false);
		if (c.rangee) {
			commencerRangee(ici, fin, ligneSens);
		}
		return true;
	}

	/** Ligne droite : le sens de marche de la ligne en cours, le côté où l'on se décale, et combien on en a fait. */
	private Direction ligneSens;
	private Direction ligneCote;
	private int lignes;
	private int ligneY;

	/** Jusqu'où va le champ devant {@code depart} dans le sens {@code d} (une rigole d'un ou deux blocs ne l'arrête pas). */
	private BlockPos boutDeLigne(BlockPos depart, Direction d, MoissonConfig c) {
		int y = depart.getY();
		int dernier = 0;
		int trou = 0;
		for (int k = 1; k <= c.tailleChampMax; k++) {
			if (estChamp(depart.getX() + d.getStepX() * k, y, depart.getZ() + d.getStepZ() * k, true)) {
				dernier = k;
				trou = 0;
			} else if (++trou > 2) {
				break;
			}
		}
		return dernier == 0 ? null : depart.relative(d, dernier);
	}

	/**
	 * La ligne de {@code debut} à {@code fin} devient le passage ; la zone s'étend à sa bande. {@code allerAuDebut} :
	 * on n'y est pas encore (on s'y rend d'abord, sans travailler en route).
	 */
	private void poserLigne(BlockPos debut, BlockPos fin, MoissonConfig c, boolean allerAuDebut) {
		passage = new ArrayList<>(List.of(new fr.piwi.moisson.logique.Sillons.Point(debut.getX() + 0.5, debut.getZ() + 0.5),
				new fr.piwi.moisson.logique.Sillons.Point(fin.getX() + 0.5, fin.getZ() + 0.5)));
		iPassage = allerAuDebut ? 0 : 1;
		attenteFinDeLigne = 0;
		lignes++;
		// Une rangée à la fois (comme à la main) : la zone n'est que la rangée.
		int large = c.rangee ? 0 : c.ecartCouloirs / 2 + 1;
		boolean leLongDeX = ligneSens.getStepX() != 0;
		int x0 = Math.min(debut.getX(), fin.getX()) - (leLongDeX ? 1 : large);
		int x1 = Math.max(debut.getX(), fin.getX()) + (leLongDeX ? 1 : large);
		int z0 = Math.min(debut.getZ(), fin.getZ()) - (leLongDeX ? large : 1);
		int z1 = Math.max(debut.getZ(), fin.getZ()) + (leLongDeX ? large : 1);
		if (lignes == 1) {
			minX = x0;
			maxX = x1;
			minZ = z0;
			maxZ = z1;
		} else {
			minX = Math.min(minX, x0);
			maxX = Math.max(maxX, x1);
			minZ = Math.min(minZ, z0);
			maxZ = Math.max(maxZ, z1);
		}
		MoissonClient.LOGGER.info("(moisson) Ligne {} vers {} : de {} à {}", lignes, ligneSens, debut.toShortString(), fin.toShortString());
	}

	/**
	 * Au bout d'une ligne : la suivante, décalée d'un couloir du côté où le champ continue, dans l'autre sens
	 * (aller, retour à côté, aller…). Faux s'il n'y a plus de champ à côté.
	 */
	/** Ticks passés au bout de la dernière ligne à attendre de finir ce qui reste à portée. */
	private int attenteFinDeLigne;
	private static final int FIN_DE_LIGNE_MAX = 200;

	private boolean ligneSuivante(MoissonConfig c) {
		fr.piwi.moisson.logique.Sillons.Point p = passage.get(passage.size() - 1);
		BlockPos fin = BlockPos.containing(p.x(), ligneY, p.z());
		int ecart = c.ecartCouloirs;
		if (ligneCote == null) {
			// La première fois : le côté où il y a le plus de champ.
			Direction droite = ligneSens.getClockWise();
			int aDroite = 0;
			int aGauche = 0;
			for (int k = 1; k <= ecart; k++) {
				aDroite += estChamp(fin.getX() + droite.getStepX() * k, fin.getY(), fin.getZ() + droite.getStepZ() * k, false) ? 1 : 0;
				aGauche += estChamp(fin.getX() - droite.getStepX() * k, fin.getY(), fin.getZ() - droite.getStepZ() * k, false) ? 1 : 0;
			}
			if (aDroite == 0 && aGauche == 0) {
				return false;
			}
			ligneCote = aDroite >= aGauche ? droite : droite.getOpposite();
		}
		// Le début de la ligne suivante : un couloir plus loin ; au bord du champ, un peu moins.
		BlockPos debut = null;
		for (int k = ecart; k >= Math.max(2, ecart / 2 + 1) && debut == null; k--) {
			BlockPos essai = fin.relative(ligneCote, k);
			if (estChamp(essai.getX(), essai.getY(), essai.getZ(), false)) {
				debut = essai;
			}
		}
		if (debut == null) {
			return false;
		}
		Direction retour = ligneSens.getOpposite();
		BlockPos bout = boutDeLigne(debut, retour, c);
		if (bout == null) {
			return false;
		}
		ligneSens = retour;
		poserLigne(debut, bout, c, true);
		return true;
	}

	// ------------------------------------------------------------------ rangée (comme à la main)

	/** Aller : on casse ; retour sur la même rangée : on resème (et on casse ce qui aurait échappé). */
	private enum PhaseRangee { CASSE, SEME }

	private boolean rangeeActive;
	private PhaseRangee phaseRangee = PhaseRangee.CASSE;
	private BlockPos rangeeDebut;
	private BlockPos rangeeFin;
	/** Le sens de l'aller (le même pour toutes les rangées : on repart toujours du même bord). */
	private Direction rangeeSens;
	/** De quel côté sont les rangées suivantes (choisi au bout de la première). */
	private Direction rangeeCote;
	private Tache cibleRangee;
	private Vec3 pointRangee;
	private boolean rangeeMarche;
	private double rangeeAvance;
	private int rangeeSansAvance;
	private float rangeeTangage;
	private float rangeeDecalage;
	private long rangeeRegardA;
	/** La plante de la rangée (la dernière mûre cassée) : pour semer aussi les cases vides qu'on n'a pas cassées. */
	private BlockState rangeePlante;
	/** La rangée a été prolongée derrière le départ (des cases à faire de l'autre côté) : une seule fois. */
	private boolean rangeeProlongee;
	/** Inventaire plein pendant l'aller : on a fait demi-tour pour resemer ; au bout, on s'arrête. */
	private boolean rangeePleine;
	/** La case ratée visée exprès, et depuis quand : au bout de 1,5 s on la laisse et on continue. */
	private long rangeeRateeCle = Long.MIN_VALUE;
	private long rangeeRateeDepuis;

	private void commencerRangee(BlockPos debut, BlockPos fin, Direction sens) {
		rangeeActive = true;
		phaseRangee = PhaseRangee.CASSE;
		rangeeDebut = debut;
		rangeeFin = fin;
		rangeeSens = sens;
		cibleRangee = null;
		pointRangee = null;
		rangeeAvance = -Double.MAX_VALUE;
		rangeeSansAvance = 0;
		rangeeRegardA = 0;
		rangeeProlongee = false;
		rangeeRateeCle = Long.MIN_VALUE;
		rangeePlantePrecedente = rangeePlante == null ? rangeePlantePrecedente : rangeePlante;
		rangeePlante = null;
		rangeeDetoursRates = 0;
	}

	/** La plante de la rangée d'avant : seulement si rien, sur la rangée ni à côté, ne dit quoi semer. */
	private BlockState rangeePlantePrecedente;
	/** Des obstacles qu'on n'a pas réussi à contourner dans cette rangée. */
	private int rangeeDetoursRates;
	/** Shulkers remplies quand l'inventaire s'est trouvé plein dans cette rangée. */
	private int rangeeShulkers;

	private void passerEn(PhaseRangee phase) {
		phaseRangee = phase;
		cibleRangee = null;
		pointRangee = null;
		rangeeAvance = -Double.MAX_VALUE;
		rangeeSansAvance = 0;
		rangeeRegardA = 0;
		// Une case ratée à l'aller a droit à ses 1,5 s au retour.
		rangeeRateeCle = Long.MIN_VALUE;
	}

	/** Cette case de la rangée, à {@code k} pas devant le joueur. */
	private BlockPos caseRangee(BlockPos ici, Direction sens, int k) {
		return rangeeSens.getStepX() != 0
				? new BlockPos(ici.getX() + sens.getStepX() * k, ligneY, rangeeDebut.getZ())
				: new BlockPos(rangeeDebut.getX(), ligneY, ici.getZ() + sens.getStepZ() * k);
	}

	/**
	 * Une rigole en travers, un muret, un buisson… juste devant sur la rangée : on en fait le tour jusqu'à la
	 * première case praticable derrière. Sans passage, la rangée s'arrête là (on resème ce qu'on a cassé,
	 * puis on passe à la suivante). Vrai si la rangée a la main ce tick, faux si un détour commence.
	 */
	private boolean contourner(Minecraft mc, LocalPlayer p, Direction sens, BlockPos but) {
		Terrain terrain = new Terrain();
		BlockPos ici = pieds(p);
		int reste = Math.abs(but.getX() - ici.getX()) * Math.abs(sens.getStepX()) + Math.abs(but.getZ() - ici.getZ()) * Math.abs(sens.getStepZ());
		boolean obstacle = false;
		for (int k = 1; k <= reste && rangeeDetoursRates < 2; k++) {
			BlockPos q = caseRangee(ici, sens, k);
			if (!terrain.debout(q.getX(), q.getY(), q.getZ())) {
				obstacle = true;
			} else if (obstacle) {
				BlockPos plusLoin = caseRangee(ici, sens, k + 1);
				if (k < reste && terrain.blesse(monde.getBlockState(caseRangee(ici, sens, k - 1)))
						&& terrain.debout(plusLoin.getX(), plusLoin.getY(), plusLoin.getZ())) {
					// Pas sur la case collée au buisson, on s'y piquerait en arrivant ; elle se fera au retour.
					q = plusLoin;
				}
				if (aller(p, q, Trajet.DETOUR)) {
					rangeeDetoursRates++;
					rangeeAvance = -Double.MAX_VALUE;
					rangeeSansAvance = 0;
					if (trace) {
						MoissonClient.LOGGER.info("(moisson) rangée : obstacle contourné jusqu'à {}", q.toShortString());
					}
					return false;
				}
				break;
			}
		}
		MoissonClient.LOGGER.info("(moisson) rangée : pas de passage après {}, on n'ira pas plus loin", ici.toShortString());
		lacher(mc);
		rangeeDetoursRates = 0;
		if (phaseRangee == PhaseRangee.CASSE) {
			rangeeFin = caseRangee(ici, sens, 0);
			passerEn(PhaseRangee.SEME);
		} else {
			rangeeDebut = caseRangee(ici, sens, 0);
			rangeeProlongee = true;
		}
		return true;
	}

	/**
	 * Au retour, les cases vides de la rangée (terre labourée nue) qu'on n'a pas cassées soi-même (un arrêt
	 * précédent, un autre joueur) : semées comme les autres, avec la plante de la rangée.
	 */
	private void semisOrphelins(LocalPlayer p, Direction sens) {
		MoissonConfig c = MoissonClient.config();
		if (!c.replanter || !c.semis) {
			return;
		}
		BlockState plante = rangeePlante;
		if (plante == null) {
			// Pas encore de plante cassée dans cette rangée : une autre de la rangée, sinon celle d'à côté.
			BlockPos ici = pieds(p);
			for (int l : new int[] {0, -1, 1}) {
				for (int k = 0; k <= (l == 0 ? 24 : 3) && plante == null; k++) {
					for (int cote = -1; cote <= 1 && plante == null; cote += 2) {
						BlockPos q = ici.relative(sens, k * cote).relative(sens.getClockWise(), l);
						BlockState b = monde.getBlockState(q);
						if (Cultures.famille(b) == Cultures.Famille.SEMIS && (l != 0 || surLaRangee(q.getX(), q.getZ()))) {
							plante = b;
						}
					}
				}
			}
			if (plante == null) {
				plante = rangeePlantePrecedente;
			}
			if (plante == null) {
				return;
			}
		}
		BlockState jeune = Cultures.jeunePlante(plante);
		Item graine = Cultures.graine(plante);
		BlockPos ici = pieds(p);
		for (int k = -1; k <= 4; k++) {
			BlockPos q = new BlockPos(ici.getX(), ligneY, ici.getZ()).relative(sens, k);
			if (!surLaRangee(q.getX(), q.getZ()) || aSemer.containsKey(q.asLong()) || !monde.getBlockState(q).isAir()
					|| !Cultures.solOk(monde, q, jeune)) {
				continue;
			}
			Semis semis = new Semis(q.immutable(), jeune, graine);
			aSemer.put(q.asLong(), semis);
			taches.add(tacheSemis(semis));
		}
	}

	/**
	 * Revenu au départ de la rangée : si elle continue derrière (le départ était au milieu du champ) avec
	 * des cases à faire (plantes mûres, terre nue), on la finit avant de changer de rangée.
	 */
	private boolean prolongerRangee(MoissonConfig c) {
		if (rangeeProlongee) {
			return false;
		}
		rangeeProlongee = true;
		Direction retour = rangeeSens.getOpposite();
		BlockPos bout = boutDeLigne(rangeeDebut, retour, c);
		if (bout == null) {
			return false;
		}
		boolean aFaire = false;
		BlockPos q = rangeeDebut;
		while (!q.equals(bout) && !aFaire) {
			q = q.relative(retour);
			BlockState b = monde.getBlockState(q);
			Cultures.Famille f = Cultures.famille(b);
			aFaire = (f != null && Cultures.mure(monde, q, b, f))
					|| (b.isAir() && monde.getBlockState(q.below()).getBlock() instanceof FarmlandBlock);
		}
		if (!aFaire) {
			return false;
		}
		MoissonClient.LOGGER.info("(moisson) rangée prolongée derrière le départ : jusqu'à {}", bout.toShortString());
		rangeeDebut = bout;
		minX = Math.min(minX, bout.getX());
		maxX = Math.max(maxX, bout.getX());
		minZ = Math.min(minZ, bout.getZ());
		maxZ = Math.max(maxZ, bout.getZ());
		rangeeAvance = -Double.MAX_VALUE;
		rangeeSansAvance = 0;
		return true;
	}

	/** Ce bloc est-il sur la rangée en cours (entre ses deux bouts) ? */
	private boolean surLaRangee(int x, int z) {
		if (rangeeSens.getStepX() != 0) {
			return z == rangeeDebut.getZ() && x >= Math.min(rangeeDebut.getX(), rangeeFin.getX()) && x <= Math.max(rangeeDebut.getX(), rangeeFin.getX());
		}
		return x == rangeeDebut.getX() && z >= Math.min(rangeeDebut.getZ(), rangeeFin.getZ()) && z <= Math.max(rangeeDebut.getZ(), rangeeFin.getZ());
	}

	/**
	 * Un tick de rangée, comme on le fait à la main : on marche d'un pas régulier le long de la rangée, le
	 * regard sur la prochaine case à faire, et on clique à un rythme régulier sur ce que le viseur touche.
	 * À l'aller on casse (houe en main), au retour on resème (graines dans l'autre main) un peu plus vite,
	 * en trottant. Au bout, on fait demi-tour sans s'arrêter ; revenu au départ, on passe à la rangée
	 * voisine d'un pas de côté. Faux : la marche normale reprend (fini, ou bloqué).
	 */
	private boolean rangee(Minecraft mc, LocalPlayer p, MoissonConfig c) {
		boolean casser = phaseRangee == PhaseRangee.CASSE;
		Direction sens = casser ? rangeeSens : rangeeSens.getOpposite();
		BlockPos but = casser ? rangeeFin : rangeeDebut;
		double ux = sens.getStepX();
		double uz = sens.getStepZ();
		double axeX = rangeeDebut.getX() + 0.5;
		double axeZ = rangeeDebut.getZ() + 0.5;
		double reste = (but.getX() + 0.5 - p.getX()) * ux + (but.getZ() + 0.5 - p.getZ()) * uz;

		if (!casser) {
			semisOrphelins(p, sens);
		}
		// La prochaine case à faire devant soi sur la rangée (à l'aller : une plante mûre ; au retour : une
		// case à resemer, ou une plante mûre oubliée).
		Tache prochaine = null;
		double avanceProchaine = Double.MAX_VALUE;
		for (Tache t : taches) {
			boolean utile = t.genre() == Tache.Genre.RECOLTER || (!casser && t.genre() == Tache.Genre.REPLANTER);
			if (!utile || !surLaRangee(t.bx(), t.bz()) || ignoree(t) || !faisable(p, t)) {
				continue;
			}
			double av = (t.x() + 0.5 - p.getX()) * ux + (t.z() + 0.5 - p.getZ()) * uz;
			// Au retour, les cases du demi-tour (jusqu'à 2,6 blocs derrière soi en se retournant, la dernière
			// cassée avant un inventaire plein) comptent encore : on les sème avant de repartir.
			if (av > (casser ? -0.4 : -2.6) && av < avanceProchaine) {
				avanceProchaine = av;
				prochaine = t;
			}
		}

		// Au bout de la rangée : demi-tour (retour) ou rangée suivante.
		if (reste <= 0.6 && (prochaine == null || avanceProchaine > reste + 0.6)) {
			if (casser) {
				passerEn(PhaseRangee.SEME);
				return true;
			}
			// Sac plein : on s'en occupe avant d'aller récolter derrière le départ.
			if (!rangeePleine && prolongerRangee(c)) {
				return true;
			}
			if (rangeePleine) {
				// Tout ce qu'on a cassé est resemé : l'inventaire est plein, on s'arrête là (après les
				// confirmations du serveur, pour que le bilan soit juste).
				if (aSemer.values().stream().anyMatch(semis -> semis.verifierA > 0)) {
					lacher(mc);
					return true;
				}
				if (p.getInventory().getFreeSlot() < 0) {
					// Une shulker, là ou au bord du champ ; sinon c'est fini.
					rangeeShulkers = shulkersRemplis;
					if (ranger(mc, p, c, true)) {
						return true;
					}
					rangeePleine = false;
					arreter(mc, Raison.INVENTAIRE);
					return true;
				}
				rangeePleine = false;
				if (shulkersRemplis > rangeeShulkers) {
					// Sac vidé dans la shulker : la même rangée, pour ce qui restait à récolter plus loin.
					passerEn(PhaseRangee.CASSE);
					return true;
				}
			}
			if (c.ligneRetour && rangeeSuivante(c)) {
				return true;
			}
			// Fini : la marche normale ramasse et finit ce qui reste, puis s'arrête (LIGNE). Les cases laissées
			// de côté en passant ont droit à un dernier essai (pas celles que le serveur a refusées).
			ignorees.values().removeIf(t -> t <= tick + IGNORE_TICKS);
			majTaches(p);
			rangeeActive = false;
			iPassage = passage == null ? 0 : passage.size();
			lacher(mc);
			return false;
		}

		// Le regard : sur la prochaine case (un point visible, gardé tant qu'elle reste la prochaine) ; sinon
		// le long de la rangée, plus ou moins bas, et ça change de temps en temps.
		// Comme à la main, le regard reste fixe un peu devant soi : c'est la marche qui amène chaque case sous
		// le viseur. Seule une case ratée (déjà trop près pour passer sous le viseur) est visée exprès.
		boolean ratee = prochaine != null && avanceProchaine < 1.1;
		if (ratee) {
			if (prochaine.cle() != rangeeRateeCle) {
				rangeeRateeCle = prochaine.cle();
				rangeeRateeDepuis = tick;
			} else if (tick - rangeeRateeDepuis > 30) {
				// Pas moyen de la faire d'ici (masquée, refusée) : on la laisse et on continue.
				if (trace) {
					MoissonClient.LOGGER.info("(moisson) rangée : {} laissée après 1,5 s", prochaine);
				}
				ignorees.put(cleIgnore(prochaine), tick + IGNORE_TICKS);
				rangeeRateeCle = Long.MIN_VALUE;
				ratee = false;
				prochaine = null;
			}
		} else {
			rangeeRateeCle = Long.MIN_VALUE;
		}
		if (!ratee) {
			// Plus rien à faire avant : un obstacle juste devant se contourne.
			BlockPos devant = caseRangee(pieds(p), sens, 1);
			if (reste > 0.6 && !new Terrain().debout(devant.getX(), devant.getY(), devant.getZ())) {
				lacher(mc);
				return contourner(mc, p, sens, but);
			}
		}
		if (!ratee) {
			cibleRangee = null;
			pointRangee = null;
		} else if (cibleRangee == null || prochaine.cle() != cibleRangee.cle() || prochaine.genre() != cibleRangee.genre()) {
			cibleRangee = prochaine;
			pointRangee = pointVisible(p, prochaine);
			tete.nouveauGeste(true);
		}
		if (tick >= rangeeRegardA) {
			// À l'aller le rayon passe dans les plantes 1 à 2 blocs devant ; au retour il touche la terre 1,3 à
			// 1,8 bloc devant.
			rangeeTangage = casser ? 34f + random.nextFloat() * 8f : 42f + random.nextFloat() * 8f;
			rangeeDecalage = (random.nextFloat() - 0.5f) * 4f;
			rangeeRegardA = tick + 40 + random.nextInt(60);
		}
		float cibleLacet;
		float cibleTangage;
		if (pointRangee != null) {
			float[] ang = angles(p, pointRangee);
			cibleLacet = ang[0];
			cibleTangage = ang[1];
		} else {
			// Le long de l'axe de la rangée, 2 blocs devant (corrige un petit écart de côté).
			double le = (p.getX() - axeX) * ux + (p.getZ() - axeZ) * uz;
			double vx = axeX + ux * (le + 2.0) - p.getX();
			double vz = axeZ + uz * (le + 2.0) - p.getZ();
			cibleLacet = Regard.lacet(vx, vz) + rangeeDecalage;
			cibleTangage = rangeeTangage;
		}
		float[] r = tete.pas(p.getYRot(), p.getXRot(), cibleLacet, cibleTangage, Math.min(VITESSE_BALAYAGE, c.vitesseRegard));
		tourner(p, r[0], r[1]);
		vivantAncre = false;
		etat = casser ? "récolte" : "sème";

		// Le clic, à un rythme régulier (un peu plus vif pour semer), sur ce que le viseur touche.
		if (tick >= prochainCoup) {
			BlockHitResult hit = rayon(p);
			if (hit != null && gesteRangee(mc, p, c, hit, casser)) {
				prochainCoup = tick + (casser ? delaiRangee(c, 2) : delaiRangee(c, 3));
			}
		}

		// La marche : d'un pas régulier ; on ne s'arrête que pour une case ratée.
		rangeeMarche = !ratee;
		double le = (p.getX() - axeX) * ux + (p.getZ() - axeZ) * uz;
		if (le > rangeeAvance + 0.05) {
			rangeeAvance = le;
			rangeeSansAvance = 0;
		} else if (++rangeeSansAvance > 100) {
			// Bloqué (un mob, un bord qu'on ne franchit pas, une case qu'on n'arrive pas à faire).
			if (trace) {
				MoissonClient.LOGGER.info("(moisson) rangée : plus d'avance");
			}
			if (prochaine != null) {
				ignorees.put(cleIgnore(prochaine), tick + IGNORE_TICKS);
			}
			rangeeSansAvance = 0;
			return contourner(mc, p, sens, but);
		}
		// Vers un point de l'axe un peu devant soi : on reste sur la rangée, quelle que soit la direction du
		// regard (au demi-tour, on recule puis on se retourne sans s'arrêter).
		double devantX = (rangeeSens.getStepX() != 0 ? p.getX() : axeX) + ux * 1.5;
		double devantZ = (rangeeSens.getStepZ() != 0 ? p.getZ() : axeZ) + uz * 1.5;
		double dx = devantX - p.getX();
		double dz = devantZ - p.getZ();
		double rel = Math.toRadians(Regard.ecart(p.getYRot(), Regard.lacet(dx, dz)));
		double av = Math.cos(rel);
		double cote = Math.sin(rel);
		// L'élan porte d'un demi-bloc : jamais vers un buisson ou un cactus tout proche, et on ne trotte que si
		// les trois cases suivantes sont praticables.
		boolean marcher = rangeeMarche && reste > 0.3 && !piqueDevant(p, ux, uz);
		boolean degage = true;
		Terrain sol = new Terrain();
		for (int k = 1; k <= 3 && degage; k++) {
			BlockPos q = caseRangee(pieds(p), sens, k);
			degage = sol.debout(q.getX(), q.getY(), q.getZ()) || k > reste;
		}
		Touches.mettre(mc.options.keyUp, marcher && av > 0.38);
		Touches.mettre(mc.options.keyDown, marcher && av < -0.38);
		Touches.mettre(mc.options.keyRight, marcher && cote > 0.38);
		Touches.mettre(mc.options.keyLeft, marcher && cote < -0.38);
		// Au retour, un petit trot quand rien n'est raté (la resème suit) ; jamais à l'aller.
		Touches.mettre(mc.options.keySprint, !casser && marcher && degage && av > 0.9);
		Touches.mettre(mc.options.keyShift, presDuBord(p));
		Touches.mettre(mc.options.keyJump, false);
		marche = true;
		return true;
	}

	/** Ce que le viseur touche, sur la rangée : une plante mûre (cassée), ou au retour une case vide (resemée). */
	private boolean gesteRangee(Minecraft mc, LocalPlayer p, MoissonConfig c, BlockHitResult hit, boolean casser) {
		BlockPos pos = hit.getBlockPos();
		if (!p.isWithinBlockInteractionRange(pos, 0.0)) {
			return false;
		}
		BlockState s = monde.getBlockState(pos);
		Cultures.Famille f = Cultures.famille(s);
		Tache ici = Tache.bloc(Tache.Genre.RECOLTER, pos.getX(), pos.getY(), pos.getZ());
		if (surLaRangee(pos.getX(), pos.getZ()) && f != null && f != Cultures.Famille.BAIES && Cultures.activee(f, c)
				&& Cultures.mure(monde, pos, s, f) && !ignoree(ici)) {
			// Le serveur vient peut-être de remettre cette plante (récolte refusée) : on le compte avant de recasser.
			if (refusee(pos) || changerOutil(p, s, f, c)) {
				return false;
			}
			taches.removeIf(t -> t.genre() == Tache.Genre.RECOLTER && t.cle() == ici.cle());
			if (f == Cultures.Famille.SEMIS) {
				rangeePlante = s;
			}
			commencerCasse(mc, p, pos, hit.getDirection());
			return true;
		}
		if (!casser && hit.getDirection() == Direction.UP) {
			BlockPos case_ = pos.above();
			Semis semis = aSemer.get(case_.asLong());
			if (semis != null && surLaRangee(case_.getX(), case_.getZ()) && semis.verifierA == 0 && monde.getBlockState(case_).isAir()
					&& Cultures.support(case_, semis.jeune).equals(pos) && Cultures.solOk(monde, case_, semis.jeune)) {
				InteractionHand main = prendre(mc, p, semis.graine);
				if (main == null) {
					return false;
				}
				taches.removeIf(t -> t.genre() == Tache.Genre.REPLANTER && t.cle() == Tache.cleBloc(case_.getX(), case_.getY(), case_.getZ()));
				semer(mc, p, case_, main, hit);
				return true;
			}
		}
		return false;
	}

	/**
	 * Revenu au départ d'une rangée : la voisine (à 1, 2 ou 3 blocs, une rigole entre deux ne compte pas),
	 * du côté où le champ continue. On y passe d'un pas de côté en se retournant, sans s'arrêter.
	 */
	private boolean rangeeSuivante(MoissonConfig c) {
		if (rangeeCote == null) {
			// Le côté où le champ continue, regardé au milieu de la rangée (le départ peut être avant le champ).
			Direction droite = rangeeSens.getClockWise();
			BlockPos milieu = new BlockPos((rangeeDebut.getX() + rangeeFin.getX()) / 2, ligneY, (rangeeDebut.getZ() + rangeeFin.getZ()) / 2);
			int aDroite = 0;
			int aGauche = 0;
			for (int k = 1; k <= 3; k++) {
				aDroite += estChamp(milieu.getX() + droite.getStepX() * k, ligneY, milieu.getZ() + droite.getStepZ() * k, false) ? 1 : 0;
				aGauche += estChamp(milieu.getX() - droite.getStepX() * k, ligneY, milieu.getZ() - droite.getStepZ() * k, false) ? 1 : 0;
			}
			if (aDroite == 0 && aGauche == 0) {
				return false;
			}
			rangeeCote = aDroite >= aGauche ? droite : droite.getOpposite();
		}
		for (int k = 1; k <= 3; k++) {
			BlockPos debut = rangeeDebut.relative(rangeeCote, k);
			// Le départ peut être juste avant le champ (on a commencé au bord) : la rangée y commence à 2 blocs près.
			boolean champ = false;
			for (int j = 0; j <= 2 && !champ; j++) {
				BlockPos essai = debut.relative(rangeeSens, j);
				champ = estChamp(essai.getX(), ligneY, essai.getZ(), false);
			}
			if (!champ) {
				continue;
			}
			BlockPos fin = boutDeLigne(debut, rangeeSens, MoissonClient.config());
			if (fin == null) {
				continue;
			}
			poserLigne(debut, fin, c, false);
			commencerRangee(debut, fin, rangeeSens);
			return true;
		}
		return false;
	}

	/** Une passe complète du champ, en commençant par le coin le plus proche. */
	private void nouvellePasse(LocalPlayer p, MoissonConfig c) {
		passage = new ArrayList<>(fr.piwi.moisson.logique.Sillons.parcours(champX0, champZ0, champX1, champZ1, c.ecartCouloirs, p.getX(), p.getZ()));
		eviterLesRigoles(pieds(p).getY());
		iPassage = 0;
	}

	/**
	 * Un couloir qui passe sur une rigole d'eau (ou un autre obstacle) est décalé d'un bloc vers la rangée
	 * voisine la plus praticable : on ne longe pas l'eau à moitié au-dessus (on y tomberait en fin de
	 * couloir, et en ressortant d'un saut on écraserait la terre labourée).
	 */
	private boolean traceEau;
	private boolean traceSaut;

	private void eviterLesRigoles(int y) {
		Terrain terrain = new Terrain();
		for (int i = 0; i + 1 < passage.size(); i += 2) {
			fr.piwi.moisson.logique.Sillons.Point a = passage.get(i);
			fr.piwi.moisson.logique.Sillons.Point b = passage.get(i + 1);
			boolean leLongDeX = Math.abs(a.z() - b.z()) < 1e-6;
			int meilleur = 0;
			int moinsDObstacles = Integer.MAX_VALUE;
			for (int d : new int[] {0, -1, 1}) {
				int obstacles = 0;
				int de = (int) Math.floor(leLongDeX ? Math.min(a.x(), b.x()) : Math.min(a.z(), b.z()));
				int a2 = (int) Math.floor(leLongDeX ? Math.max(a.x(), b.x()) : Math.max(a.z(), b.z()));
				int travers = (int) Math.floor(leLongDeX ? a.z() : a.x()) + d;
				for (int k = de; k <= a2; k++) {
					if (!(leLongDeX ? terrain.debout(k, y, travers) : terrain.debout(travers, y, k))) {
						obstacles++;
					}
				}
				if (obstacles < moinsDObstacles) {
					moinsDObstacles = obstacles;
					meilleur = d;
				}
			}
			if (meilleur != 0) {
				double dx = leLongDeX ? 0 : meilleur;
				double dz = leLongDeX ? meilleur : 0;
				passage.set(i, new fr.piwi.moisson.logique.Sillons.Point(a.x() + dx, a.z() + dz));
				passage.set(i + 1, new fr.piwi.moisson.logique.Sillons.Point(b.x() + dx, b.z() + dz));
			}
		}
	}

	/**
	 * Allers-retours : d'abord ce qui est tombé tout près (on le ramasse en passant), sinon le prochain point
	 * du couloir. Faux quand la passe est finie (la marche normale reprend pour ce qui resterait), ou hors
	 * de ce mode.
	 */
	private boolean planifierLigne(LocalPlayer p, MoissonConfig c) {
		if (passage == null) {
			return false;
		}
		BlockPos ici = pieds(p);
		Chemin.Case depart = new Chemin.Case(ici.getX(), ici.getY(), ici.getZ());
		Terrain terrain = new Terrain();
		// Ce qui est tombé à moins de 3 blocs : on fait le détour — dans un couloir ou après la passe, pas en
		// route vers un couloir (on courrait d'objet en objet sans jamais commencer).
		List<Tache> proches = new ArrayList<>();
		boolean enRouteVersCouloir = iPassage < passage.size() && iPassage % 2 == 0;
		for (Tache t : taches) {
			if (!enRouteVersCouloir && t.genre() == Tache.Genre.RAMASSER && Math.hypot(t.x() - p.getX(), t.z() - p.getZ()) <= 3.0) {
				proches.add(t);
			}
		}
		if (!proches.isEmpty()) {
			List<Chemin.Case> vers = Chemin.trouver(terrain, depart, cas -> {
				for (Tache t : proches) {
					if (Planificateur.atteint(cas, t, 0)) {
						return true;
					}
				}
				return false;
			}, 2000);
			if (vers != null && !vers.isEmpty()) {
				suivre(Chemin.lisser(terrain, depart, vers));
				return true;
			}
			if (vers != null) {
				// Déjà à côté : les derniers pas droit dessus.
				Tache plusProche = proches.getFirst();
				for (Tache t : proches) {
					if (p.distanceToSqr(t.x(), t.y(), t.z()) < p.distanceToSqr(plusProche.x(), plusProche.y(), plusProche.z())) {
						plusProche = t;
					}
				}
				approche = plusProche;
				ticksApproche = 0;
				return true;
			}
		}
		// Passe finie : quand le champ a repoussé, on en refait une (pas en ligne droite : c'est fini).
		if (iPassage >= passage.size() && ligneDroite) {
			return false;
		}
		if (iPassage >= passage.size()) {
			int mures = 0;
			for (Tache t : taches) {
				if (t.genre() == Tache.Genre.RECOLTER || t.genre() == Tache.Genre.CUEILLIR) {
					mures++;
				}
			}
			if (mures >= Math.max(8, champCases / 30)) {
				nouvellePasse(p, c);
				MoissonClient.LOGGER.info("(moisson) Le champ a repoussé ({} plantes mûres) : nouvelle passe", mures);
			} else {
				return false;
			}
		}
		while (iPassage < passage.size()) {
			fr.piwi.moisson.logique.Sillons.Point but = passage.get(iPassage);
			// Le début d'un couloir est atteint d'un peu plus loin : on commence à travailler en y entrant.
			double atteint = iPassage % 2 == 0 ? 2.5 : 1.2;
			if (Math.hypot(but.x() - p.getX(), but.z() - p.getZ()) <= atteint) {
				iPassage++;
				continue;
			}
			// Trop loin pour être chargé chez le client : on avance d'abord jusqu'où le terrain est connu.
			double bx = but.x();
			double bz = but.z();
			double loin = Math.hypot(bx - p.getX(), bz - p.getZ());
			for (double d = loin; d > 16 && !charge(bx, bz); d -= 8) {
				bx = p.getX() + (but.x() - p.getX()) * (d - 8) / loin;
				bz = p.getZ() + (but.z() - p.getZ()) * (d - 8) / loin;
			}
			// En chemin, l'eau ou un mur peuvent tomber pile sur l'étape : on s'en approche seulement.
			double rayonArrivee = bx == but.x() && bz == but.z() ? 1.2 : 3.0;
			List<Chemin.Case> vers = Chemin.trouverVers(terrain, depart, bx, bz, rayonArrivee, limiteChemin());
			if (vers != null && !vers.isEmpty()) {
				suivre(Chemin.lisser(terrain, depart, vers));
				return true;
			}
			// Point inaccessible (dans l'eau, derrière un mur) : le suivant.
			if (trace) {
				MoissonClient.LOGGER.info("(moisson) Point de passage inaccessible : {}", but);
			}
			iPassage++;
			// Une recherche ratée explore beaucoup de cases : une seule par tick, la suivante au prochain.
			rechercheRatee = true;
			return false;
		}
		return false;
	}

	/** Un chemin vers la tâche la plus proche (à pied), ou vers le point de départ ; faux s'il n'y a rien. */
	private boolean planifier(LocalPlayer p, MoissonConfig c) {
		List<Tache> cibles = new ArrayList<>();
		for (Tache t : taches) {
			if (t.genre() == Tache.Genre.RAMASSER || faisable(p, t)) {
				cibles.add(t);
			}
		}
		BlockPos ici = pieds(p);
		Chemin.Case depart = new Chemin.Case(ici.getX(), ici.getY(), ici.getZ());
		Terrain terrain = new Terrain();
		double portee = c.portee - 0.5;
		if (!cibles.isEmpty()) {
			Planificateur.Proches proches = new Planificateur.Proches(cibles);
			List<Chemin.Case> trouve = Chemin.trouver(terrain, depart,
					cas -> proches.atteint(cas, portee, (k, t) -> !masqueeDepuis(t, BlockPos.asLong(k.x(), k.y(), k.z()))), limiteChemin());
			if (trouve != null && !trouve.isEmpty()) {
				ticksSurPlace = 0;
				suivre(Chemin.lisser(terrain, depart, trouve));
				return true;
			}
			if (trouve == null) {
				// Rien d'atteignable à pied : on les laisse de côté un moment.
				for (Tache t : cibles) {
					ignorees.put(cleIgnore(t), tick + IGNORE_TICKS);
				}
				taches.removeAll(new java.util.HashSet<>(cibles));
				MoissonClient.LOGGER.info("(moisson) {} cibles hors d'atteinte à pied, ignorées 30 s : {}", cibles.size(), cibles);
			} else {
				// Déjà sur une case d'où l'on atteint quelque chose : un objet au sol, on va droit dessus.
				Tache objet = null;
				double meilleure = Double.MAX_VALUE;
				for (Tache t : cibles) {
					if (t.genre() == Tache.Genre.RAMASSER && Planificateur.atteint(depart, t, portee)) {
						double d = p.distanceToSqr(t.x(), t.y(), t.z());
						if (d < meilleure) {
							meilleure = d;
							objet = t;
						}
					}
				}
				if (objet == null) {
					// Arrivé, mais aucun geste possible d'ici (visée, côté) : au bout de 2 s, cette case est
					// écartée pour ces cibles, la marche en trouvera une autre.
					if (++ticksSurPlace > SUR_PLACE_MAX) {
						long ici2 = ici.asLong();
						for (Tache t : cibles) {
							if (t.genre().surUnBloc() && Planificateur.atteint(depart, t, portee)) {
								masquees.computeIfAbsent(cleIgnore(t), k -> new java.util.HashSet<>()).add(ici2);
							}
						}
						ticksSurPlace = 0;
						if (trace) {
							MoissonClient.LOGGER.info("(moisson) Rien de faisable depuis {} : on change de place", ici.toShortString());
						}
					}
					return false;
				}
				approche = objet;
				ticksApproche = 0;
				return true;
			}
		}
		// Retour près du départ (pas pile sur le même bloc à chaque fois), sauf si on y est déjà.
		if (c.retourAuDepart && ici.distManhattan(origine) > 2) {
			if (tick < retourBloqueJusqua) {
				return false;
			}
			if (retour == null) {
				retour = casePresDuDepart(terrain);
			}
			Chemin.Case but = new Chemin.Case(retour.getX(), retour.getY(), retour.getZ());
			List<Chemin.Case> vers = Chemin.trouverVers(terrain, depart, but.x() + 0.5, but.z() + 0.5, 0.1, limiteChemin());
			if (vers != null && !vers.isEmpty()) {
				suivre(Chemin.lisser(terrain, depart, vers));
				return true;
			}
			retour = null;
			retourBloqueJusqua = tick + RETOUR_BLOQUE;
		} else {
			retour = null;
		}
		return false;
	}

	/** Les derniers pas jusqu'à un objet au sol, accroupi (pas de chute dans l'eau d'à côté). */
	private void approcher(Minecraft mc, LocalPlayer p, MoissonConfig c) {
		Tache t = approche;
		net.minecraft.world.entity.Entity e = monde.getEntity((int) t.cle());
		if (e == null || !e.isAlive()) {
			// Ramassé (ou disparu) : on passe à la suite.
			approche = null;
			lacher(mc);
			return;
		}
		if (++ticksApproche > APPROCHE_MAX) {
			approche = null;
			lacher(mc);
			if (c.arretInventairePlein && p.getInventory().getFreeSlot() < 0) {
				arreter(mc, Raison.INVENTAIRE);
				return;
			}
			ignorees.put(cleIgnore(t), tick + IGNORE_TICKS);
			taches.remove(t);
			return;
		}
		etat = "marche";
		double dx = e.getX() - p.getX();
		double dz = e.getZ() - p.getZ();
		marche = true;
		Touches.mettre(mc.options.keyShift, true);
		if (dx * dx + dz * dz < 0.04) {
			Touches.mettre(mc.options.keyUp, false);
			return;
		}
		// Jamais à travers un buisson de baies ou un cactus pour un objet : on y renonce un moment.
		double d = Math.sqrt(dx * dx + dz * dz);
		if (piqueDevant(p, dx / d, dz / d)) {
			approche = null;
			lacher(mc);
			ignorees.put(cleIgnore(t), tick + IGNORE_TICKS);
			taches.remove(t);
			return;
		}
		float lacet = Regard.lacet(dx, dz);
		float[] r = tete.pas(p.getYRot(), p.getXRot(), lacet, tangageMarche, Math.min(20f, c.vitesseRegard));
		tourner(p, r[0], r[1]);
		Touches.mettre(mc.options.keyUp, Math.abs(Regard.ecart(p.getYRot(), lacet)) < 35f);
	}

	/** Une case où se poser près du point d'activation (à 1 bloc près, praticable). */
	private BlockPos casePresDuDepart(Terrain terrain) {
		List<BlockPos> possibles = new ArrayList<>();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (terrain.debout(origine.getX() + dx, origine.getY(), origine.getZ() + dz)) {
					possibles.add(origine.offset(dx, 0, dz));
				}
			}
		}
		return possibles.isEmpty() ? origine : possibles.get(random.nextInt(possibles.size()));
	}

	/** Le corps, avancé d'un demi-bloc dans cette direction, toucherait-il un bloc qui pique ? */
	private boolean piqueDevant(LocalPlayer p, double ux, double uz) {
		Terrain t = new Terrain();
		AABB corps = p.getBoundingBox().move(ux * 0.5, 0, uz * 0.5).inflate(0.05, 0, 0.05);
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(corps.minX, corps.minY, corps.minZ),
				BlockPos.containing(corps.maxX, corps.minY + 0.5, corps.maxZ))) {
			if (t.blesse(monde.getBlockState(pos))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Un trajet qu'on fait d'une traite, sans travailler en route : vers un endroit où poser la shulker, retour
	 * dans le champ ensuite, ou le tour d'un obstacle en travers de la rangée.
	 */
	private enum Trajet { AUCUN, RANGER, REVENIR, DETOUR }

	private Trajet trajet = Trajet.AUCUN;
	private BlockPos repriseApresRangement;
	private long rangementCherche;

	private boolean aller(LocalPlayer p, BlockPos vers, Trajet pourquoi) {
		BlockPos ici = pieds(p);
		Terrain terrain = new Terrain();
		Chemin.Case depart = new Chemin.Case(ici.getX(), ici.getY(), ici.getZ());
		List<Chemin.Case> chemins = Chemin.trouverVers(terrain, depart, vers.getX() + 0.5, vers.getZ() + 0.5, 0.1, limiteChemin());
		if (chemins == null || chemins.isEmpty()) {
			return false;
		}
		visee = null;
		approche = null;
		suivre(Chemin.lisser(terrain, depart, chemins));
		trajet = pourquoi;
		return true;
	}

	private void suivreTrajet(Minecraft mc, LocalPlayer p, MoissonConfig c) {
		if (chemin != null) {
			marcher(mc, p, c);
			return;
		}
		// Arrivé, ou chemin abandonné.
		Trajet fait = trajet;
		trajet = Trajet.AUCUN;
		lacher(mc);
		if (fait == Trajet.RANGER && !ranger(mc, p, c, false) && repriseApresRangement != null) {
			// Rien à poser ici finalement : on retourne où l'on était.
			aller(p, repriseApresRangement, Trajet.REVENIR);
			repriseApresRangement = null;
		}
	}

	/**
	 * Plus une case libre : la récolte va dans une shulker, ici ou (si {@code marcher}) à l'endroit le plus
	 * proche où la poser : en plein champ, il n'y a que de la terre labourée autour de soi. Vrai si c'est parti.
	 */
	private boolean ranger(Minecraft mc, LocalPlayer p, MoissonConfig c, boolean marcher) {
		if (!c.remplirShulkers || rangementHS || !rangement.utile(p, recolte(), GRAINES, c.grainesGardees)) {
			return false;
		}
		if (rangement.possible(p, recolte(), GRAINES, c.grainesGardees)) {
			lacher(mc);
			chemin = null;
			approche = null;
			if (rangement.commencer(p)) {
				etat = "range";
				return true;
			}
		}
		if (!marcher || tick < rangementCherche) {
			return false;
		}
		BlockPos ici = pieds(p);
		java.util.Set<BlockPos> semis = casesASemer();
		Terrain terrain = new Terrain();
		Chemin.Case depart = new Chemin.Case(ici.getX(), ici.getY(), ici.getZ());
		List<Chemin.Case> vers = Chemin.trouver(terrain, depart,
				cas -> Rangement.emplacementDepuis(p, new BlockPos(cas.x(), cas.y(), cas.z()), semis) != null, limiteChemin());
		if (vers == null || vers.isEmpty()) {
			// Nulle part où la poser : on ne refait pas cette recherche à chaque tick.
			rangementCherche = tick + 200;
			return false;
		}
		MoissonClient.LOGGER.info("(moisson) Inventaire plein : on va poser la shulker en {}", vers.getLast());
		repriseApresRangement = ici;
		visee = null;
		approche = null;
		suivre(Chemin.lisser(terrain, depart, vers));
		trajet = Trajet.RANGER;
		return true;
	}

	/** Ce point du monde est-il chargé chez le client ? (ClientLevel.hasChunk répond toujours oui.) */
	private boolean charge(double x, double z) {
		return monde.getChunkSource().getChunkNow(net.minecraft.util.Mth.floor(x) >> 4, net.minecraft.util.Mth.floor(z) >> 4) != null;
	}

	private boolean rechercheRatee;
	private long retourBloqueJusqua;

	/** Assez pour traverser la zone (deux couches de cases au plus), sans jamais chercher sans fin. */
	private int limiteChemin() {
		int cases = (maxX - minX + 5) * (maxZ - minZ + 5);
		return Math.clamp((int) (cases * 1.2), LIMITE_CHEMIN, LIMITE_CHEMIN_MAX);
	}

	private void suivre(List<Chemin.Case> nouveau) {
		nouvelleEtape();
		chemin = nouveau;
		etape = 0;
		meilleureDistance = Double.MAX_VALUE;
		ticksSansProgres = 0;
	}

	/** Bloqué : ce qu'on visait (vu depuis le bout du chemin) est laissé de côté un moment. */
	private void abandonnerChemin(Minecraft mc, LocalPlayer p, MoissonConfig c) {
		if (chemin != null && !chemin.isEmpty()) {
			Chemin.Case fin = chemin.getLast();
			for (Tache t : List.copyOf(taches)) {
				if (Planificateur.atteint(fin, t, c.portee - 0.5)) {
					ignorees.put(cleIgnore(t), tick + IGNORE_TICKS);
					taches.remove(t);
				}
			}
			MoissonClient.LOGGER.info("(moisson) Bloqué en allant vers {} : cible laissée de côté", fin);
		}
		chemin = null;
		lacher(mc);
	}

	/** Le garde-fou a pressé Accroupi, peut-être pendant que le joueur marchait lui-même (attente de la repousse). */
	private boolean accroupiGarde;

	private void lacher(Minecraft mc) {
		if (accroupiGarde) {
			// Celle-là seulement : les touches de marche sont peut-être celles du joueur.
			accroupiGarde = false;
			Touches.mettre(mc.options.keyShift, false);
		}
		if (marche) {
			Touches.mettre(mc.options.keyDown, false);
			Touches.mettre(mc.options.keyLeft, false);
			Touches.mettre(mc.options.keyRight, false);
			Touches.mettre(mc.options.keyUp, false);
			Touches.mettre(mc.options.keyShift, false);
			Touches.mettre(mc.options.keyJump, false);
			Touches.mettre(mc.options.keySprint, false);
			marche = false;
		}
	}


	// ------------------------------------------------------------------ arrêts liés au travail

	/** Plus de case vide, et un objet sous nos pieds qui ne rentre pas : inventaire plein. */
	private void verifierPlein(Minecraft mc, LocalPlayer p, MoissonConfig c) {
		if (!c.arretInventairePlein || p.getInventory().getFreeSlot() >= 0) {
			ticksPlein = 0;
			return;
		}
		BlockPos ici = pieds(p);
		Chemin.Case cas = new Chemin.Case(ici.getX(), ici.getY(), ici.getZ());
		boolean objetSousLesPieds = false;
		for (Tache t : objetsAuSol) {
			if (Planificateur.atteint(cas, t, 0) && monde.getEntity((int) t.cle()) != null) {
				objetSousLesPieds = true;
				break;
			}
		}
		if (objetSousLesPieds && ++ticksPlein > PLEIN_TICKS && rangeeActive) {
			// En rangée : on ne s'arrête pas en laissant des cases cassées sans semis. À l'aller, demi-tour
			// pour resemer (les graines utilisées libèrent de la place) ; au bout du retour, on s'arrête.
			ticksPlein = 0;
			if (phaseRangee == PhaseRangee.CASSE) {
				MoissonClient.LOGGER.info("(moisson) inventaire plein : demi-tour pour resemer ce qui est cassé");
				passerEn(PhaseRangee.SEME);
				rangeePleine = true;
				rangeeShulkers = shulkersRemplis;
			}
		} else if (objetSousLesPieds && ticksPlein > PLEIN_TICKS) {
			arreter(mc, Raison.INVENTAIRE);
		} else if (!objetSousLesPieds) {
			ticksPlein = 0;
		}
	}

	/** Plus de graine pour resemer, ou (si demandé) plus rien à faire. */
	private void verifierFin(Minecraft mc, LocalPlayer p, MoissonConfig c) {
		boolean resteAFaire = false;
		boolean resteARamasser = false;
		for (Tache t : taches) {
			if (t.genre() == Tache.Genre.RAMASSER) {
				resteARamasser = true;
			} else if (t.genre() != Tache.Genre.REPLANTER) {
				resteAFaire = true;
			}
		}
		boolean semisSansGraine = false;
		for (Semis semis : aSemer.values()) {
			// Une case occupée (plante remise par le serveur…) n'attend pas de graine.
			if (semis.verifierA == 0 && semis.empecheDepuis < 0 && compter(p, semis.graine) == 0) {
				semisSansGraine = true;
				break;
			}
		}
		if (c.arretSansGraines && semisSansGraine && !resteAFaire && !resteARamasser && casse == null) {
			if (++ticksSansGraines > SANS_GRAINES_TICKS) {
				arreter(mc, Raison.GRAINES);
			}
			return;
		}
		ticksSansGraines = 0;
		boolean enAttente = aSemer.values().stream().anyMatch(s -> s.verifierA > 0);
		if (c.arreterQuandFini && taches.isEmpty() && aSemer.isEmpty() && !enAttente && casse == null && tick > PERIODE_SCAN) {
			arreter(mc, Raison.FINI);
		}
	}

	// ------------------------------------------------------------------ le terrain vu par le chemin

	/** Où l'on peut marcher : dans la zone (avec une marge), pieds et tête libres, un sol dessous, pas d'eau. */
	private final class Terrain implements Chemin.Terrain {
		private static final int MARGE = 2;

		private boolean dansLaZone(int x, int y, int z) {
			return x >= minX - MARGE && x <= maxX + MARGE && z >= minZ - MARGE && z <= maxZ + MARGE
					&& y >= minY - MARGE && y <= maxY + MARGE;
		}

		@Override
		public boolean libre(int x, int y, int z) {
			BlockPos pos = new BlockPos(x, y, z);
			BlockState s = monde.getBlockState(pos);
			return s.getCollisionShape(monde, pos).isEmpty() && s.getFluidState().isEmpty() && !blesse(s);
		}

		@Override
		public boolean debout(int x, int y, int z) {
			if (!dansLaZone(x, y, z) || !libre(x, y, z) || !libre(x, y + 1, z)) {
				return false;
			}
			BlockPos sol = new BlockPos(x, y - 1, z);
			BlockState s = monde.getBlockState(sol);
			VoxelShape forme = s.getCollisionShape(monde, sol);
			if (forme.isEmpty() || s.getBlock() == Blocks.MAGMA_BLOCK || s.is(BlockTags.CAMPFIRES)) {
				return false;
			}
			double haut = forme.max(Direction.Axis.Y);
			// Une barrière (1,5) : on ne marche pas dessus ; une dalle ou de la terre labourée, si.
			return haut >= 0.5 && haut <= 1.0;
		}

		@Override
		public boolean fragile(int x, int y, int z) {
			return monde.getBlockState(new BlockPos(x, y - 1, z)).getBlock() instanceof FarmlandBlock;
		}

		@Override
		public int surcout(int x, int y, int z) {
			// Passer à côté d'un cactus ou d'un buisson de baies, c'est risquer de se piquer.
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (blesse(monde.getBlockState(new BlockPos(x + d.getStepX(), y, z + d.getStepZ())))) {
					return 30;
				}
			}
			return 0;
		}

		private boolean blesse(BlockState s) {
			return s.getBlock() == Blocks.CACTUS || s.getBlock() == Blocks.SWEET_BERRY_BUSH || s.getBlock() == Blocks.FIRE
					|| s.getBlock() == Blocks.SOUL_FIRE || s.getBlock() == Blocks.COBWEB || s.getBlock() == Blocks.POWDER_SNOW
					|| s.getBlock() == Blocks.WITHER_ROSE;
		}
	}
}

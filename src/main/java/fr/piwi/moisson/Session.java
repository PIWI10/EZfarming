package fr.piwi.moisson;

import fr.piwi.moisson.compat.Compat;
import fr.piwi.moisson.logique.Chemin;
import fr.piwi.moisson.logique.Garde;
import fr.piwi.moisson.logique.Planificateur;
import fr.piwi.moisson.logique.Raison;
import fr.piwi.moisson.logique.Regard;
import fr.piwi.moisson.logique.Tache;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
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
	private static final int LIMITE_CHEMIN = 8000;
	private static final int PERIODE_SCAN = 10;
	/** Un semis est vérifié ce nombre de ticks après le clic (le serveur a pu le refuser). */
	private static final int CONFIRMATION = 30;
	private static final int ESSAIS_SEMIS = 3;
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
	private static final int REFUS_MAX = 3;
	/** Une case refusée REFUS_MAX fois est laissée 5 minutes. */
	private static final int REFUS_IGNORE = 6000;
	/** Viser : écart en degrés en dessous duquel on agit. */
	private static final float VISE = 2.0f;

	/** Pour les tests en jeu : chaque geste dans le journal. */
	public static boolean trace;

	private final Random random = new Random();
	private final Garde.Etat garde = new Garde.Etat();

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
	private final Map<Item, Integer> inventairePrecedent = new HashMap<>();

	/** Une case récoltée à resemer. {@code verifierA} = 0 tant que le clic n'est pas fait. */
	private static final class Semis {
		final BlockPos pos;
		final BlockState jeune;
		final Item graine;
		int essais;
		long verifierA;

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

	public int recoltesRefusees() {
		return recoltesRefusees;
	}

	public int horsDAtteinte() {
		return (int) ignorees.values().stream().filter(t -> t > tick).count();
	}

	public String etat() {
		return etat;
	}

	public Map<Item, Integer> butin() {
		return butin;
	}

	// ------------------------------------------------------------------ marche / arrêt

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
		derniereVie = p.getHealth() + p.getAbsorptionAmount();
		dernierHurt = p.hurtTime;
		tick = 0;
		origine = pieds(p);
		minX = origine.getX() - c.rayon;
		maxX = origine.getX() + c.rayon;
		minZ = origine.getZ() - c.rayon;
		maxZ = origine.getZ() + c.rayon;
		minY = origine.getY() - c.hauteur;
		maxY = origine.getY() + c.hauteur;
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
		recoltes = replantees = nonConfirmees = cueillies = engrais = recoltesRefusees = 0;
		recentes.clear();
		butin.clear();
		inventairePrecedent.clear();
		compterInventaire(p, inventairePrecedent);
		scanner(p);
		p.sendOverlayMessage(Component.translatable("moisson.on", c.rayon * 2 + 1, c.rayon * 2 + 1, taches.size()));
		MoissonClient.LOGGER.info("Ferme auto activée en {} (zone {}x{}, {} cibles)", origine, c.rayon * 2 + 1, c.rayon * 2 + 1, taches.size());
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
		if (p != null && restoreSlot >= 0) {
			p.getInventory().setSelectedSlot(restoreSlot);
		}
		restoreSlot = -1;
		etat = "";
		MoissonClient.LOGGER.info("(moisson) Ferme auto arrêtée ({}) : {} récoltes, {} replantées, {} non confirmées",
				raison, recoltes, replantees, nonConfirmees);
		if (p != null) {
			Component message = Component.translatable(raison.cle(), recoltes, replantees);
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
				Notification.bureau("Moisson", Component.translatable(raison.cle(), recoltes, replantees).getString());
			}
		}
	}

	/** Le jeu se ferme : on relâche tout. */
	void fermetureDuJeu(Minecraft mc) {
		arreter(mc, Raison.DECONNEXION);
	}

	// ------------------------------------------------------------------ tick

	void tick(Minecraft mc) {
		if (!active) {
			return;
		}
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null || mc.gameMode == null) {
			arreter(mc, Raison.DECONNEXION);
			return;
		}
		tick++;
		Raison raison = surveiller(p, mc.level);
		if (raison != null) {
			arreter(mc, raison);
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
		if (tick % PERIODE_SCAN == 1) {
			scanner(p);
		}
		if (casse != null) {
			continuerCasse(mc, p);
			return;
		}
		if (pause > 0) {
			pause--;
		}

		// 1. Une tâche à portée de bras.
		if (pause == 0) {
			if (visee != null && !encoreValable(p, visee)) {
				visee = null;
			}
			if (visee == null) {
				Vec3 yeux = p.getEyePosition();
				visee = Planificateur.aPortee(taches, yeux.x, yeux.y, yeux.z, c.portee, t -> faisable(p, t));
			}
			if (visee != null) {
				lacher(mc);
				chemin = null;
				approche = null;
				etat = "vise";
				if (viser(p, pointVise(visee), c)) {
					executer(mc, p, visee);
					visee = null;
					pause = c.delaiMin + random.nextInt(c.delaiMax - c.delaiMin + 1);
				}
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
		garde.touche = vie < derniereVie - 0.01f || p.hurtTime > dernierHurt;
		garde.deplacement = p.position().distanceTo(dernierePos);
		garde.mondeChange = level != monde;
		garde.monstre = Double.MAX_VALUE;
		if (c.rayonMonstres > 0) {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(c.rayonMonstres + 1),
					e -> e instanceof Enemy && e.isAlive())) {
				garde.monstre = Math.min(garde.monstre, e.distanceTo(p));
			}
		}
		derniereVie = vie;
		dernierHurt = p.hurtTime;
		dernierePos = p.position();
		return Garde.verifier(garde, c.garde());
	}

	// ------------------------------------------------------------------ ce qu'il y a à faire

	/** Relit la zone : plantes mûres, cases à resemer, objets tombés. */
	private void scanner(LocalPlayer p) {
		MoissonConfig c = MoissonClient.config();
		ClientLevel level = monde;
		taches.clear();
		ignorees.values().removeIf(t -> t <= tick);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		boolean engraisDispo = c.poudreDOs && compter(p, Items.BONE_MEAL) > 0;
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				for (int y = minY; y <= maxY; y++) {
					pos.set(x, y, z);
					BlockState s = level.getBlockState(pos);
					if (s.isAir()) {
						continue;
					}
					Cultures.Famille f = Cultures.famille(s);
					if (f == null || !Cultures.activee(f, c)) {
						continue;
					}
					Tache t = null;
					if (Cultures.mure(level, pos, s, f) && !refusee(pos)) {
						t = Tache.bloc(f == Cultures.Famille.BAIES ? Tache.Genre.CUEILLIR : Tache.Genre.RECOLTER, x, y, z);
					} else if (engraisDispo && Cultures.aEngraisser(s)) {
						t = Tache.bloc(Tache.Genre.ENGRAIS, x, y, z);
					}
					if (t != null && !ignoree(t)) {
						taches.add(t);
					}
				}
			}
		}
		recentes.values().removeIf(r -> tick - r[0] > 4L * REFUS_DELAI);
		for (Semis semis : aSemer.values()) {
			Tache t = Tache.bloc(Tache.Genre.REPLANTER, semis.pos.getX(), semis.pos.getY(), semis.pos.getZ());
			if (semis.verifierA == 0 && !ignoree(t)) {
				taches.add(t);
			}
		}
		if (c.ramasser) {
			AABB zone = new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1).inflate(1);
			for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, zone, ItemEntity::isAlive)) {
				Tache t = new Tache(Tache.Genre.RAMASSER, item.getX(), item.getY(), item.getZ(), item.getId());
				if (!ignoree(t)) {
					taches.add(t);
				}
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
		if (r == null || tick - r[0] > REFUS_DELAI) {
			return false;
		}
		r[1]++;
		r[0] = Long.MAX_VALUE / 2;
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
		long[] r = recentes.computeIfAbsent(pos.asLong(), k -> new long[2]);
		r[0] = tick;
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
						&& semis.jeune.canSurvive(monde, pos) && compter(p, semis.graine) > 0;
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

	/** Le point qu'on regarde pour faire la tâche : la face du support pour semer, sinon le milieu du bloc. */
	private Vec3 pointVise(Tache t) {
		BlockPos pos = new BlockPos(t.bx(), t.by(), t.bz());
		if (t.genre() == Tache.Genre.REPLANTER) {
			Semis semis = aSemer.get(pos.asLong());
			if (semis != null) {
				return pointDeFace(Cultures.support(pos, semis.jeune), Cultures.faceSupport(semis.jeune));
			}
		}
		VoxelShape forme = monde.getBlockState(pos).getShape(monde, pos);
		if (!forme.isEmpty()) {
			return forme.bounds().getCenter().add(pos.getX(), pos.getY(), pos.getZ());
		}
		return Vec3.atCenterOf(pos);
	}

	private static Vec3 pointDeFace(BlockPos support, Direction face) {
		return Vec3.atCenterOf(support).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
	}

	/** Un pas de caméra vers le point ; vrai quand on y est. */
	private boolean viser(LocalPlayer p, Vec3 point, MoissonConfig c) {
		Vec3 yeux = p.getEyePosition();
		double dx = point.x - yeux.x;
		double dy = point.y - yeux.y;
		double dz = point.z - yeux.z;
		float lacet = Regard.lacet(dx, dz);
		float tangage = Regard.tangage(dx, dy, dz);
		float pas = c.vitesseRegard * (0.7f + 0.3f * random.nextFloat());
		p.setYRot(Regard.approcher(p.getYRot(), lacet, pas));
		p.setXRot(Regard.approcherTangage(p.getXRot(), tangage, pas));
		return Math.abs(Regard.ecart(p.getYRot(), lacet)) < VISE && Math.abs(p.getXRot() - Math.clamp(tangage, -90f, 90f)) < VISE;
	}

	private void executer(Minecraft mc, LocalPlayer p, Tache t) {
		MultiPlayerGameMode gameMode = mc.gameMode;
		BlockPos pos = new BlockPos(t.bx(), t.by(), t.bz());
		taches.remove(t);
		switch (t.genre()) {
			case RECOLTER -> commencerCasse(mc, p, pos);
			case REPLANTER -> semer(mc, p, pos);
			case CUEILLIR -> {
				InteractionHand main = mainSans(p, Items.BONE_MEAL);
				if (cliquer(p, gameMode, main, pos, faceVers(p, pos), Vec3.atCenterOf(pos))) {
					cueillies++;
				}
				noterRecolte(pos);
			}
			case ENGRAIS -> {
				InteractionHand main = prendre(mc, p, Items.BONE_MEAL);
				if (main != null) {
					// Compté au clic : en 26.1.2 le client ne dit pas « consommé » pour la poudre d'os.
					cliquer(p, gameMode, main, pos, faceVers(p, pos), Vec3.atCenterOf(pos));
					engrais++;
				}
			}
			case RAMASSER -> {
			}
		}
	}

	private void commencerCasse(Minecraft mc, LocalPlayer p, BlockPos pos) {
		BlockState s = monde.getBlockState(pos);
		Cultures.Famille f = Cultures.famille(s);
		if (f == null) {
			return;
		}
		if (MoissonClient.config().meilleurOutil && (f == Cultures.Famille.FRUIT || f == Cultures.Famille.TIGE)) {
			meilleurOutil(p, s);
		}
		float progres = s.getDestroyProgress(p, monde, pos);
		if (progres <= 0) {
			ignorees.put(Tache.cleBloc(pos.getX(), pos.getY(), pos.getZ()), tick + IGNORE_TICKS);
			return;
		}
		Direction face = faceVers(p, pos);
		casse = pos;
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
		if (++ticksCasse > maxTicksCasse || !p.isWithinBlockInteractionRange(pos, 0.5)) {
			if (trace) {
				MoissonClient.LOGGER.info("(moisson) casse abandonnée en {} après {} ticks", pos.toShortString(), ticksCasse);
			}
			mc.gameMode.stopDestroyBlock();
			ignorees.put(Tache.cleBloc(pos.getX(), pos.getY(), pos.getZ()), tick + IGNORE_TICKS);
			casse = null;
			return;
		}
		viser(p, Vec3.atCenterOf(pos), MoissonClient.config());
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
		noterRecolte(pos);
		if (trace) {
			MoissonClient.LOGGER.info("(moisson) récolté {} en {}", etatCasse, pos.toShortString());
		}
		MoissonConfig c = MoissonClient.config();
		if (c.replanter && (familleCasse == Cultures.Famille.SEMIS || familleCasse == Cultures.Famille.CACAO)) {
			BlockState jeune = Cultures.jeunePlante(etatCasse);
			aSemer.put(pos.asLong(), new Semis(pos.immutable(), jeune, Cultures.graine(etatCasse)));
			// Tout de suite dans la liste : on resème avant de partir plus loin.
			taches.add(Tache.bloc(Tache.Genre.REPLANTER, pos.getX(), pos.getY(), pos.getZ()));
		}
		casse = null;
		pause = c.delaiMin + random.nextInt(c.delaiMax - c.delaiMin + 1);
	}

	private void semer(Minecraft mc, LocalPlayer p, BlockPos pos) {
		Semis semis = aSemer.get(pos.asLong());
		if (semis == null) {
			return;
		}
		InteractionHand main = prendre(mc, p, semis.graine);
		if (main == null) {
			// La graine arrive dans la barre rapide (échange envoyé) : on recommence au prochain geste.
			taches.add(Tache.bloc(Tache.Genre.REPLANTER, pos.getX(), pos.getY(), pos.getZ()));
			return;
		}
		etat = "sème";
		BlockPos support = Cultures.support(pos, semis.jeune);
		Direction face = Cultures.faceSupport(semis.jeune);
		cliquer(p, mc.gameMode, main, support, face, pointDeFace(support, face));
		if (trace) {
			MoissonClient.LOGGER.info("(moisson) semé {} en {}", semis.graine, pos.toShortString());
		}
		// Semé : si la plante redevient mûre (poudre d'os), ce n'est pas un refus du serveur.
		recentes.remove(pos.asLong());
		semis.essais++;
		semis.verifierA = tick + CONFIRMATION;
	}

	/** Un clic droit sur un bloc, comme le jeu le fait (le geste du bras compris). */
	private boolean cliquer(LocalPlayer p, MultiPlayerGameMode gameMode, InteractionHand main, BlockPos pos, Direction face, Vec3 point) {
		BlockHitResult cible = new BlockHitResult(point, face, pos, false);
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
				if (!ici.isAir() || !semis.jeune.canSurvive(monde, semis.pos)) {
					it.remove();
				}
				continue;
			}
			if (tick < semis.verifierA) {
				continue;
			}
			if (ici.getBlock() == semis.jeune.getBlock()) {
				replantees++;
				it.remove();
			} else if (ici.isAir() && semis.essais < ESSAIS_SEMIS && semis.jeune.canSurvive(monde, semis.pos)) {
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
	private InteractionHand prendre(Minecraft mc, LocalPlayer p, Item item) {
		if (p.getOffhandItem().is(item)) {
			return InteractionHand.OFF_HAND;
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
		for (int slot = Inventory.SELECTION_SIZE; slot < Inventory.INVENTORY_SIZE; slot++) {
			if (inv.getItem(slot).is(item)) {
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

	/** La hache pour un melon, l'épée pour un bambou… si la barre rapide en a une. */
	private void meilleurOutil(LocalPlayer p, BlockState s) {
		Inventory inv = p.getInventory();
		int meilleur = inv.getSelectedSlot();
		float vitesse = inv.getItem(meilleur).getDestroySpeed(s);
		for (int slot = 0; slot < Inventory.SELECTION_SIZE; slot++) {
			ItemStack stack = inv.getItem(slot);
			boolean presqueCasse = stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() <= 2;
			if (!presqueCasse && stack.getDestroySpeed(s) > vitesse) {
				meilleur = slot;
				vitesse = stack.getDestroySpeed(s);
			}
		}
		selectionner(inv, meilleur);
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
			if (gain > 0) {
				butin.merge(e.getKey(), gain, Integer::sum);
			}
		}
		inventairePrecedent.clear();
		inventairePrecedent.putAll(maintenant);
	}

	// ------------------------------------------------------------------ marche

	/** La case des pieds (debout sur de la terre labourée, haute de 15/16, les pieds sont au-dessus). */
	private static BlockPos pieds(LocalPlayer p) {
		return BlockPos.containing(p.getX(), p.getY() + 0.2, p.getZ());
	}

	private void marcher(Minecraft mc, LocalPlayer p, MoissonConfig c) {
		if (approche != null) {
			approcher(mc, p, c);
			return;
		}
		if (chemin == null || etape >= chemin.size()) {
			chemin = null;
			if (!planifier(p, c)) {
				lacher(mc);
				etat = "attend";
				return;
			}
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
		if (distance < 0.3 && Math.abs(p.getY() + 0.2 - cible.y()) < 0.8) {
			etape++;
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
		float lacet = Regard.lacet(dx, dz);
		p.setYRot(Regard.approcher(p.getYRot(), lacet, 35f));
		p.setXRot(Regard.approcherTangage(p.getXRot(), 30f, 6f));
		boolean aligne = Math.abs(Regard.ecart(p.getYRot(), lacet)) < 35f;
		mc.options.keyUp.setDown(aligne);
		// Près d'un trou (l'eau d'irrigation) : accroupi, on ne peut pas tomber du bord.
		mc.options.keyShift.setDown(presDUnTrou(cible) || presDUnTrou(pieds(p)));
		boolean monte = cible.y() > pieds(p).getY() && p.onGround();
		mc.options.keyJump.setDown(monte || (ticksSansProgres == BLOQUE_SAUT && p.onGround()));
		marche = true;
	}

	private boolean presDUnTrou(Chemin.Case c) {
		return presDUnTrou(new BlockPos(c.x(), c.y(), c.z()));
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
			List<Chemin.Case> trouve = Chemin.trouver(terrain, depart, cas -> proches.atteint(cas, portee), LIMITE_CHEMIN);
			if (trouve != null && !trouve.isEmpty()) {
				suivre(trouve);
				return true;
			}
			if (trouve == null) {
				// Rien d'atteignable à pied : on les laisse de côté un moment.
				for (Tache t : cibles) {
					ignorees.put(cleIgnore(t), tick + IGNORE_TICKS);
				}
				taches.removeAll(cibles);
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
					return false;
				}
				approche = objet;
				ticksApproche = 0;
				return true;
			}
		}
		if (c.retourAuDepart && !ici.equals(origine)) {
			Chemin.Case but = new Chemin.Case(origine.getX(), origine.getY(), origine.getZ());
			List<Chemin.Case> retour = Chemin.trouver(terrain, depart, but::equals, LIMITE_CHEMIN);
			if (retour != null && !retour.isEmpty()) {
				suivre(retour);
				return true;
			}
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
		mc.options.keyShift.setDown(true);
		if (dx * dx + dz * dz < 0.04) {
			mc.options.keyUp.setDown(false);
			return;
		}
		float lacet = Regard.lacet(dx, dz);
		p.setYRot(Regard.approcher(p.getYRot(), lacet, 35f));
		mc.options.keyUp.setDown(Math.abs(Regard.ecart(p.getYRot(), lacet)) < 35f);
	}

	private void suivre(List<Chemin.Case> nouveau) {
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

	private void lacher(Minecraft mc) {
		if (marche) {
			mc.options.keyUp.setDown(false);
			mc.options.keyShift.setDown(false);
			mc.options.keyJump.setDown(false);
			marche = false;
		}
	}

	private static Direction faceVers(LocalPlayer p, BlockPos pos) {
		return Direction.getApproximateNearest(p.getEyePosition().subtract(Vec3.atCenterOf(pos)));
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
		for (Tache t : taches) {
			if (t.genre() == Tache.Genre.RAMASSER && Planificateur.atteint(cas, t, 0)) {
				objetSousLesPieds = true;
				break;
			}
		}
		if (objetSousLesPieds && ++ticksPlein > PLEIN_TICKS) {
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
			if (semis.verifierA == 0 && compter(p, semis.graine) == 0) {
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

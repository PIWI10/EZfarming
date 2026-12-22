package fr.piwi.moisson;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import fr.piwi.moisson.logique.Garde;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Réglages lus dans config/moisson.json (créé avec les valeurs par défaut au premier lancement, relu tout
 * seul quand le fichier change).
 */
public final class MoissonConfig {
	// --- Parcours ---
	/**
	 * Allers-retours : le champ où l'on active est détecté jusqu'à ses bords, puis parcouru en couloirs
	 * parallèles au grand côté, comme un joueur. Sinon : la plante mûre la plus proche, dans le carré du rayon.
	 */
	public boolean allersRetours = true;
	/**
	 * Ligne droite (F7) : au bout, revenir par la ligne d'à côté, et ainsi de suite jusqu'au bord du champ
	 * (aller, retour, aller…). Sinon : un seul aller.
	 */
	public boolean ligneRetour = true;
	/**
	 * Ligne droite (F7) comme à la main : une rangée à la fois, cassée à l'aller, resemée au retour sur la
	 * même rangée, puis la voisine. Sinon : une bande de la largeur d'un couloir, aller puis retour à côté.
	 */
	public boolean rangee = true;
	/**
	 * Dans un couloir, balayer la rangée du regard et cliquer sur ce qui passe sous le viseur (comme un
	 * joueur, clic tenu), au lieu de viser chaque plante une à une. Bien plus rapide.
	 */
	public boolean balayage = true;
	/** Écart entre deux couloirs (en blocs) : chacun couvre les rangées à portée de part et d'autre. */
	public int ecartCouloirs = 5;
	/** Le champ détecté ne va pas au-delà de cette distance du point d'activation (en blocs). */
	public int tailleChampMax = 96;

	// --- Zone ---
	/** La ferme : un carré de ce rayon (en blocs) autour de l'endroit où on active. */
	public int rayon = 12;
	/** Hauteur de la zone au-dessus et en dessous des pieds au départ. */
	public int hauteur = 3;

	// --- Cultures ---
	/** Blé, carottes, pommes de terre, betteraves, verrues du Nether. */
	public boolean semis = true;
	/** Cacao sur les troncs de jungle. */
	public boolean cacao = true;
	/** Canne à sucre, cactus, bambou : on coupe au-dessus du premier bloc. */
	public boolean tiges = true;
	/** Melons et citrouilles accrochés à une tige (la tige reste). */
	public boolean fruits = true;
	/** Buissons de baies sucrées : cueillis d'un clic droit quand ils sont mûrs. */
	public boolean baies = true;
	/** Resemer chaque case récoltée avec la même graine. */
	public boolean replanter = true;
	/** Poudre d'os (de la barre rapide) sur les plantes qui poussent encore. */
	public boolean poudreDOs = false;
	/** Aller ramasser ce qui tombe. */
	public boolean ramasser = true;
	/**
	 * Récolter blé, carottes, pommes de terre, betteraves et verrues à la houe (celle de la barre rapide qui a
	 * le plus de Fortune), graines en main secondaire pour resemer sans changer de case.
	 */
	public boolean houe = true;
	/** Prendre la hache/l'épée de la barre rapide le temps de casser un melon, une citrouille, un bambou. */
	public boolean meilleurOutil = true;

	// --- Rythme ---
	/** Délai (en ticks, 20 = 1 s) entre deux gestes, tiré au hasard entre min et max. */
	public int delaiMin = 2;
	public int delaiMax = 6;
	/** Vitesse maximale de la caméra, en degrés par tick. */
	public int vitesseRegard = 25;
	/** Distance de travail en blocs (Minecraft permet 4,5 ; un peu moins paraît plus naturel). */
	public double portee = 4.0;
	/** Petits mouvements de caméra quand il n'y a rien à faire (on attend la repousse). */
	public boolean cameraVivante = true;
	/** Écart maximal de cette caméra en degrés (horizontal ; moitié moins en vertical). */
	public double amplitudeCamera = 0.75;

	// --- Fin ---
	/** Tout est récolté : s'arrêter (sinon on attend la repousse, sur place). */
	public boolean arreterQuandFini = false;
	/** Rien à faire : revenir là où on a activé. */
	public boolean retourAuDepart = true;

	// --- Inventaire ---
	/** Inventaire plein : poser une shulker de l'inventaire, y ranger la récolte, la reprendre, continuer. */
	public boolean remplirShulkers = true;
	/** Graines gardées sur soi (par sorte) pour resemer ; le surplus part dans la shulker avec la récolte. */
	public int grainesGardees = 64;

	// --- Sécurité ---
	public boolean arretInventairePlein = true;
	/** Des cases à resemer, plus aucune graine ni rien à ramasser : on s'arrête. */
	public boolean arretSansGraines = true;
	public boolean arretDegats = true;
	/** Arrêt quand la vie (absorption comprise) descend à ce niveau, en demi-cœurs (0 = jamais). */
	public int vieMin = 6;
	/** Arrêt quand un monstre est à moins de ce nombre de blocs (0 = jamais). */
	public int rayonMonstres = 8;
	public boolean arretTeleportation = true;
	/** Notification sur le bureau (notify-send, Linux) quand la ferme s'arrête toute seule. */
	public boolean notificationBureau = true;
	public boolean sonArret = true;

	// --- Affichage ---
	public boolean hud = true;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static long dateLue = -1;

	private static Path fichier() {
		return FabricLoader.getInstance().getConfigDir().resolve("moisson.json");
	}

	public Garde.Reglages garde() {
		return new Garde.Reglages(arretDegats, vieMin, rayonMonstres, arretTeleportation);
	}

	/** Bornes raisonnables : on corrige les valeurs absurdes plutôt que de planter. */
	public void normaliser() {
		rayon = Math.clamp(rayon, 2, 64);
		ecartCouloirs = Math.clamp(ecartCouloirs, 3, 7);
		tailleChampMax = Math.clamp(tailleChampMax, 8, 128);
		hauteur = Math.clamp(hauteur, 1, 8);
		delaiMin = Math.clamp(delaiMin, 1, 40);
		delaiMax = Math.clamp(delaiMax, delaiMin, 80);
		vitesseRegard = Math.clamp(vitesseRegard, 5, 90);
		MoissonConfig defaut = new MoissonConfig();
		amplitudeCamera = Double.isFinite(amplitudeCamera) ? Math.clamp(amplitudeCamera, 0.0, 5.0) : defaut.amplitudeCamera;
		grainesGardees = Math.clamp(grainesGardees, 16, 256);
		portee = Double.isFinite(portee) ? Math.clamp(portee, 2.0, 4.5) : defaut.portee;
		vieMin = Math.clamp(vieMin, 0, 19);
		rayonMonstres = Math.clamp(rayonMonstres, 0, 32);
	}

	/** Le fichier du joueur est illisible (faute de frappe) : il est mis de côté avant d'être remplacé. */
	private static boolean illisible;

	static boolean illisible() {
		return illisible;
	}

	/** Les réglages de ce texte JSON, ou null s'il est illisible ou vide. */
	static MoissonConfig depuis(String json) {
		try {
			MoissonConfig config = GSON.fromJson(json, MoissonConfig.class);
			if (config != null) {
				config.normaliser();
			}
			return config;
		} catch (JsonParseException e) {
			return null;
		}
	}

	String versJson() {
		return GSON.toJson(this);
	}

	/** Lit le fichier. Illisible : {@code actuelle} reste en service (les valeurs par défaut au lancement), et rien n'est réécrit. */
	static MoissonConfig load(MoissonConfig actuelle) {
		Path file = fichier();
		MoissonConfig config = null;
		illisible = false;
		if (Files.exists(file)) {
			try {
				config = depuis(Files.readString(file));
				dateLue = Files.getLastModifiedTime(file).toMillis();
			} catch (IOException e) {
				MoissonClient.LOGGER.warn("Impossible de lire config/moisson.json", e);
			}
			if (config == null) {
				illisible = true;
				MoissonClient.LOGGER.warn("config/moisson.json illisible : réglages précédents gardés, fichier laissé tel quel");
				return actuelle == null ? new MoissonConfig() : actuelle;
			}
		} else {
			config = new MoissonConfig();
		}
		// Réécrit le fichier : les nouveaux réglages y apparaissent avec leur valeur par défaut.
		config.sauver();
		return config;
	}

	public void sauver() {
		Path file = fichier();
		try {
			Files.createDirectories(file.getParent());
			if (illisible && Files.exists(file)) {
				// Rien de ce que le joueur a écrit n'est perdu.
				Files.copy(file, file.resolveSibling("moisson.json.bak"), StandardCopyOption.REPLACE_EXISTING);
			}
			// À côté puis renommé : le fichier n'est jamais à moitié écrit.
			Path tmp = file.resolveSibling("moisson.json.tmp");
			Files.writeString(tmp, versJson());
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
			illisible = false;
			dateLue = Files.getLastModifiedTime(file).toMillis();
		} catch (IOException e) {
			MoissonClient.LOGGER.warn("Impossible d'écrire config/moisson.json", e);
		}
	}

	/** Vrai si le fichier a été modifié à la main depuis la dernière lecture ou écriture. */
	static boolean modifieDehors() {
		try {
			Path file = fichier();
			return Files.exists(file) && Files.getLastModifiedTime(file).toMillis() != dateLue;
		} catch (IOException e) {
			return false;
		}
	}
}

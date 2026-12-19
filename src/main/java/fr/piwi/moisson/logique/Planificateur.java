package fr.piwi.moisson.logique;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Quoi faire maintenant : une tâche à portée de bras s'il y en a (replanter d'abord, pour ne pas laisser la
 * terre nue), sinon où aller. Géométrie seulement : la session dit ce qui est faisable (graines en main…).
 */
public final class Planificateur {
	/** Hauteur des yeux au-dessus des pieds, debout. */
	public static final double YEUX = 1.62;
	/**
	 * Un objet est ramassé quand il touche la boîte du joueur (0,6 de large) élargie de 1 bloc : jusqu'à
	 * 1,3 bloc du centre. Un peu moins, pour la marge : un objet tombé dans l'eau voisine reste à portée.
	 */
	static final double RAMASSAGE = 1.25;

	private Planificateur() {
	}

	/** Distance des yeux au point le plus proche du bloc dont (x, y, z) est le coin. */
	public static double distanceBloc(double ex, double ey, double ez, int x, int y, int z) {
		double dx = Math.max(Math.max(x - ex, 0), ex - (x + 1));
		double dy = Math.max(Math.max(y - ey, 0), ey - (y + 1));
		double dz = Math.max(Math.max(z - ez, 0), ez - (z + 1));
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/**
	 * La tâche à faire sans bouger, depuis des yeux en (ex, ey, ez) : la plus prioritaire, puis la plus
	 * proche ; null s'il n'y en a pas à portée.
	 */
	public static Tache aPortee(Collection<Tache> taches, double ex, double ey, double ez, double portee, Predicate<Tache> faisable) {
		return aPortee(taches, ex, ey, ez, Float.NaN, portee, faisable);
	}

	/**
	 * Pareil, en préférant ce qui est devant le regard ({@code lacet}) : on suit la rangée au lieu de
	 * tourner la tête de droite à gauche. Un demi-tour « coûte » PENCHANT blocs de distance en plus.
	 */
	public static Tache aPortee(Collection<Tache> taches, double ex, double ey, double ez, float lacet, double portee, Predicate<Tache> faisable) {
		Tache meilleure = null;
		double meilleurScore = Double.MAX_VALUE;
		for (Tache t : taches) {
			if (!t.genre().surUnBloc()) {
				continue;
			}
			double d = distanceBloc(ex, ey, ez, t.bx(), t.by(), t.bz());
			// La marche juge le côté au centre de la case ; ici, la vraie position : la marge d'un corps.
			if (d > portee || !bonCote(ex, ez, t, MARGE_COTE) || !faisable.test(t)) {
				continue;
			}
			double score = d;
			if (!Float.isNaN(lacet)) {
				float vers = Regard.lacet(t.bx() + 0.5 - ex, t.bz() + 0.5 - ez);
				score += PENCHANT * Math.abs(Regard.ecart(lacet, vers)) / 180.0;
			}
			if (meilleure == null || t.genre().ordinal() < meilleure.genre().ordinal()
					|| (t.genre() == meilleure.genre() && score < meilleurScore)) {
				meilleure = t;
				meilleurScore = score;
			}
		}
		return meilleure;
	}

	/** Ce qu'un demi-tour de tête « coûte », en blocs, face à une plante juste devant. */
	static final double PENCHANT = 1.5;

	/**
	 * Depuis la case {@code c} (les pieds), cette tâche se fait-elle ? Pour un bloc : à portée de bras ;
	 * pour un objet au sol : assez près pour le ramasser.
	 */
	public static boolean atteint(Chemin.Case c, Tache t, double portee) {
		double cx = c.x() + 0.5;
		double cz = c.z() + 0.5;
		if (t.genre().surUnBloc()) {
			// Jamais debout dans le bloc qu'on vise, ni la tête dedans — sauf pour resemer une culture : debout
			// sur la case, on regarde droit en bas, la terre est toujours visible (les plantes voisines,
			// hautes d'un bloc, la cachent dès qu'on vise de biais).
			boolean dessus = t.bx() == c.x() && t.bz() == c.z() && (t.by() == c.y() || t.by() == c.y() + 1);
			if (dessus && !(t.genre() == Tache.Genre.REPLANTER && t.nx() == 0 && t.nz() == 0)) {
				return false;
			}
			if (!bonCote(cx, cz, t)) {
				return false;
			}
			return distanceBloc(cx, c.y() + YEUX, cz, t.bx(), t.by(), t.bz()) <= portee;
		}
		double dx = t.x() - cx;
		double dz = t.z() - cz;
		// Verticalement : la boîte du joueur élargie de 0,5 touche celle de l'objet (0,25 de haut). Un objet
		// qui flotte dans l'eau voisine est à 0,56 sous les pieds : encore ramassable.
		return dx * dx + dz * dz <= RAMASSAGE * RAMASSAGE && t.y() >= c.y() - 0.75 && t.y() <= c.y() + 1.5;
	}

	/**
	 * En allers-retours, la fenêtre de travail : 1 bloc derrière et 2 devant le joueur, dans la
	 * largeur du couloir. (ux, uz) est le sens de marche (unitaire), (cx, cz) un point de l'axe du couloir.
	 */
	public static boolean dansFenetre(Tache t, double px, double pz, double ux, double uz, double cx, double cz, double demiLargeur) {
		return dansFenetre(t, px, pz, ux, uz, cx, cz, demiLargeur, -1.0, 2.0);
	}

	/** Pareil, entre {@code devantMin} et {@code devantMax} blocs devant le joueur (négatif = derrière). */
	public static boolean dansFenetre(Tache t, double px, double pz, double ux, double uz, double cx, double cz, double demiLargeur,
			double devantMin, double devantMax) {
		double tx = t.bx() + 0.5;
		double tz = t.bz() + 0.5;
		double devant = (tx - px) * ux + (tz - pz) * uz;
		double cote = Math.abs((tx - cx) * -uz + (tz - cz) * ux);
		return devant >= devantMin && devant <= devantMax && cote <= demiLargeur;
	}

	/** Du bon côté pour cette tâche (cacao : pas à travers le tronc) ; à côté, de biais, ça va. */
	public static boolean bonCote(double x, double z, Tache t) {
		return bonCote(x, z, t, 0);
	}

	/** Avec une marge (en blocs) : un joueur debout dans une case « du bon côté » peut être un peu à côté du centre. */
	public static boolean bonCote(double x, double z, Tache t, double marge) {
		return (t.nx() == 0 && t.nz() == 0) || (x - (t.bx() + 0.5)) * t.nx() + (z - (t.bz() + 0.5)) * t.nz() >= -marge;
	}

	static final double MARGE_COTE = 0.4;

	/**
	 * Les tâches rangées par carrés de 4 × 4 blocs : la recherche de chemin demande pour chaque case
	 * explorée « atteint-on une tâche d'ici ? » ; on ne regarde que les carrés voisins, pas toute la ferme
	 * (25 × 25 plantes mûres × des milliers de cases, sinon).
	 */
	public static final class Proches {
		private final Map<Long, List<Tache>> carres = new HashMap<>();

		public Proches(Collection<Tache> taches) {
			for (Tache t : taches) {
				carres.computeIfAbsent(cle(t.bx() >> 2, t.bz() >> 2), k -> new ArrayList<>()).add(t);
			}
		}

		private static long cle(int cx, int cz) {
			return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
		}

		/** Depuis la case {@code c}, une des tâches se fait-elle ? Même réponse que {@link #atteint} sur toutes. */
		public boolean atteint(Chemin.Case c, double portee) {
			return atteint(c, portee, (cas, t) -> true);
		}

		/** Pareil, en écartant les couples (case, tâche) refusés par {@code permis} (cible masquée d'ici). */
		public boolean atteint(Chemin.Case c, double portee, java.util.function.BiPredicate<Chemin.Case, Tache> permis) {
			int r = (int) Math.ceil(Math.max(portee, RAMASSAGE)) + 1;
			for (int cx = (c.x() - r) >> 2; cx <= (c.x() + r) >> 2; cx++) {
				for (int cz = (c.z() - r) >> 2; cz <= (c.z() + r) >> 2; cz++) {
					List<Tache> liste = carres.get(cle(cx, cz));
					if (liste == null) {
						continue;
					}
					for (Tache t : liste) {
						if (Planificateur.atteint(c, t, portee) && permis.test(c, t)) {
							return true;
						}
					}
				}
			}
			return false;
		}
	}
}

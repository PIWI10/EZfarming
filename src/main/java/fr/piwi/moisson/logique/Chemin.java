package fr.piwi.moisson.logique;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Recherche de chemin à pied dans la ferme, sans rien savoir de Minecraft : le terrain dit où l'on peut
 * se tenir debout. Une case est la position des PIEDS du joueur.
 *
 * <p>Déplacements permis : les 4 voisins à plat, les diagonales à plat si les deux cases qu'elles longent
 * sont praticables (on ne coupe pas un coin d'eau), monter d'un bloc (un saut) ou descendre d'un bloc,
 * jamais en tombant SUR de la terre labourée : une chute d'un bloc l'écrase une fois sur deux.
 *
 * <p>Plusieurs buts à la fois : le premier atteint (le plus court) gagne. Pas d'heuristique (Dijkstra) :
 * les buts sont nombreux et la zone est petite.
 */
public final class Chemin {
	/** Coût d'un pas droit ; une diagonale coûte 14 (≈ 10 × √2). */
	static final int PAS = 10;
	static final int DIAGONALE = 14;
	static final int MONTEE = 10;
	static final int DESCENTE = 5;

	/** Ce que le chemin a besoin de savoir du monde. */
	public interface Terrain {
		/** Peut-on se tenir debout les pieds dans cette case (pieds et tête libres, sol dessous) ? */
		boolean debout(int x, int y, int z);

		/** Cette case est-elle vide (pour sauter ou passer au-dessus d'un bord) ? */
		boolean libre(int x, int y, int z);

		/** Le sol sous cette case est-il de la terre labourée (qu'une chute écraserait) ? */
		default boolean fragile(int x, int y, int z) {
			return false;
		}

		/** Coût en plus pour passer par cette case (près d'un cactus…), 0 sinon. */
		default int surcout(int x, int y, int z) {
			return 0;
		}
	}

	public record Case(int x, int y, int z) {
		public Case decale(int dx, int dy, int dz) {
			return new Case(x + dx, y + dy, z + dz);
		}
	}

	private static final int[][] DROITS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
	private static final int[][] DIAGONALES = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

	private Chemin() {
	}

	/**
	 * Le chemin le plus court de {@code depart} (exclu) jusqu'à une case qui satisfait {@code but} (incluse),
	 * vide si le départ est déjà un but, null s'il n'y en a pas en moins de {@code limite} cases explorées.
	 */
	public static List<Case> trouver(Terrain terrain, Case depart, Predicate<Case> but, int limite) {
		return trouver(terrain, depart, but, c -> 0, limite);
	}

	/**
	 * Vers un seul point, connu : la recherche part dans sa direction (A*) au lieu de s'étendre tout autour.
	 * Un champ de 100 blocs se traverse en explorant une fraction des cases. {@code rayon} : on est arrivé à
	 * cette distance (en blocs) du centre de la case.
	 */
	public static List<Case> trouverVers(Terrain terrain, Case depart, double x, double z, double rayon, int limite) {
		return trouver(terrain, depart, c -> Math.hypot(c.x + 0.5 - x, c.z + 0.5 - z) <= rayon, c -> {
			// Jamais plus que le vrai coût (sinon le chemin ne serait plus le plus court) : distance en pas
			// droits et diagonaux, moins le rayon d'arrivée.
			double dx = Math.max(0, Math.abs(c.x + 0.5 - x) - rayon);
			double dz = Math.max(0, Math.abs(c.z + 0.5 - z) - rayon);
			return (int) (PAS * Math.max(dx, dz) + (DIAGONALE - PAS) * Math.min(dx, dz));
		}, limite);
	}

	private static List<Case> trouver(Terrain terrain, Case depart, Predicate<Case> but, ToIntFunction<Case> reste, int limite) {
		if (but.test(depart)) {
			return List.of();
		}
		Map<Case, Integer> cout = new HashMap<>();
		Map<Case, Case> venantDe = new HashMap<>();
		PriorityQueue<Noeud> file = new PriorityQueue<>();
		cout.put(depart, 0);
		file.add(new Noeud(depart, 0, reste.applyAsInt(depart), 0));
		long ordre = 1;
		int explores = 0;
		while (!file.isEmpty()) {
			Noeud n = file.poll();
			if (n.cout > cout.getOrDefault(n.c, Integer.MAX_VALUE)) {
				continue;
			}
			if (but.test(n.c)) {
				return remonter(venantDe, n.c, depart);
			}
			if (++explores > limite) {
				return null;
			}
			for (Pas pas : voisins(terrain, n.c)) {
				int nouveau = n.cout + pas.cout + Math.max(0, terrain.surcout(pas.vers.x, pas.vers.y, pas.vers.z));
				if (nouveau < cout.getOrDefault(pas.vers, Integer.MAX_VALUE)) {
					cout.put(pas.vers, nouveau);
					venantDe.put(pas.vers, n.c);
					file.add(new Noeud(pas.vers, nouveau, nouveau + reste.applyAsInt(pas.vers), ordre++));
				}
			}
		}
		return null;
	}

	/** Les cases où l'on peut aller en un pas depuis {@code c}, avec leur coût. */
	static List<Pas> voisins(Terrain t, Case c) {
		List<Pas> pas = new ArrayList<>(12);
		for (int[] d : DROITS) {
			int x = c.x + d[0];
			int z = c.z + d[1];
			if (t.debout(x, c.y, z)) {
				pas.add(new Pas(new Case(x, c.y, z), PAS));
			} else if (t.debout(x, c.y + 1, z) && t.libre(c.x, c.y + 2, c.z)) {
				// Un bloc plus haut : on saute (la tête doit passer au-dessus de la case de départ).
				// L'arrivée d'un saut ne fait pas tomber de plus de 0,5 bloc : la terre labourée tient.
				pas.add(new Pas(new Case(x, c.y + 1, z), PAS + MONTEE));
			} else if (t.libre(x, c.y, z) && t.libre(x, c.y + 1, z) && t.debout(x, c.y - 1, z) && !t.fragile(x, c.y - 1, z)) {
				pas.add(new Pas(new Case(x, c.y - 1, z), PAS + DESCENTE));
			}
		}
		for (int[] d : DIAGONALES) {
			int x = c.x + d[0];
			int z = c.z + d[1];
			if (t.debout(x, c.y, z) && t.debout(c.x + d[0], c.y, c.z) && t.debout(c.x, c.y, c.z + d[1])) {
				pas.add(new Pas(new Case(x, c.y, z), DIAGONALE));
			}
		}
		return pas;
	}

	/**
	 * Le chemin lissé : depuis chaque point, on file en ligne droite vers la case la plus lointaine qu'on
	 * peut rejoindre à plat sans que le corps (0,6 de large) touche une case impraticable. Un joueur ne
	 * marche pas en escalier de case en case.
	 */
	public static List<Case> lisser(Terrain t, Case depart, List<Case> chemin) {
		if (chemin.size() < 2) {
			return chemin;
		}
		List<Case> lisse = new ArrayList<>();
		Case de = depart;
		int i = 0;
		while (i < chemin.size()) {
			int loin = i;
			for (int j = chemin.size() - 1; j > i; j--) {
				if (droitLibre(t, de, chemin.get(j))) {
					loin = j;
					break;
				}
			}
			lisse.add(chemin.get(loin));
			de = chemin.get(loin);
			i = loin + 1;
		}
		return lisse;
	}

	/** Ligne droite à plat de a vers b, le corps du joueur (demi-largeur 0,3, plus une marge) toujours sur des cases praticables. */
	static boolean droitLibre(Terrain t, Case a, Case b) {
		if (a.y != b.y) {
			return false;
		}
		double ax = a.x + 0.5;
		double az = a.z + 0.5;
		double dx = b.x + 0.5 - ax;
		double dz = b.z + 0.5 - az;
		int pas = (int) Math.ceil(Math.sqrt(dx * dx + dz * dz) / 0.1);
		final double demi = 0.35;
		for (int k = 0; k <= pas; k++) {
			double x = ax + dx * k / pas;
			double z = az + dz * k / pas;
			for (double ox : new double[] {-demi, demi}) {
				for (double oz : new double[] {-demi, demi}) {
					if (!t.debout((int) Math.floor(x + ox), a.y, (int) Math.floor(z + oz))) {
						return false;
					}
				}
			}
		}
		return true;
	}

	private static List<Case> remonter(Map<Case, Case> venantDe, Case fin, Case depart) {
		List<Case> chemin = new ArrayList<>();
		for (Case c = fin; c != null && !c.equals(depart); c = venantDe.get(c)) {
			chemin.add(c);
		}
		Collections.reverse(chemin);
		return chemin;
	}

	record Pas(Case vers, int cout) {
	}

	private record Noeud(Case c, int cout, int total, long ordre) implements Comparable<Noeud> {
		@Override
		public int compareTo(Noeud o) {
			int parCout = Integer.compare(total, o.total);
			return parCout != 0 ? parCout : Long.compare(ordre, o.ordre);
		}
	}
}

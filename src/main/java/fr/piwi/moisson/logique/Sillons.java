package fr.piwi.moisson.logique;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Le parcours d'un champ en allers-retours, comme un joueur : des couloirs parallèles au grand côté,
 * espacés de {@code ecart} blocs, parcourus l'un après l'autre en serpentin, en commençant par le coin le
 * plus proche du joueur. Chaque couloir couvre les rangées à portée de part et d'autre.
 */
public final class Sillons {
	private Sillons() {
	}

	/** Un point de passage (centre d'une case, en coordonnées du monde). */
	public record Point(double x, double z) {
	}

	/**
	 * Les points de passage (début et fin de chaque couloir) d'un champ qui va de (x0, z0) à (x1, z1),
	 * bornes comprises, pour un joueur en (px, pz).
	 */
	public static List<Point> parcours(int x0, int z0, int x1, int z1, int ecart, double px, double pz) {
		int minX = Math.min(x0, x1);
		int maxX = Math.max(x0, x1);
		int minZ = Math.min(z0, z1);
		int maxZ = Math.max(z0, z1);
		boolean leLongDeX = maxX - minX >= maxZ - minZ;
		// Le long des couloirs : de « debut » à « fin » ; en travers : de « bas » à « haut ».
		int debut = leLongDeX ? minX : minZ;
		int fin = leLongDeX ? maxX : maxZ;
		int bas = leLongDeX ? minZ : minX;
		int haut = leLongDeX ? maxZ : maxX;
		List<Integer> couloirs = couloirs(bas, haut, ecart);

		// Quatre façons de commencer (par quel côté en travers, par quel bout le long) : la plus proche.
		double joueurLong = leLongDeX ? px : pz;
		double joueurTravers = leLongDeX ? pz : px;
		boolean commencerEnBas = Math.abs(joueurTravers - couloirs.getFirst()) <= Math.abs(joueurTravers - couloirs.getLast());
		boolean commencerAuDebut = Math.abs(joueurLong - debut) <= Math.abs(joueurLong - fin);
		if (!commencerEnBas) {
			Collections.reverse(couloirs);
		}

		List<Point> points = new ArrayList<>();
		boolean versFin = commencerAuDebut;
		for (int c : couloirs) {
			int de = versFin ? debut : fin;
			int a = versFin ? fin : debut;
			points.add(point(leLongDeX, de, c));
			points.add(point(leLongDeX, a, c));
			versFin = !versFin;
		}
		return points;
	}

	/**
	 * Les couloirs en travers d'un champ allant de {@code bas} à {@code haut} : à mi-écart du bord, puis tous
	 * les {@code ecart} blocs ; un dernier près du bord opposé s'il reste une bande non couverte.
	 */
	public static List<Integer> couloirs(int bas, int haut, int ecart) {
		ecart = Math.max(1, ecart);
		int demi = ecart / 2;
		List<Integer> couloirs = new ArrayList<>();
		for (int c = bas + demi; c <= haut; c += ecart) {
			couloirs.add(c);
		}
		if (couloirs.isEmpty()) {
			couloirs.add((bas + haut) / 2);
		}
		if (haut - couloirs.getLast() > demi) {
			couloirs.add(Math.max(bas, haut - demi));
		}
		return couloirs;
	}

	private static Point point(boolean leLongDeX, int le, int travers) {
		return leLongDeX ? new Point(le + 0.5, travers + 0.5) : new Point(travers + 0.5, le + 0.5);
	}
}

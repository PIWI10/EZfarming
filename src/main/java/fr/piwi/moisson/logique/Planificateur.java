package fr.piwi.moisson.logique;

import java.util.Collection;
import java.util.function.Predicate;

/**
 * Quoi faire maintenant : une tâche à portée de bras s'il y en a (replanter d'abord, pour ne pas laisser la
 * terre nue), sinon où aller. Géométrie seulement : la session dit ce qui est faisable (graines en main…).
 */
public final class Planificateur {
	/** Hauteur des yeux au-dessus des pieds, debout. */
	public static final double YEUX = 1.62;
	/** Un objet est ramassé quand il touche la boîte du joueur élargie de 1 bloc (0,5 en hauteur). */
	static final double RAMASSAGE = 1.0;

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
		Tache meilleure = null;
		double meilleureDistance = Double.MAX_VALUE;
		for (Tache t : taches) {
			if (!t.genre().surUnBloc()) {
				continue;
			}
			double d = distanceBloc(ex, ey, ez, t.bx(), t.by(), t.bz());
			if (d > portee || !faisable.test(t)) {
				continue;
			}
			if (meilleure == null || t.genre().ordinal() < meilleure.genre().ordinal()
					|| (t.genre() == meilleure.genre() && d < meilleureDistance)) {
				meilleure = t;
				meilleureDistance = d;
			}
		}
		return meilleure;
	}

	/**
	 * Depuis la case {@code c} (les pieds), cette tâche se fait-elle ? Pour un bloc : à portée de bras ;
	 * pour un objet au sol : assez près pour le ramasser.
	 */
	public static boolean atteint(Chemin.Case c, Tache t, double portee) {
		double cx = c.x() + 0.5;
		double cz = c.z() + 0.5;
		if (t.genre().surUnBloc()) {
			// Jamais debout dans le bloc qu'on vise, ni la tête dedans.
			if (t.bx() == c.x() && t.bz() == c.z() && (t.by() == c.y() || t.by() == c.y() + 1)) {
				return false;
			}
			return distanceBloc(cx, c.y() + YEUX, cz, t.bx(), t.by(), t.bz()) <= portee;
		}
		double dx = t.x() - cx;
		double dz = t.z() - cz;
		return dx * dx + dz * dz <= RAMASSAGE * RAMASSAGE && t.y() >= c.y() - 0.5 && t.y() <= c.y() + 1.5;
	}
}

package fr.piwi.moisson.logique;

/**
 * Une vraie souris tourne la caméra par pas fixes : chaque « point » de souris vaut
 * (sensibilité × 0,6 + 0,2)³ × 8 × 0,15 degré (Minecraft, MouseHandler.turnPlayer puis Entity.turn).
 * Des angles quelconques trahissent un programme (certains anti-triche mesurent ce pas) : on arrondit
 * chaque rotation à un nombre entier de points, avec la sensibilité du joueur.
 */
public final class Souris {
	private Souris() {
	}

	/** Le pas en degrés d'un point de souris, pour une sensibilité du jeu entre 0 et 1. */
	public static double pas(double sensibilite) {
		double f = Math.clamp(sensibilite, 0.0, 1.0) * 0.6 + 0.2;
		return f * f * f * 8.0 * 0.15;
	}

	/** {@code ecart} arrondi au nombre entier de points le plus proche. */
	public static float arrondir(float ecart, double pas) {
		if (pas <= 0) {
			return ecart;
		}
		return (float) (Math.round(ecart / pas) * pas);
	}
}

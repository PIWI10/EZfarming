package fr.piwi.moisson.logique;

import java.util.random.RandomGenerator;

/**
 * Viser comme une main sur une souris : la caméra part vite puis ralentit en arrivant (une fraction de
 * l'écart restant à chaque tick, plafonnée), avec un geste un peu différent à chaque fois, et jamais
 * deux fois le même point du bloc.
 */
public final class Visee {
	/** Écart (en degrés) en dessous duquel on considère la visée faite. */
	public static final float ARRIVE = 1.5f;
	/** Pas minimal : on ne se traîne pas sur le dernier degré. */
	static final float PAS_MIN = 0.4f;

	private final RandomGenerator random;
	/** Fraction de l'écart restant parcourue à chaque tick, tirée pour chaque geste. */
	private float douceur = 0.45f;

	public Visee(RandomGenerator random) {
		this.random = random;
	}

	/** Un nouveau geste commence (nouvelle cible) : une autre « main ». */
	public void nouveauGeste() {
		nouveauGeste(false);
	}

	/** {@code enchaine} : la plante d'à côté dans une rangée, un geste plus vif (la tête bouge à peine). */
	public void nouveauGeste(boolean enchaine) {
		douceur = enchaine ? 0.55f + random.nextFloat() * 0.25f : 0.32f + random.nextFloat() * 0.25f;
	}

	/**
	 * Un tick de caméra de (lacet, tangage) vers (cibleLacet, cibleTangage), d'au plus {@code vitesseMax}
	 * degrés. Renvoie {lacet, tangage}.
	 */
	public float[] pas(float lacet, float tangage, float cibleLacet, float cibleTangage, float vitesseMax) {
		float dl = Regard.ecart(lacet, cibleLacet);
		float dt = Math.clamp(cibleTangage, -90f, 90f) - tangage;
		float distance = (float) Math.sqrt(dl * dl + dt * dt);
		if (distance < 1e-4f) {
			return new float[] {lacet, tangage};
		}
		float pas = Math.clamp(distance * douceur, Math.min(PAS_MIN, distance), vitesseMax);
		float f = pas / distance;
		return new float[] {lacet + dl * f, Math.clamp(tangage + dt * f, -90f, 90f)};
	}

	public static boolean arrive(float lacet, float tangage, float cibleLacet, float cibleTangage) {
		return Math.abs(Regard.ecart(lacet, cibleLacet)) < ARRIVE && Math.abs(Math.clamp(cibleTangage, -90f, 90f) - tangage) < ARRIVE;
	}

	/**
	 * Un point au hasard dans la boîte (min, max), loin des bords (marge en fraction de la taille) : on
	 * clique quelque part sur la plante, pas toujours au centre exact.
	 */
	public double[] pointAuHasard(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double marge) {
		return new double[] {
				entre(minX, maxX, marge),
				entre(minY, maxY, marge),
				entre(minZ, maxZ, marge)};
	}

	private double entre(double a, double b, double marge) {
		double m = (b - a) * marge;
		return a + m + random.nextDouble() * (b - a - 2 * m);
	}
}

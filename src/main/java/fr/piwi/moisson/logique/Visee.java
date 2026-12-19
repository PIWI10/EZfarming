package fr.piwi.moisson.logique;

import java.util.random.RandomGenerator;

/**
 * Viser comme une main sur une souris : la caméra prend de la vitesse progressivement, file, puis freine
 * pour s'arrêter pile sur la cible (accélération bornée, sans à-coup ni dépassement), avec un geste un
 * peu différent à chaque fois, et jamais deux fois le même point du bloc.
 */
public final class Visee {
	/** Écart (en degrés) en dessous duquel on considère la visée faite. */
	public static final float ARRIVE = 1.5f;
	/** Pas minimal : on ne se traîne pas sur le dernier degré. */
	static final float PAS_MIN = 0.4f;

	/**
	 * La main sur la souris : le dernier pas de la caméra (degrés par tick), partagé par toutes les visées
	 * d'un joueur. Passer d'une visée à l'autre ne change donc pas brusquement la vitesse.
	 */
	public static final class Main {
		public float vLacet;
		public float vTangage;

		public void repos() {
			vLacet = 0;
			vTangage = 0;
		}
	}

	private final RandomGenerator random;
	private final Main main;
	/** Accélération du geste en cours (degrés par tick, par tick), tirée pour chaque geste. */
	private float accel = 3f;

	public Visee(RandomGenerator random) {
		this(random, new Main());
	}

	public Visee(RandomGenerator random, Main main) {
		this.random = random;
		this.main = main;
	}

	/** Un nouveau geste commence (nouvelle cible), la main au repos : une autre « main ». */
	public void nouveauGeste() {
		nouveauGeste(false);
	}

	/**
	 * {@code enchaine} : la plante d'à côté dans une rangée, un geste un peu plus vif. Dans tous les cas
	 * la main part de la vitesse qu'elle a (au repos après une pause, sur sa lancée sinon).
	 */
	public void nouveauGeste(boolean enchaine) {
		accel = enchaine ? 3.2f + random.nextFloat() * 1.6f : 2.2f + random.nextFloat() * 1.4f;
	}

	/**
	 * Un tick de caméra de (lacet, tangage) vers (cibleLacet, cibleTangage), d'au plus {@code vitesseMax}
	 * degrés. La vitesse change d'au plus {@code accel} par tick, et elle est toujours assez faible pour
	 * pouvoir freiner avant la cible. Renvoie {lacet, tangage}.
	 */
	public float[] pas(float lacet, float tangage, float cibleLacet, float cibleTangage, float vitesseMax) {
		float dl = Regard.ecart(lacet, cibleLacet);
		float dt = Math.clamp(cibleTangage, -90f, 90f) - tangage;
		float distance = (float) Math.sqrt(dl * dl + dt * dt);
		if (distance < 1e-4f) {
			main.repos();
			return new float[] {lacet, tangage};
		}
		// La vitesse qui permet encore de s'arrêter sur la cible en freinant de accel par tick.
		float freinage = accel * (float) (Math.sqrt(2.0 * distance / accel + 0.25) - 0.5);
		float voulue = Math.min(vitesseMax, Math.max(freinage, PAS_MIN));
		float dvl = dl / distance * voulue - main.vLacet;
		float dvt = dt / distance * voulue - main.vTangage;
		float dv = (float) Math.sqrt(dvl * dvl + dvt * dvt);
		if (dv > accel) {
			dvl *= accel / dv;
			dvt *= accel / dv;
		}
		main.vLacet += dvl;
		main.vTangage += dvt;
		float v = (float) Math.sqrt(main.vLacet * main.vLacet + main.vTangage * main.vTangage);
		if (v > vitesseMax) {
			main.vLacet *= vitesseMax / v;
			main.vTangage *= vitesseMax / v;
			v = vitesseMax;
		}
		if (v >= distance) {
			// Le dernier pas : pile sur la cible.
			main.vLacet = dl;
			main.vTangage = dt;
			return new float[] {lacet + dl, Math.clamp(tangage + dt, -90f, 90f)};
		}
		if (v < PAS_MIN) {
			// Jamais moins d'un pas utile (un pas plus petit que celui de la souris serait arrondi à rien).
			float f = Math.min(PAS_MIN, distance) / Math.max(v, 1e-4f);
			if (v < 1e-4f) {
				main.vLacet = dl / distance * Math.min(PAS_MIN, distance);
				main.vTangage = dt / distance * Math.min(PAS_MIN, distance);
			} else {
				main.vLacet *= f;
				main.vTangage *= f;
			}
		}
		return new float[] {lacet + main.vLacet, Math.clamp(tangage + main.vTangage, -90f, 90f)};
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

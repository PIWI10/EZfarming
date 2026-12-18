package fr.piwi.moisson.logique;

import java.util.random.RandomGenerator;

/**
 * La caméra quand il n'y a rien à faire (on attend la repousse) : elle glisse doucement vers un point pris
 * au hasard près de l'orientation de départ, s'y attarde, repart. Même principe que la caméra vivante
 * d'Hameçon (amplitude 0,75° par défaut, qu'il a jugée juste), sans jamais figer le joueur comme une
 * statue. Si le joueur bouge la souris, l'orientation de départ suit sa main.
 */
public final class RegardVivant {
	static final float PAS_MAX = 0.12f;
	static final float DOUCEUR = 0.12f;
	static final float ARRIVE = 0.05f;

	private final RandomGenerator random;
	private float baseLacet;
	private float baseTangage;
	private float ecartLacet;
	private float ecartTangage;
	private float cibleLacet;
	private float cibleTangage;
	private int tenir;
	private float dernierLacet;
	private float dernierTangage;

	public RegardVivant(RandomGenerator random) {
		this.random = random;
	}

	public void ancrer(float lacet, float tangage) {
		baseLacet = lacet;
		baseTangage = tangage;
		ecartLacet = ecartTangage = cibleLacet = cibleTangage = 0;
		tenir = 0;
		dernierLacet = lacet;
		dernierTangage = tangage;
	}

	/** Un tick : renvoie {lacet, tangage} à appliquer. */
	public float[] tick(float lacet, float tangage, double amplitude) {
		if (Math.abs(lacet - dernierLacet) > 0.01f || Math.abs(tangage - dernierTangage) > 0.01f) {
			baseLacet += lacet - dernierLacet;
			baseTangage += tangage - dernierTangage;
		}
		if (amplitude <= 0) {
			cibleLacet = cibleTangage = 0;
		} else if (Math.abs(cibleLacet - ecartLacet) < ARRIVE && Math.abs(cibleTangage - ecartTangage) < ARRIVE && --tenir <= 0) {
			float a = (float) amplitude;
			cibleLacet = (random.nextFloat() * 2 - 1) * a;
			cibleTangage = (random.nextFloat() * 2 - 1) * a / 2;
			tenir = 10 + random.nextInt(50);
		}
		ecartLacet += pas(cibleLacet - ecartLacet);
		ecartTangage += pas(cibleTangage - ecartTangage);
		dernierLacet = baseLacet + ecartLacet;
		dernierTangage = Math.clamp(baseTangage + ecartTangage, -90f, 90f);
		return new float[] {dernierLacet, dernierTangage};
	}

	private static float pas(float reste) {
		if (Math.abs(reste) < ARRIVE) {
			return reste;
		}
		float minimum = Math.min(Math.abs(reste), 0.02f);
		return Math.copySign(Math.clamp(Math.abs(reste * DOUCEUR), minimum, PAS_MAX), reste);
	}
}

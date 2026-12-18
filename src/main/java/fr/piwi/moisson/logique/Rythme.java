package fr.piwi.moisson.logique;

import java.util.random.RandomGenerator;

/**
 * Le temps entre deux gestes : une courbe en cloche centrée entre min et max (un humain n'est ni
 * toujours rapide ni uniformément aléatoire), et de temps en temps une petite hésitation, jamais une
 * pause (moins d'une demi-seconde).
 */
public final class Rythme {
	/** Chance qu'un geste soit suivi d'une hésitation. */
	static final double HESITATION = 0.08;
	static final int HESITATION_MIN = 3;
	static final int HESITATION_MAX = 8;

	private final RandomGenerator random;

	public Rythme(RandomGenerator random) {
		this.random = random;
	}

	/** Un délai en ticks entre min et max (bornes comprises), plus une éventuelle hésitation. */
	public int delai(int min, int max) {
		int d = cloche(min, max);
		if (random.nextDouble() < HESITATION) {
			d += HESITATION_MIN + random.nextInt(HESITATION_MAX - HESITATION_MIN + 1);
		}
		return d;
	}

	/** Centré sur le milieu, écart type d'un quart de l'intervalle, borné. */
	public int cloche(int min, int max) {
		if (max <= min) {
			return min;
		}
		double milieu = (min + max) / 2.0;
		double ecart = (max - min) / 4.0;
		return (int) Math.clamp(Math.round(milieu + random.nextGaussian() * ecart), min, max);
	}
}

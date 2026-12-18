package fr.piwi.moisson.logique;

/**
 * Angles de caméra, conventions de Minecraft : lacet (yaw) 0 = vers +Z (sud), 90 = vers −X ; tangage
 * (pitch) positif = vers le bas. La caméra tourne par petits pas, jamais d'un coup : un joueur qui vise une
 * plante puis la suivante.
 */
public final class Regard {
	private Regard() {
	}

	/** Lacet pour regarder dans la direction (dx, dz). */
	public static float lacet(double dx, double dz) {
		return (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
	}

	/** Tangage pour regarder un point décalé de (dx, dy, dz) depuis les yeux. */
	public static float tangage(double dx, double dy, double dz) {
		return (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
	}

	/** Écart signé le plus court de {@code de} vers {@code vers}, entre −180 et 180. */
	public static float ecart(float de, float vers) {
		float d = (vers - de) % 360f;
		if (d > 180f) {
			d -= 360f;
		} else if (d < -180f) {
			d += 360f;
		}
		return d;
	}

	/** Un pas de {@code actuel} vers {@code cible}, d'au plus {@code pasMax} degrés (par le plus court). */
	public static float approcher(float actuel, float cible, float pasMax) {
		float d = ecart(actuel, cible);
		if (Math.abs(d) <= pasMax) {
			return actuel + d;
		}
		return actuel + Math.copySign(pasMax, d);
	}

	/** Le tangage reste entre −90 et 90. */
	public static float approcherTangage(float actuel, float cible, float pasMax) {
		float c = Math.clamp(cible, -90f, 90f);
		float d = c - actuel;
		if (Math.abs(d) <= pasMax) {
			return c;
		}
		return actuel + Math.copySign(pasMax, d);
	}
}

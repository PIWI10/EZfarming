package fr.piwi.moisson.logique;

/**
 * Les arrêts de sécurité, à partir de ce qu'on observe du joueur à chaque tick : rien de Minecraft ici.
 * Le premier qui s'applique gagne (la mort avant les dégâts, etc.).
 */
public final class Garde {
	/** Au-delà de ce déplacement en un tick (en blocs), c'est une téléportation, pas un pas. */
	public static final double SAUT_TELEPORTATION = 4.0;

	/** Ce que la garde regarde, rempli par la session à chaque tick. */
	public static final class Etat {
		public boolean mort;
		/** Vie + absorption, en demi-cœurs. */
		public float vie;
		/** La vie a baissé, ou le joueur vient d'être touché, depuis le tick précédent. */
		public boolean touche;
		/** Distance (en blocs) du monstre le plus proche, MAX_VALUE s'il n'y en a pas. */
		public double monstre = Double.MAX_VALUE;
		/** Déplacement depuis le tick précédent, en blocs. */
		public double deplacement;
		public boolean mondeChange;
	}

	/** Les réglages utiles à la garde. */
	public record Reglages(boolean arretDegats, int vieMin, int rayonMonstres, boolean arretTeleportation) {
	}

	private Garde() {
	}

	/** La raison de s'arrêter maintenant, null s'il n'y en a pas. */
	public static Raison verifier(Etat e, Reglages r) {
		if (e.mort) {
			return Raison.MORT;
		}
		// Un autre monde : toujours, quel que soit le réglage (la zone et les cibles n'y veulent plus rien dire).
		if (e.mondeChange || r.arretTeleportation() && e.deplacement > SAUT_TELEPORTATION) {
			return Raison.TELEPORTATION;
		}
		if (r.vieMin() > 0 && e.vie <= r.vieMin()) {
			return Raison.VIE;
		}
		if (r.arretDegats() && e.touche) {
			return Raison.DEGATS;
		}
		if (r.rayonMonstres() > 0 && e.monstre <= r.rayonMonstres()) {
			return Raison.MONSTRE;
		}
		return null;
	}
}

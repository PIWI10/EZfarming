package fr.piwi.moisson.logique;

/**
 * Une chose à faire dans la ferme. Pour un bloc, (x, y, z) est son coin (coordonnées entières) ; pour un
 * objet au sol, sa position exacte. {@code cle} distingue deux tâches au même endroit (l'identifiant de
 * l'objet au sol, ou la position du bloc). (nx, nz), si non nul, est le côté d'où il faut agir : le joueur
 * doit se tenir de ce côté du bloc (une cabosse de cacao se vise depuis l'extérieur, pas à travers le tronc).
 */
public record Tache(Genre genre, double x, double y, double z, long cle, int nx, int nz) {
	public Tache(Genre genre, double x, double y, double z, long cle) {
		this(genre, x, y, z, cle, 0, 0);
	}

	/** Dans l'ordre où on les fait quand plusieurs sont à portée. */
	public enum Genre {
		/** Semer sur la case qu'on vient de récolter. */
		REPLANTER,
		/** Casser une plante mûre (blé, verrues, cacao, canne, cactus, bambou, melon, citrouille). */
		RECOLTER,
		/** Clic droit sur un buisson de baies mûr : on cueille sans casser. */
		CUEILLIR,
		/** Poudre d'os sur une plante qui pousse encore. */
		ENGRAIS,
		/** Aller sur un objet tombé pour le ramasser (pas de clic : on marche dessus). */
		RAMASSER;

		public boolean surUnBloc() {
			return this != RAMASSER;
		}
	}

	public static Tache bloc(Genre genre, int x, int y, int z) {
		return new Tache(genre, x, y, z, cleBloc(x, y, z));
	}

	/** Une tâche sur un bloc qu'on doit faire depuis le côté (nx, nz). */
	public static Tache bloc(Genre genre, int x, int y, int z, int nx, int nz) {
		return new Tache(genre, x, y, z, cleBloc(x, y, z), nx, nz);
	}

	public static long cleBloc(int x, int y, int z) {
		return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
	}

	public int bx() {
		return (int) Math.floor(x);
	}

	public int by() {
		return (int) Math.floor(y);
	}

	public int bz() {
		return (int) Math.floor(z);
	}
}

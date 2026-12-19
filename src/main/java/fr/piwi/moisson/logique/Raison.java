package fr.piwi.moisson.logique;

/** Pourquoi la ferme auto s'est arrêtée. La clé de traduction porte le message (avec le nombre de récoltes). */
public enum Raison {
	MANUEL("moisson.off", false),
	INVENTAIRE("moisson.stop.inventaire", true),
	DEGATS("moisson.stop.degats", true),
	VIE("moisson.stop.vie", true),
	MONSTRE("moisson.stop.monstre", true),
	TELEPORTATION("moisson.stop.teleportation", true),
	MORT("moisson.stop.mort", true),
	DECONNEXION("moisson.stop.deconnexion", false),
	GRAINES("moisson.stop.graines", true),
	FINI("moisson.stop.fini", true),
	/** Ligne droite : arrivé au bout de la rangée. */
	LIGNE("moisson.stop.ligne", true),
	/** Un rangement a raté et la shulker n'a pas pu être reprise : on s'arrête là, sans l'abandonner. */
	SHULKER("moisson.stop.shulker", true);

	private final String cle;
	private final boolean prevenir;

	Raison(String cle, boolean prevenir) {
		this.cle = cle;
		this.prevenir = prevenir;
	}

	public String cle() {
		return cle;
	}

	/** Arrêt tout seul : son et notification (pas pour un arrêt demandé ou une déconnexion). */
	public boolean prevenir() {
		return prevenir;
	}
}

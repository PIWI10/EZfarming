package fr.piwi.moisson.logique;

/**
 * Vider la récolte dans une shulker de l'inventaire quand il est plein. En vanilla, on ne remplit pas une
 * shulker depuis l'inventaire : on fait comme un joueur, et chaque étape attend que le serveur l'ait
 * confirmée (shulker en main, bloc posé, coffre ouvert, bloc cassé, shulker ramassée).
 *
 * PRENDRE → POSER → OUVRIR → TRANSFERER → FERMER → CASSER → RAMASSER → FINI. Un échec après la pose fait
 * quand même fermer, casser et ramasser : la shulker ne reste jamais par terre. La visée (douce, au rayon)
 * est faite par l'adaptateur : ici on ne fait que donner l'ordre et attendre l'effet.
 */
public final class Dechargement {
	public enum Etape { PRENDRE, POSER, OUVRIR, TRANSFERER, FERMER, CASSER, RAMASSER, FINI, ECHEC }

	public enum Ordre { RIEN, PRENDRE_SHULKER, POSER, OUVRIR, TRANSFERER, FERMER, CASSER, APPROCHER }

	/** Ce que le client voit pendant le rangement. */
	public static final class Vue {
		public boolean shulkerEnMain;
		public boolean blocPose;
		public boolean menuOuvert;
		/** Encore de la récolte à mettre dans la shulker, et de la place pour elle. */
		public boolean resteATransferer;
		public boolean shulkerRamassee;
		/** Une case libre dans l'inventaire pour reprendre la shulker. */
		public boolean placeLibre = true;
	}

	static final int MAX_PRENDRE = 20;
	/** Viser prend du temps (geste humain) : on laisse 4 s pour poser, 3 s pour ouvrir. */
	static final int MAX_POSER = 80;
	/** Le bloc doit rester posé ce nombre de ticks (un terrain protégé l'enlève aussitôt). */
	static final int POSE_CONFIRMEE = 4;
	static final int MAX_OUVRIR = 60;
	/** Un shift-clic tous les 4 ticks, comme une main pressée mais pas une machine. */
	static final int INTERVALLE_TRANSFERT = 4;
	static final int MAX_TRANSFERER = 27 * INTERVALLE_TRANSFERT + 60;
	static final int MAX_CASSER = 300;
	/** Le ramassage se fait tout seul si la shulker tombe à portée ; sinon on va la chercher. */
	static final int ATTENTE_RAMASSAGE = 15;
	static final int MAX_RAMASSER = 160;

	private Etape etape = Etape.PRENDRE;
	private int ticks;
	private int poseVue;
	private Etape echecA;
	private boolean blocDansLeMonde;

	public Ordre tick(Vue v) {
		ticks++;
		switch (etape) {
			case PRENDRE -> {
				if (v.shulkerEnMain) {
					return passer(Etape.POSER, Ordre.POSER);
				}
				if (ticks > MAX_PRENDRE) {
					return finir(Etape.ECHEC);
				}
				return ticks == 1 ? Ordre.PRENDRE_SHULKER : Ordre.RIEN;
			}
			case POSER -> {
				if (v.blocPose) {
					blocDansLeMonde = true;
					if (++poseVue >= POSE_CONFIRMEE) {
						return passer(Etape.OUVRIR, Ordre.OUVRIR);
					}
					return Ordre.RIEN;
				}
				if (blocDansLeMonde) {
					// Posé puis retiré par le serveur : terrain protégé.
					blocDansLeMonde = false;
					echecA = Etape.POSER;
					return finir(Etape.ECHEC);
				}
				if (ticks > MAX_POSER) {
					echecA = Etape.POSER;
					return finir(Etape.ECHEC);
				}
				return Ordre.POSER;
			}
			case OUVRIR -> {
				if (v.menuOuvert) {
					return passer(Etape.TRANSFERER, Ordre.TRANSFERER);
				}
				if (ticks > MAX_OUVRIR) {
					return recuperer();
				}
				return Ordre.OUVRIR;
			}
			case TRANSFERER -> {
				if (!v.menuOuvert) {
					return passer(Etape.CASSER, Ordre.CASSER);
				}
				if (!v.resteATransferer) {
					return passer(Etape.FERMER, Ordre.FERMER);
				}
				if (ticks > MAX_TRANSFERER) {
					return recuperer();
				}
				return ticks % INTERVALLE_TRANSFERT == 0 ? Ordre.TRANSFERER : Ordre.RIEN;
			}
			case FERMER -> {
				if (!v.menuOuvert) {
					return passer(Etape.CASSER, Ordre.CASSER);
				}
				return ticks > 10 ? Ordre.FERMER : Ordre.RIEN;
			}
			case CASSER -> {
				if (!v.blocPose) {
					blocDansLeMonde = false;
					etape = Etape.RAMASSER;
					ticks = 0;
					return Ordre.RIEN;
				}
				if (!v.placeLibre) {
					// Cassée maintenant, elle ne rentrerait pas dans l'inventaire et disparaîtrait au bout de cinq
					// minutes avec tout ce qu'elle contient. Posée, elle ne craint rien : on la laisse.
					echecA = Etape.CASSER;
					return finir(Etape.ECHEC);
				}
				if (ticks > MAX_CASSER) {
					if (echecA == null) {
						echecA = Etape.CASSER;
					}
					return finir(Etape.ECHEC);
				}
				return Ordre.CASSER;
			}
			case RAMASSER -> {
				if (v.shulkerRamassee) {
					return finir(echecA == null ? Etape.FINI : Etape.ECHEC);
				}
				if (ticks > MAX_RAMASSER) {
					if (echecA == null) {
						echecA = Etape.RAMASSER;
					}
					return finir(Etape.ECHEC);
				}
				return ticks > ATTENTE_RAMASSAGE ? Ordre.APPROCHER : Ordre.RIEN;
			}
			default -> {
				return Ordre.RIEN;
			}
		}
	}

	private Ordre passer(Etape suivante, Ordre ordre) {
		etape = suivante;
		ticks = 0;
		return ordre;
	}

	private Ordre finir(Etape fin) {
		etape = fin;
		ticks = 0;
		return Ordre.RIEN;
	}

	/** Échec avec la shulker posée : on ferme, on casse et on ramasse quand même. */
	private Ordre recuperer() {
		if (echecA == null) {
			echecA = etape;
		}
		return passer(Etape.FERMER, Ordre.FERMER);
	}

	public Etape etape() {
		return etape;
	}

	public boolean termine() {
		return etape == Etape.FINI || etape == Etape.ECHEC;
	}

	public boolean reussi() {
		return etape == Etape.FINI;
	}

	/** Où ça a raté (null si tout va bien). */
	public Etape echecA() {
		return echecA;
	}

	/** La shulker est (peut-être) encore posée dans le monde. */
	public boolean blocDansLeMonde() {
		return blocDansLeMonde;
	}
}

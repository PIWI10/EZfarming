package fr.piwi.moisson;

/** Ce que coûte le mod, mesuré pendant qu'il travaille (de quoi répondre à « est-ce lui qui fait ramer ? »). */
public final class Perf {
	public static final Perf TICK = new Perf();
	public static final Perf HUD = new Perf();

	private long somme;
	private long max;
	private long nombre;

	private Perf() {
	}

	synchronized void ajouter(long ns) {
		somme += ns;
		max = Math.max(max, ns);
		nombre++;
	}

	/** Repart de zéro (pour mesurer un moment précis). */
	public synchronized void remettreAZero() {
		somme = 0;
		max = 0;
		nombre = 0;
	}

	public synchronized long nombre() {
		return nombre;
	}

	public synchronized double moyenneMs() {
		return nombre == 0 ? 0 : somme / 1e6 / nombre;
	}

	public synchronized double maxMs() {
		return max / 1e6;
	}
}

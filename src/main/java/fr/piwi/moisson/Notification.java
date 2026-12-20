package fr.piwi.moisson;

import java.io.IOException;
import java.util.Locale;

/** Notification sur le bureau quand la ferme s'arrête toute seule (le jeu tourne souvent en arrière-plan). */
final class Notification {
	private Notification() {
	}

	static void bureau(String titre, String texte) {
		if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux")) {
			return;
		}
		try {
			new ProcessBuilder("notify-send", "--app-name=EZfarming", "--icon=minecraft", titre, texte)
					.redirectOutput(ProcessBuilder.Redirect.DISCARD)
					.redirectError(ProcessBuilder.Redirect.DISCARD)
					.start();
		} catch (IOException e) {
			MoissonClient.LOGGER.debug("notify-send indisponible", e);
		}
	}
}

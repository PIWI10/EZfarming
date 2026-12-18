package fr.piwi.moisson;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Écritures sur disque hors du thread de rendu (un seul thread, dans l'ordre) : le journal des sessions
 * et l'état lu par le widget du bureau. Une écriture qui échoue est notée dans le log, jamais bloquante.
 */
public final class Fichiers {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
	private static final ExecutorService ECRIVAIN = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "moisson-fichiers");
		t.setDaemon(true);
		return t;
	});

	/** Pour les tests en jeu : ne pas écrire l'état là où le vrai widget le lit. */
	public static Path etatForce;

	private Fichiers() {
	}

	/** $XDG_RUNTIME_DIR/moisson/etat.json (en mémoire, effacé au redémarrage), sinon dans le dossier du jeu. */
	public static Path etat(Path dossierJeu) {
		if (etatForce != null) {
			return etatForce;
		}
		String runtime = System.getenv("XDG_RUNTIME_DIR");
		Path dossier = runtime != null && !runtime.isBlank() ? Path.of(runtime, "moisson") : dossierJeu.resolve("moisson");
		return dossier.resolve("etat.json");
	}

	public static Path journal(Path dossierJeu) {
		return dossierJeu.resolve("moisson").resolve("sessions.jsonl");
	}

	/** Remplace le fichier d'un coup (fichier temporaire + renommage) : le widget ne lit jamais un demi-fichier. */
	static void ecrireEtat(Path fichier, Object contenu) {
		String json = GSON.toJson(contenu);
		ECRIVAIN.execute(() -> {
			try {
				Files.createDirectories(fichier.getParent());
				Path tmp = fichier.resolveSibling(fichier.getFileName() + ".tmp");
				Files.writeString(tmp, json, StandardCharsets.UTF_8);
				Files.move(tmp, fichier, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (IOException e) {
				MoissonClient.LOGGER.debug("État non écrit ({})", fichier, e);
			}
		});
	}

	/** Ajoute une ligne JSON au journal des sessions. */
	static void ajouterAuJournal(Path fichier, Object ligne) {
		String json = GSON.toJson(ligne) + "\n";
		ECRIVAIN.execute(() -> {
			try {
				Files.createDirectories(fichier.getParent());
				Files.writeString(fichier, json, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
			} catch (IOException e) {
				MoissonClient.LOGGER.warn("Journal des sessions non écrit ({})", fichier, e);
			}
		});
	}

	/** Lance une tâche lente (notify-send...) sans bloquer le jeu. */
	static void plusTard(Runnable tache) {
		ECRIVAIN.execute(tache);
	}

	/** À la fermeture du jeu : laisse finir les écritures en cours (2 s au plus). */
	static void terminer() {
		ECRIVAIN.shutdown();
		try {
			ECRIVAIN.awaitTermination(2, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** Pour les tests : attend que tout ce qui a été demandé soit écrit. */
	public static void attendreEcritures() {
		try {
			ECRIVAIN.submit(() -> { }).get(5, TimeUnit.SECONDS);
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}
}

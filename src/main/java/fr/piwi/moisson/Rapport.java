package fr.piwi.moisson;

import fr.piwi.moisson.logique.Raison;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Ce qui sort du mod vers le disque : une ligne de journal par session, et l'état pour le widget. */
final class Rapport {
	private Rapport() {
	}

	/** Une ligne de moisson/sessions.jsonl. */
	record Session(String debut, String fin, long dureeS, String serveur, String minecraft, String mod,
			int recoltes, int replantees, int nonConfirmees, int recoltesRefusees, int cueillies, int engrais,
			long recoltesParHeure, String raison, int shulkersRemplis, Map<String, Integer> butin) {
	}

	/** Le contenu de etat.json, lu par le widget du bureau. */
	record Etat(int version, boolean actif, long maj, long debut, String serveur, String etat,
			int recoltes, int replantees, int aResemer, int nonConfirmees, int recoltesRefusees, int cueillies,
			int engrais, long recoltesParHeure, String raison, String message, int shulkersRemplis, List<Ligne> butin) {
	}

	record Ligne(String id, String nom, int n) {
	}

	static String date(long epochMs) {
		return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), ZoneId.systemDefault()).truncatedTo(ChronoUnit.SECONDS).toString();
	}

	static long parHeure(int n, long dureeMs) {
		return dureeMs < 60_000 ? 0 : Math.round(n * 3_600_000.0 / dureeMs);
	}

	static Map<String, Integer> butinParId(Map<Item, Integer> butin) {
		Map<String, Integer> parId = new LinkedHashMap<>();
		butin.forEach((item, n) -> parId.put(BuiltInRegistries.ITEM.getKey(item).toString(), n));
		return parId;
	}

	static List<Ligne> butinLisible(Map<Item, Integer> butin) {
		List<Ligne> lignes = new ArrayList<>();
		butin.entrySet().stream()
				.sorted(Map.Entry.<Item, Integer>comparingByValue().reversed())
				.forEach(e -> lignes.add(new Ligne(BuiltInRegistries.ITEM.getKey(e.getKey()).toString(),
						new ItemStack(e.getKey()).getHoverName().getString(), e.getValue())));
		return lignes;
	}

	static String raison(Raison raison) {
		return raison == null ? null : raison.name();
	}
}

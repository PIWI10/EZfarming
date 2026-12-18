package fr.piwi.moisson;

import com.google.gson.JsonObject;
import fr.piwi.moisson.logique.Raison;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Les traductions : mêmes clés en français et en anglais, mêmes paramètres, rien d'oublié dans le code. */
class LangueTest {
	private static JsonObject langue(String code) throws IOException {
		try (InputStream in = LangueTest.class.getResourceAsStream("/assets/moisson/lang/" + code + ".json")) {
			assertNotNull(in, code + ".json manque");
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	private static int parametres(String texte) {
		return (int) Pattern.compile("%s").matcher(texte).results().count();
	}

	@Test
	void francaisEtAnglaisPareils() throws IOException {
		JsonObject fr = langue("fr_fr");
		JsonObject en = langue("en_us");
		assertEquals(new TreeSet<>(fr.keySet()), new TreeSet<>(en.keySet()), "clés différentes");
		for (String cle : fr.keySet()) {
			assertEquals(parametres(fr.get(cle).getAsString()), parametres(en.get(cle).getAsString()), "paramètres de " + cle);
		}
	}

	@Test
	void chaqueCleDuCodeExiste() throws IOException {
		JsonObject fr = langue("fr_fr");
		Set<String> cles = new TreeSet<>();
		Pattern translatable = Pattern.compile("translatable\\(\"(moisson\\.[a-z_.A-Z]+)\"");
		Pattern reglage = Pattern.compile("t\\(\"([a-zA-Z.]+)\"\\)");
		try (Stream<Path> fichiers = Files.walk(Path.of("src/main/java"))) {
			for (Path f : fichiers.filter(p -> p.toString().endsWith(".java")).toList()) {
				String code = Files.readString(f);
				Matcher m = translatable.matcher(code);
				while (m.find()) {
					// "moisson.config." + cle : un préfixe, pas une clé.
					if (!m.group(1).endsWith(".")) {
						cles.add(m.group(1));
					}
				}
				if (f.endsWith("EcranReglages.java")) {
					Matcher r = reglage.matcher(code);
					while (r.find()) {
						cles.add("moisson.config." + r.group(1));
					}
				}
			}
		}
		// Les états du panneau et les raisons d'arrêt sont construits : on les liste.
		for (String etat : new String[] {"marche", "recolte", "seme", "pause", "range", "attend"}) {
			cles.add("moisson.etat." + etat);
		}
		for (Raison r : Raison.values()) {
			cles.add(r.cle());
		}
		assertTrue(cles.size() > 50, "trop peu de clés trouvées : " + cles.size());
		for (String cle : cles) {
			assertTrue(fr.has(cle), "clé absente des traductions : " + cle);
		}
	}
}

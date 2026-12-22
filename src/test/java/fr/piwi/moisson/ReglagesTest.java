package fr.piwi.moisson;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Le texte de config/moisson.json : faute de frappe, valeurs absurdes. */
class ReglagesTest {
	@Test
	void uneFauteDeFrappeOuUnFichierVideNeDonnentPasDeReglages() {
		assertNull(MoissonConfig.depuis("{\"rayon\": 12,, }"));
		assertNull(MoissonConfig.depuis("{\"rayon\": \"beaucoup\"}"));
		assertNull(MoissonConfig.depuis(""));
	}

	@Test
	void lesValeursAbsurdesReprennentUneValeurUtilisable() {
		MoissonConfig c = MoissonConfig.depuis("{\"portee\": NaN, \"amplitudeCamera\": Infinity, \"rayon\": 9999, \"delaiMin\": 30, \"delaiMax\": 2}");
		assertNotNull(c);
		assertEquals(new MoissonConfig().portee, c.portee);
		assertEquals(64, c.rayon);
		assertEquals(30, c.delaiMax);
		assertNotNull(c.versJson(), "s'écrit sans planter");
	}

	@Test
	void leTexteDUneNotificationNEstPasDuBalisage() {
		assertEquals("a &lt;b&gt; &amp; c", Notification.sansBalise("a <b> & c"));
	}
}

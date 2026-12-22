package fr.piwi.moisson.logique;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RegardEtGardeTest {
	@Test
	void conventionsDeMinecraft() {
		assertEquals(0, Regard.lacet(0, 1), 1e-4, "vers +Z = 0");
		assertEquals(90, Math.floorMod(Math.round(Regard.lacet(-1, 0)), 360), "vers −X = 90");
		assertEquals(90, Regard.tangage(0, -1, 0), 1e-4, "vers le bas = 90");
		assertEquals(-45, Regard.tangage(1, 1, 0), 1e-4);
	}

	@Test
	void ecartLePlusCourt() {
		assertEquals(20, Regard.ecart(350, 10), 1e-4);
		assertEquals(-20, Regard.ecart(10, 350), 1e-4);
		assertEquals(0, Regard.ecart(-90, 270), 1e-4);
	}

	@Test
	void approcheParPetitsPas() {
		assertEquals(25, Regard.approcher(0, 90, 25), 1e-4);
		assertEquals(90, Regard.approcher(80, 90, 25), 1e-4);
		assertEquals(-25, Regard.approcher(0, -170, 25), 1e-4);
		assertEquals(90, Regard.approcherTangage(85, 120, 25), 1e-4, "jamais au-delà de 90");
	}

	private static Garde.Reglages reglages() {
		return new Garde.Reglages(true, 6, 8, true);
	}

	@Test
	void rienASignaler() {
		Garde.Etat e = new Garde.Etat();
		e.vie = 20;
		e.deplacement = 0.2;
		assertNull(Garde.verifier(e, reglages()));
	}

	@Test
	void chaqueArret() {
		Garde.Etat e = new Garde.Etat();
		e.vie = 20;
		e.touche = true;
		assertEquals(Raison.DEGATS, Garde.verifier(e, reglages()));
		e.touche = false;
		e.vie = 6;
		assertEquals(Raison.VIE, Garde.verifier(e, reglages()));
		e.vie = 20;
		e.monstre = 7.5;
		assertEquals(Raison.MONSTRE, Garde.verifier(e, reglages()));
		e.monstre = Double.MAX_VALUE;
		e.deplacement = 10;
		assertEquals(Raison.TELEPORTATION, Garde.verifier(e, reglages()));
		e.deplacement = 0;
		e.mondeChange = true;
		assertEquals(Raison.TELEPORTATION, Garde.verifier(e, reglages()));
		e.mort = true;
		assertEquals(Raison.MORT, Garde.verifier(e, reglages()), "la mort passe avant tout");
	}

	@Test
	void arretsCoupes() {
		Garde.Etat e = new Garde.Etat();
		e.vie = 2;
		e.touche = true;
		e.monstre = 1;
		e.deplacement = 50;
		assertNull(Garde.verifier(e, new Garde.Reglages(false, 0, 0, false)));
	}

	/** Le réglage « téléportation » ne couvre que les déplacements : un autre monde arrête toujours. */
	@Test
	void unAutreMondeArreteToujours() {
		Garde.Etat e = new Garde.Etat();
		e.vie = 20;
		Garde.Reglages sans = new Garde.Reglages(false, 0, 0, false);
		e.deplacement = 100;
		org.junit.jupiter.api.Assertions.assertNull(Garde.verifier(e, sans));
		e.mondeChange = true;
		assertEquals(Raison.TELEPORTATION, Garde.verifier(e, sans));
	}
}

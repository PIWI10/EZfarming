package fr.piwi.moisson.logique;

import fr.piwi.moisson.logique.Dechargement.Etape;
import fr.piwi.moisson.logique.Dechargement.Ordre;
import fr.piwi.moisson.logique.Dechargement.Vue;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le rangement de la récolte dans une shulker, étape par étape, avec un « monde » simulé. */
class DechargementTest {
	private final Dechargement d = new Dechargement();
	private final Vue v = new Vue();
	private final List<Ordre> ordres = new ArrayList<>();

	/** Un monde qui obéit, avec un peu de retard (la visée prend quelques ticks). */
	private void monde(int recolteARanger, int ticksPourCasser, int retardVisee, boolean ramassable) {
		int[] reste = {recolteARanger};
		int[] coups = {0};
		int[] vise = {0};
		for (int t = 0; t < 3000 && !d.termine(); t++) {
			v.resteATransferer = v.menuOuvert && reste[0] > 0;
			Ordre o = d.tick(v);
			ordres.add(o);
			switch (o) {
				case PRENDRE_SHULKER -> v.shulkerEnMain = true;
				case POSER -> {
					if (++vise[0] > retardVisee) {
						v.blocPose = true;
						v.shulkerEnMain = false;
						vise[0] = 0;
					}
				}
				case OUVRIR -> {
					if (++vise[0] > retardVisee) {
						v.menuOuvert = true;
						vise[0] = 0;
					}
				}
				case TRANSFERER -> reste[0]--;
				case FERMER -> v.menuOuvert = false;
				case CASSER -> {
					if (++coups[0] >= ticksPourCasser) {
						v.blocPose = false;
						v.shulkerRamassee = ramassable;
					}
				}
				case APPROCHER, RIEN -> {
				}
			}
		}
	}

	@Test
	void toutSePasseBien() {
		monde(10, 60, 8, true);
		assertTrue(d.reussi(), "étape " + d.etape() + ", échec à " + d.echecA());
		assertNull(d.echecA());
		assertEquals(10, ordres.stream().filter(o -> o == Ordre.TRANSFERER).count());
		assertFalse(d.blocDansLeMonde());
	}

	@Test
	void transfertsEspaces() {
		monde(6, 10, 3, true);
		int dernier = -100;
		for (int i = 0; i < ordres.size(); i++) {
			if (ordres.get(i) == Ordre.TRANSFERER) {
				assertTrue(i - dernier >= Dechargement.INTERVALLE_TRANSFERT, "transferts trop rapprochés");
				dernier = i;
			}
		}
	}

	@Test
	void pasDeShulkerEnMain() {
		for (int i = 0; i < 100 && !d.termine(); i++) {
			d.tick(v);
		}
		assertEquals(Etape.ECHEC, d.etape());
		assertFalse(d.blocDansLeMonde());
	}

	@Test
	void terrainProtegeEnleveLaShulker() {
		v.shulkerEnMain = true;
		d.tick(v);
		v.blocPose = true;
		d.tick(v);
		v.blocPose = false;
		for (int i = 0; i < 10 && !d.termine(); i++) {
			d.tick(v);
		}
		assertEquals(Etape.ECHEC, d.etape());
		assertEquals(Etape.POSER, d.echecA());
	}

	@Test
	void coffreQuiNeSOuvrePasEstQuandMemeRecupere() {
		v.shulkerEnMain = true;
		d.tick(v);
		v.blocPose = true;
		v.shulkerEnMain = false;
		boolean casse = false;
		for (int i = 0; i < 1000 && !d.termine(); i++) {
			Ordre o = d.tick(v);
			if (o == Ordre.CASSER) {
				casse = true;
				v.blocPose = false;
				v.shulkerRamassee = true;
			}
		}
		assertTrue(casse, "la shulker n'a pas été cassée");
		assertEquals(Etape.ECHEC, d.etape());
		assertEquals(Etape.OUVRIR, d.echecA());
	}

	@Test
	void shulkerJamaisRamasseeFinitEnEchec() {
		monde(3, 10, 2, false);
		assertEquals(Etape.ECHEC, d.etape());
		assertEquals(Etape.RAMASSER, d.echecA());
		assertTrue(ordres.contains(Ordre.APPROCHER), "n'est pas allé la chercher");
	}

	/** Plus une case libre au moment de la reprendre : elle reste posée au lieu de tomber par terre. */
	@Test
	void sacPleinLaShulkerRestePosee() {
		v.shulkerEnMain = true;
		d.tick(v);
		v.shulkerEnMain = false;
		v.blocPose = true;
		for (int i = 0; i < 400 && !d.termine(); i++) {
			Ordre o = d.tick(v);
			if (o == Ordre.OUVRIR) {
				v.menuOuvert = true;
			} else if (o == Ordre.FERMER) {
				v.menuOuvert = false;
				v.placeLibre = false;
			}
		}
		assertEquals(Etape.ECHEC, d.etape());
		assertEquals(Etape.CASSER, d.echecA());
		assertTrue(d.blocDansLeMonde());
	}
}

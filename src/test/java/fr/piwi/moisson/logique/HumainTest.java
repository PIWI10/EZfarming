package fr.piwi.moisson.logique;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ce qui rend le geste humain : visée progressive, rythme en cloche, caméra vivante, rangées, chemins lissés. */
class HumainTest {
	@Test
	void viseeSansACoupNiDepassement() {
		for (boolean enchaine : new boolean[] {false, true}) {
			Visee v = new Visee(new Random(1));
			v.nouveauGeste(enchaine);
			float l = 0;
			float t = 0;
			float[] vitesse = {0, 0};
			float reste = (float) Math.hypot(120, 40);
			float pasMax = 0;
			int ticks = 0;
			while (reste > 0.01f && ticks < 200) {
				float[] r = v.pas(l, t, 120, 40, 22);
				float[] pas = {Regard.ecart(l, r[0]), r[1] - t};
				float norme = (float) Math.hypot(pas[0], pas[1]);
				float acc = (float) Math.hypot(pas[0] - vitesse[0], pas[1] - vitesse[1]);
				assertTrue(norme <= 22.001f, "pas de " + norme + "°");
				// La vitesse ne change que progressivement (au plus 4,8° par tick d'un tick à l'autre) : pas d'à-coup.
				assertTrue(acc <= 4.81f, "à-coup de " + acc + "° au tick " + ticks);
				l = r[0];
				t = r[1];
				float d = (float) Math.hypot(Regard.ecart(l, 120), 40 - t);
				// Jamais de dépassement : on se rapproche à chaque tick.
				assertTrue(d < reste, "s'éloigne : " + reste + " → " + d);
				reste = d;
				vitesse = pas;
				pasMax = Math.max(pasMax, norme);
				ticks++;
			}
			assertTrue(Visee.arrive(l, t, 120, 40), "jamais arrivé");
			assertTrue(reste < 0.01f, "pas pile sur la cible : " + reste + "°");
			assertTrue(pasMax > 10, "trop lent : " + pasMax + "° par tick au plus");
			assertTrue(ticks >= 8 && ticks <= 30, ticks + " ticks pour 126°");
		}
	}

	@Test
	void viseeDemarreEnDouceur() {
		Visee v = new Visee(new Random(6));
		v.nouveauGeste();
		float[] r = v.pas(0, 0, 90, 0, 22);
		assertTrue(r[0] <= 3.61f, "premier pas de " + r[0] + "°");
		float[] r2 = v.pas(r[0], 0, 90, 0, 22);
		assertTrue(r2[0] - r[0] > r[0], "n'accélère pas : " + r[0] + " puis " + (r2[0] - r[0]));
	}

	@Test
	void viseeParLePlusCourt() {
		Visee v = new Visee(new Random(2));
		float[] r = v.pas(170, 0, -170, 0, 25);
		assertTrue(r[0] > 170, "tourne dans le mauvais sens : " + r[0]);
	}

	@Test
	void deuxGestesNeSeRessemblentPas() {
		Set<Integer> durees = new HashSet<>();
		Random random = new Random(3);
		Visee v = new Visee(random);
		for (int essai = 0; essai < 20; essai++) {
			v.nouveauGeste();
			float l = 0;
			float t = 0;
			int ticks = 0;
			while (!Visee.arrive(l, t, 90, 30)) {
				float[] r = v.pas(l, t, 90, 30, 25);
				l = r[0];
				t = r[1];
				ticks++;
			}
			durees.add(ticks);
		}
		assertTrue(durees.size() >= 3, "toujours le même geste : " + durees);
	}

	@Test
	void pointsDeViseeVariesEtLoinDesBords() {
		Visee v = new Visee(new Random(4));
		Set<String> vus = new HashSet<>();
		for (int i = 0; i < 200; i++) {
			double[] p = v.pointAuHasard(10, 64, 20, 11, 64.9375, 21, 0.2);
			assertTrue(p[0] >= 10.2 && p[0] <= 10.8 && p[2] >= 20.2 && p[2] <= 20.8, "trop près du bord : " + p[0] + ", " + p[2]);
			assertTrue(p[1] >= 64 && p[1] <= 64.9375);
			vus.add(String.format("%.4f,%.4f,%.4f", p[0], p[1], p[2]));
		}
		assertEquals(200, vus.size(), "un point de visée revient");
	}

	@Test
	void rythmeEnClocheSansPause() {
		Rythme r = new Rythme(new Random(5));
		int[] compte = new int[40];
		double somme = 0;
		int n = 20_000;
		int hesitations = 0;
		for (int i = 0; i < n; i++) {
			int d = r.delai(2, 6);
			assertTrue(d >= 2 && d <= 6 + Rythme.HESITATION_MAX, "délai " + d);
			assertTrue(d < 20, "une pause : " + d + " ticks");
			if (d > 6) {
				hesitations++;
			}
			compte[d]++;
			somme += d;
		}
		assertTrue(compte[4] > compte[2] && compte[4] > compte[6], "pas en cloche : " + compte[2] + " / " + compte[4] + " / " + compte[6]);
		assertTrue(hesitations > n * 0.03 && hesitations < n * 0.15, hesitations + " hésitations");
		assertTrue(Math.abs(somme / n - 4.4) < 0.4, "moyenne " + somme / n);
	}

	@Test
	void cameraVivanteResteDansLAmplitude() {
		RegardVivant r = new RegardVivant(new Random(6));
		r.ancrer(45, 20);
		float l = 45;
		float t = 20;
		boolean bouge = false;
		for (int i = 0; i < 2000; i++) {
			float[] a = r.tick(l, t, 0.75);
			assertTrue(Math.abs(a[0] - l) <= 0.13f && Math.abs(a[1] - t) <= 0.13f, "saut de caméra");
			assertTrue(Math.abs(a[0] - 45) <= 0.76f && Math.abs(a[1] - 20) <= 0.38f, "trop loin : " + a[0] + ", " + a[1]);
			bouge |= Math.abs(a[0] - 45) > 0.1f;
			l = a[0];
			t = a[1];
		}
		assertTrue(bouge, "caméra figée");
	}

	@Test
	void rotationsAuPasDeLaSouris() {
		// Sensibilité 100 % (0,5 dans le jeu) : (0,5 × 0,6 + 0,2)³ × 8 × 0,15 = 0,15°.
		assertEquals(0.15, Souris.pas(0.5), 1e-9);
		double pas = Souris.pas(0.37);
		for (float ecart : new float[] {0.01f, 0.4f, 7.3f, -12.9f, 25f}) {
			float r = Souris.arrondir(ecart, pas);
			double points = r / pas;
			assertEquals(Math.round(points), points, 1e-4, "pas un nombre entier de points : " + r);
			assertTrue(Math.abs(r - ecart) <= pas / 2 + 1e-6, "trop loin : " + ecart + " → " + r);
		}
	}

	@Test
	void suitLaRangeeDevantPlutotQueDerriere() {
		// Joueur en (0.4, 0.5) regardant vers +X ; une plante juste devant, une juste derrière (plus proche).
		Tache devant = Tache.bloc(Tache.Genre.RECOLTER, 1, 0, 0);
		Tache derriere = Tache.bloc(Tache.Genre.RECOLTER, -1, 0, 0);
		float versPlusX = Regard.lacet(1, 0);
		Tache t = Planificateur.aPortee(List.of(derriere, devant), 0.4, 1.6, 0.5, versPlusX, 4, x -> true);
		assertEquals(devant, t);
		// Sans regard : la plus proche.
		assertEquals(derriere, Planificateur.aPortee(List.of(derriere, devant), 0.4, 1.6, 0.5, 4, x -> true));
	}

	@Test
	void cacaoDepuisLeBonCote() {
		// Cabosse en (0, 1, 0) accrochée au tronc en (1, 1, 0) : on agit depuis -X (nx = -1).
		Tache cabosse = Tache.bloc(Tache.Genre.RECOLTER, 0, 1, 0, -1, 0);
		assertTrue(Planificateur.atteint(new Chemin.Case(-2, 0, 0), cabosse, 4), "devant la cabosse");
		assertTrue(Planificateur.atteint(new Chemin.Case(0, 0, 2), cabosse, 4), "de biais");
		assertFalse(Planificateur.atteint(new Chemin.Case(3, 0, 0), cabosse, 4), "à travers le tronc");
	}

	/** Terrain plat en texte (y = 0), '.' praticable, '~' eau. */
	private record Plat(String... lignes) implements Chemin.Terrain {
		char at(int x, int z) {
			return z < 0 || z >= lignes.length || x < 0 || x >= lignes[z].length() ? '#' : lignes[z].charAt(x);
		}

		@Override
		public boolean debout(int x, int y, int z) {
			return y == 0 && at(x, z) == '.';
		}

		@Override
		public boolean libre(int x, int y, int z) {
			return at(x, z) != '#';
		}
	}

	@Test
	void cheminLisseEnLigneDroite() {
		Plat p = new Plat(
				"........",
				"........",
				"........");
		Chemin.Case depart = new Chemin.Case(0, 0, 0);
		List<Chemin.Case> c = Chemin.trouver(p, depart, cas -> cas.x() == 7 && cas.z() == 2, 1000);
		assertNotNull(c);
		List<Chemin.Case> lisse = Chemin.lisser(p, depart, c);
		assertEquals(1, lisse.size(), "pas de zigzag : " + lisse);
		assertEquals(c.getLast(), lisse.getLast());
	}

	@Test
	void cheminLisseNeCoupePasLEau() {
		Plat p = new Plat(
				"....~....",
				"....~....",
				"....~....",
				".........");
		Chemin.Case depart = new Chemin.Case(0, 0, 0);
		List<Chemin.Case> c = Chemin.trouver(p, depart, cas -> cas.x() == 8 && cas.z() == 0, 1000);
		assertNotNull(c);
		List<Chemin.Case> lisse = Chemin.lisser(p, depart, c);
		assertTrue(lisse.size() >= 2 && lisse.size() < c.size(), "lissé : " + lisse + " (brut " + c.size() + ")");
		Chemin.Case de = depart;
		for (Chemin.Case cas : lisse) {
			assertTrue(Chemin.droitLibre(p, de, cas), "segment " + de + " → " + cas + " passe dans l'eau");
			de = cas;
		}
	}
}

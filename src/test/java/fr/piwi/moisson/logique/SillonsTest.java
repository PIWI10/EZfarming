package fr.piwi.moisson.logique;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Les allers-retours dans un champ. */
class SillonsTest {
	@Test
	void couloirsLeLongDuGrandCoteEnSerpentin() {
		// Champ de 100 (en x) sur 11 (en z), joueur au coin (0, 0).
		List<Sillons.Point> p = Sillons.parcours(0, 0, 99, 10, 5, 0.5, 0.5);
		assertTrue(p.size() >= 4 && p.size() % 2 == 0, "points : " + p);
		for (int i = 0; i < p.size(); i += 2) {
			// Chaque couloir : même z au début et à la fin, d'un bout à l'autre en x.
			assertEquals(p.get(i).z(), p.get(i + 1).z(), 1e-9);
			assertEquals(99, Math.abs(p.get(i + 1).x() - p.get(i).x()), 1e-9);
		}
		// Le sens alterne : la fin d'un couloir est du même côté que le début du suivant.
		for (int i = 1; i + 1 < p.size(); i += 2) {
			assertEquals(p.get(i).x(), p.get(i + 1).x(), 1e-9, "pas d'aller-retour entre " + p.get(i) + " et " + p.get(i + 1));
		}
		assertEquals(0.5, p.getFirst().x(), 1e-9, "commence au bout le plus proche");
	}

	@Test
	void commenceParLeCoinLePlusProche() {
		List<Sillons.Point> p = Sillons.parcours(0, 0, 99, 10, 5, 99.5, 10.5);
		assertEquals(99.5, p.getFirst().x(), 1e-9);
		assertTrue(p.getFirst().z() > 7, "commence par le côté du joueur : " + p.getFirst());
	}

	@Test
	void champPlusLongEnZ() {
		List<Sillons.Point> p = Sillons.parcours(0, 0, 8, 60, 5, 0.5, 0.5);
		assertEquals(p.get(0).x(), p.get(1).x(), 1e-9, "couloirs le long de z");
		assertEquals(60, Math.abs(p.get(1).z() - p.get(0).z()), 1e-9);
	}

	@Test
	void toutesLesRangeesCouvertesSansDoublon() {
		Random r = new Random(11);
		for (int essai = 0; essai < 300; essai++) {
			int bas = r.nextInt(50) - 25;
			int haut = bas + r.nextInt(40);
			int ecart = 3 + r.nextInt(5);
			List<Integer> c = Sillons.couloirs(bas, haut, ecart);
			for (int rangee = bas; rangee <= haut; rangee++) {
				int k = rangee;
				assertTrue(c.stream().anyMatch(x -> Math.abs(x - k) <= ecart / 2 + 1),
						"rangée " + rangee + " loin de tout couloir " + c + " (" + bas + ".." + haut + ", écart " + ecart + ")");
			}
			for (int i = 1; i < c.size(); i++) {
				assertTrue(c.get(i) > c.get(i - 1), "couloirs en double ou dans le désordre : " + c);
			}
			for (int x : c) {
				assertTrue(x >= bas && x <= haut, "couloir hors du champ : " + x);
			}
		}
	}

	@Test
	void fenetreDevantDansLeCouloir() {
		// Joueur en (10.5, 0.5) qui marche vers +X dans le couloir z = 0.5, demi-largeur 3.
		java.util.function.BiFunction<Integer, Integer, Boolean> dedans = (x, z) ->
				Planificateur.dansFenetre(Tache.bloc(Tache.Genre.RECOLTER, x, 0, z), 10.5, 0.5, 1, 0, 0.5, 0.5, 3.1);
		assertTrue(dedans.apply(12, 0), "juste devant");
		assertTrue(dedans.apply(13, 3), "devant, au bord du couloir");
		assertTrue(dedans.apply(10, -2), "à côté");
		assertTrue(!dedans.apply(8, 0), "derrière");
		assertTrue(!dedans.apply(16, 0), "trop loin devant");
		assertTrue(!dedans.apply(12, 5), "dans le couloir voisin");
	}

	@Test
	void champMinuscule() {
		assertEquals(List.of(0), Sillons.couloirs(0, 0, 5));
		List<Sillons.Point> p = Sillons.parcours(3, 3, 3, 3, 5, 0, 0);
		assertEquals(2, p.size());
	}
}

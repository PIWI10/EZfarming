package fr.piwi.moisson.logique;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CheminTest {
	/**
	 * Un petit monde en texte, vu de dessus, à hauteur unique (les pieds en y = 0) :
	 * '.' sol, '#' mur, '~' eau (pas de sol), 'f' terre labourée (sol fragile).
	 */
	private static final class Plan implements Chemin.Terrain {
		final String[] lignes;
		/** Cases surélevées d'un bloc (on y monte en sautant). */
		final Set<String> hautes = new HashSet<>();

		Plan(String... lignes) {
			this.lignes = lignes;
		}

		char at(int x, int z) {
			if (z < 0 || z >= lignes.length || x < 0 || x >= lignes[z].length()) {
				return '#';
			}
			return lignes[z].charAt(x);
		}

		@Override
		public boolean debout(int x, int y, int z) {
			char c = at(x, z);
			int sol = hautes.contains(x + "," + z) ? 1 : 0;
			return y == sol && (c == '.' || c == 'f');
		}

		@Override
		public boolean libre(int x, int y, int z) {
			char c = at(x, z);
			int sol = hautes.contains(x + "," + z) ? 1 : 0;
			return c != '#' && y >= sol;
		}

		@Override
		public boolean fragile(int x, int y, int z) {
			return at(x, z) == 'f';
		}
	}

	@Test
	void cheminDroitSansObstacle() {
		Plan p = new Plan(".....");
		List<Chemin.Case> c = Chemin.trouver(p, new Chemin.Case(0, 0, 0), cas -> cas.x() == 4, 1000);
		assertNotNull(c);
		assertEquals(4, c.size());
		assertEquals(new Chemin.Case(4, 0, 0), c.getLast());
	}

	@Test
	void departDejaAuBut() {
		Plan p = new Plan("...");
		assertEquals(List.of(), Chemin.trouver(p, new Chemin.Case(1, 0, 0), cas -> cas.x() == 1, 1000));
	}

	@Test
	void contourneLEauSansCouperLeCoin() {
		Plan p = new Plan(
				"...",
				".~.",
				"...");
		List<Chemin.Case> c = Chemin.trouver(p, new Chemin.Case(0, 0, 0), cas -> cas.x() == 2 && cas.z() == 2, 1000);
		assertNotNull(c);
		for (Chemin.Case cas : c) {
			assertFalse(cas.x() == 1 && cas.z() == 1, "le chemin passe dans l'eau");
		}
		// Pas de diagonale qui frôle l'eau : chaque pas diagonal doit longer deux cases praticables.
		Chemin.Case avant = new Chemin.Case(0, 0, 0);
		for (Chemin.Case cas : c) {
			if (cas.x() != avant.x() && cas.z() != avant.z()) {
				assertTrue(p.debout(cas.x(), 0, avant.z()) && p.debout(avant.x(), 0, cas.z()), "coin coupé en " + cas);
			}
			avant = cas;
		}
	}

	@Test
	void pasDeCheminDerriereUnMur() {
		Plan p = new Plan(
				"..#..",
				"..#..",
				"..#..");
		assertNull(Chemin.trouver(p, new Chemin.Case(0, 0, 0), cas -> cas.x() == 4, 1000));
	}

	@Test
	void limiteDeRecherche() {
		Plan p = new Plan("..........................................");
		assertNull(Chemin.trouver(p, new Chemin.Case(0, 0, 0), cas -> cas.x() == 40, 5));
	}

	@Test
	void monteUnBlocEnSautant() {
		Plan p = new Plan("...");
		p.hautes.add("2,0");
		List<Chemin.Case> c = Chemin.trouver(p, new Chemin.Case(0, 0, 0), cas -> cas.x() == 2, 1000);
		assertNotNull(c);
		assertEquals(new Chemin.Case(2, 1, 0), c.getLast());
	}

	@Test
	void neDescendJamaisSurDeLaTerreLabouree() {
		// On part d'une case haute ; en bas, une case de terre labourée puis du sol normal.
		Plan p = new Plan(".f.");
		p.hautes.add("0,0");
		List<Chemin.Case> direct = Chemin.trouver(p, new Chemin.Case(0, 1, 0), cas -> cas.x() == 1, 1000);
		assertNull(direct, "descendre d'un bloc sur de la terre labourée l'écrase");

		Plan q = new Plan(
				".f.",
				"...");
		q.hautes.add("0,0");
		List<Chemin.Case> autour = Chemin.trouver(q, new Chemin.Case(0, 1, 0), cas -> cas.x() == 2 && cas.z() == 0, 1000);
		assertNotNull(autour);
		assertEquals(new Chemin.Case(0, 0, 1), autour.getFirst(), "on descend sur le sol normal, pas sur la terre labourée");
	}

	@Test
	void marcheSurLaTerreLabboureeAPlat() {
		Plan p = new Plan("ffff");
		assertNotNull(Chemin.trouver(p, new Chemin.Case(0, 0, 0), cas -> cas.x() == 3, 1000));
	}

	@Test
	void plusCourtQuandPlusieursButs() {
		Plan p = new Plan("..........");
		List<Chemin.Case> c = Chemin.trouver(p, new Chemin.Case(5, 0, 0), cas -> cas.x() == 0 || cas.x() == 7, 1000);
		assertNotNull(c);
		assertEquals(7, c.getLast().x());
		assertEquals(2, c.size());
	}

	/** Des champs au hasard (graine fixe) : tout chemin trouvé est fait de pas valides, debout partout. */
	@Test
	void cheminsAuHasardToujoursValides() {
		Random r = new Random(42);
		int trouves = 0;
		for (int essai = 0; essai < 400; essai++) {
			int w = 6 + r.nextInt(10);
			int h = 6 + r.nextInt(10);
			String[] lignes = new String[h];
			for (int z = 0; z < h; z++) {
				StringBuilder sb = new StringBuilder();
				for (int x = 0; x < w; x++) {
					int t = r.nextInt(10);
					sb.append(t < 1 ? '#' : t < 2 ? '~' : t < 5 ? 'f' : '.');
				}
				lignes[z] = sb.toString();
			}
			lignes[0] = '.' + lignes[0].substring(1);
			Plan p = new Plan(lignes);
			int bx = r.nextInt(w);
			int bz = r.nextInt(h);
			List<Chemin.Case> c = Chemin.trouver(p, new Chemin.Case(0, 0, 0), cas -> cas.x() == bx && cas.z() == bz, 10_000);
			if (c == null) {
				continue;
			}
			trouves++;
			Chemin.Case avant = new Chemin.Case(0, 0, 0);
			for (Chemin.Case cas : c) {
				assertTrue(p.debout(cas.x(), cas.y(), cas.z()), "case non praticable " + cas);
				assertTrue(Math.abs(cas.x() - avant.x()) <= 1 && Math.abs(cas.z() - avant.z()) <= 1, "saut de case " + avant + " → " + cas);
				avant = cas;
			}
		}
		assertTrue(trouves > 100, "trop peu de chemins trouvés : " + trouves);
	}

	/** Vers un point connu, la recherche dirigée donne un chemin aussi court que la recherche complète. */
	@Test
	void recherchesDirigeeEtCompleteDonnentLaMemeLongueur() {
		Random r = new Random(11);
		for (int essai = 0; essai < 200; essai++) {
			String[] lignes = new String[12];
			for (int z = 0; z < 12; z++) {
				StringBuilder b = new StringBuilder();
				for (int x = 0; x < 12; x++) {
					b.append(r.nextInt(4) == 0 ? '#' : '.');
				}
				lignes[z] = b.toString();
			}
			Plan p = new Plan(lignes);
			Chemin.Case depart = new Chemin.Case(0, 0, 0);
			Chemin.Case but = new Chemin.Case(11, 0, 11);
			List<Chemin.Case> complet = Chemin.trouver(p, depart, but::equals, 1000);
			List<Chemin.Case> dirige = Chemin.trouverVers(p, depart, 11.5, 11.5, 0.1, 1000);
			assertEquals(complet == null, dirige == null, "essai " + essai);
			if (complet != null) {
				assertEquals(cout(depart, complet), cout(depart, dirige), "essai " + essai);
			}
		}
	}

	private static int cout(Chemin.Case de, List<Chemin.Case> chemin) {
		int total = 0;
		for (Chemin.Case c : chemin) {
			total += c.x() != de.x() && c.z() != de.z() ? Chemin.DIAGONALE : Chemin.PAS;
			de = c;
		}
		return total;
	}

	/** Traverser 150 blocs de champ : la recherche complète s'arrête à sa limite, la dirigée arrive. */
	@Test
	void traverseUnGrandChamp() {
		String[] lignes = new String[150];
		java.util.Arrays.fill(lignes, "f".repeat(150));
		Plan p = new Plan(lignes);
		Chemin.Case depart = new Chemin.Case(75, 0, 75);
		assertNull(Chemin.trouver(p, depart, c -> c.x() == 0 && c.z() == 0, 8000));
		assertNotNull(Chemin.trouverVers(p, depart, 0.5, 0.5, 0.1, 8000));
	}
}

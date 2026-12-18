package fr.piwi.moisson.logique;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanificateurTest {
	@Test
	void distanceAuBloc() {
		assertEquals(0, Planificateur.distanceBloc(0.5, 0.5, 0.5, 0, 0, 0), 1e-9);
		assertEquals(1, Planificateur.distanceBloc(2, 0.5, 0.5, 0, 0, 0), 1e-9);
		assertEquals(Math.sqrt(2), Planificateur.distanceBloc(2, 2, 0.5, 0, 0, 0), 1e-9);
	}

	@Test
	void replanterAvantRecolter() {
		Tache recolte = Tache.bloc(Tache.Genre.RECOLTER, 1, 0, 0);
		Tache semis = Tache.bloc(Tache.Genre.REPLANTER, 3, 0, 0);
		Tache t = Planificateur.aPortee(List.of(recolte, semis), 0.5, 1.6, 0.5, 4, x -> true);
		assertEquals(semis, t);
	}

	@Test
	void laPlusProcheAPrioriteEgale() {
		Tache loin = Tache.bloc(Tache.Genre.RECOLTER, 3, 0, 0);
		Tache pres = Tache.bloc(Tache.Genre.RECOLTER, 1, 0, 0);
		assertEquals(pres, Planificateur.aPortee(List.of(loin, pres), 0.5, 1.6, 0.5, 4, x -> true));
	}

	@Test
	void horsDePorteeOuPasFaisable() {
		Tache loin = Tache.bloc(Tache.Genre.RECOLTER, 9, 0, 0);
		Tache semisSansGraine = Tache.bloc(Tache.Genre.REPLANTER, 1, 0, 0);
		assertNull(Planificateur.aPortee(List.of(loin, semisSansGraine), 0.5, 1.6, 0.5, 4,
				t -> t.genre() != Tache.Genre.REPLANTER));
	}

	@Test
	void unObjetAuSolNestPasUnGeste() {
		Tache objet = new Tache(Tache.Genre.RAMASSER, 1.2, 0, 0.5, 7);
		assertNull(Planificateur.aPortee(List.of(objet), 0.5, 1.6, 0.5, 4, x -> true));
	}

	@Test
	void atteintUnBlocAPortee() {
		Chemin.Case ici = new Chemin.Case(0, 1, 0);
		assertTrue(Planificateur.atteint(ici, Tache.bloc(Tache.Genre.RECOLTER, 3, 1, 0), 3.5));
		assertFalse(Planificateur.atteint(ici, Tache.bloc(Tache.Genre.RECOLTER, 6, 1, 0), 3.5));
	}

	@Test
	void jamaisDeboutDansLeBlocVise() {
		Chemin.Case ici = new Chemin.Case(2, 1, 2);
		assertFalse(Planificateur.atteint(ici, Tache.bloc(Tache.Genre.RECOLTER, 2, 1, 2), 4));
		assertFalse(Planificateur.atteint(ici, Tache.bloc(Tache.Genre.RECOLTER, 2, 2, 2), 4), "la tête dedans");
		assertTrue(Planificateur.atteint(ici, Tache.bloc(Tache.Genre.RECOLTER, 2, 3, 2), 4), "au-dessus de la tête, ça va");
	}

	@Test
	void resemerDeboutSurLaCase() {
		Chemin.Case ici = new Chemin.Case(2, 1, 2);
		assertTrue(Planificateur.atteint(ici, Tache.bloc(Tache.Genre.REPLANTER, 2, 1, 2), 4), "debout sur la case, on regarde en bas");
		assertFalse(Planificateur.atteint(ici, Tache.bloc(Tache.Genre.REPLANTER, 2, 1, 2, 1, 0), 4), "pas pour une cabosse");
	}

	@Test
	void ramasserQuandOnEstDessus() {
		Chemin.Case ici = new Chemin.Case(0, 1, 0);
		assertTrue(Planificateur.atteint(ici, new Tache(Tache.Genre.RAMASSER, 1.2, 1.0, 0.5, 1), 0));
		assertFalse(Planificateur.atteint(ici, new Tache(Tache.Genre.RAMASSER, 2.5, 1.0, 0.5, 1), 0));
		assertFalse(Planificateur.atteint(ici, new Tache(Tache.Genre.RAMASSER, 0.5, 3.0, 0.5, 1), 0), "trop haut");
		assertTrue(Planificateur.atteint(ici, new Tache(Tache.Genre.RAMASSER, 0.5, 0.44, 1.6, 1), 0), "flotte dans l'eau d'à côté");
		assertFalse(Planificateur.atteint(ici, new Tache(Tache.Genre.RAMASSER, 0.5, -0.2, 0.5, 1), 0), "trop bas");
	}

	/** Rangées par carrés ou parcourues une à une : toujours la même réponse (graine fixe). */
	@Test
	void prochesCommeToutes() {
		java.util.Random r = new java.util.Random(7);
		for (int essai = 0; essai < 200; essai++) {
			java.util.List<Tache> taches = new java.util.ArrayList<>();
			int n = 1 + r.nextInt(60);
			for (int i = 0; i < n; i++) {
				int x = r.nextInt(41) - 20;
				int z = r.nextInt(41) - 20;
				if (r.nextBoolean()) {
					taches.add(Tache.bloc(Tache.Genre.values()[r.nextInt(4)], x, 64 + r.nextInt(3), z));
				} else {
					taches.add(new Tache(Tache.Genre.RAMASSER, x + r.nextDouble(), 64 + r.nextDouble() * 2, z + r.nextDouble(), i));
				}
			}
			Planificateur.Proches proches = new Planificateur.Proches(taches);
			for (int k = 0; k < 50; k++) {
				Chemin.Case c = new Chemin.Case(r.nextInt(51) - 25, 63 + r.nextInt(4), r.nextInt(51) - 25);
				boolean attendu = taches.stream().anyMatch(t -> Planificateur.atteint(c, t, 3.5));
				assertEquals(attendu, proches.atteint(c, 3.5), "case " + c);
			}
		}
	}

	@Test
	void clesDeBlocDistinctes() {
		assertEquals(Tache.cleBloc(1, 2, 3), Tache.cleBloc(1, 2, 3));
		assertFalse(Tache.cleBloc(1, 2, 3) == Tache.cleBloc(3, 2, 1));
		assertFalse(Tache.cleBloc(-1, 64, -1) == Tache.cleBloc(1, 64, 1));
	}
}

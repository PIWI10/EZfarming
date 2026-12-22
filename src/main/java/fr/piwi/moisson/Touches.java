package fr.piwi.moisson;

import net.minecraft.client.KeyMapping;

/**
 * Presser ou relâcher une touche du jeu. Avec l'option « Accroupi : basculer » (ou « Courir : basculer »),
 * setDown(true) inverse l'état et setDown(false) ne fait rien : appelée à chaque tick, la touche
 * clignoterait et ne se relâcherait jamais. Ici, on ne touche à la touche que si son état doit changer.
 */
final class Touches {
	private Touches() {
	}

	static void mettre(KeyMapping touche, boolean enfoncee) {
		if (touche.isDown() == enfoncee) {
			return;
		}
		touche.setDown(enfoncee);
		if (touche.isDown() != enfoncee) {
			// Une bascule enfoncée : un second appui la relâche.
			touche.setDown(true);
		}
	}
}

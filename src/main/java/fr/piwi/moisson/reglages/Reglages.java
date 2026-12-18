package fr.piwi.moisson.reglages;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;

/** Point d'entrée de l'écran de réglages, sans charger Cloth Config quand il n'est pas installé. */
public final class Reglages {
	private Reglages() {
	}

	public static boolean disponibles() {
		return FabricLoader.getInstance().isModLoaded("cloth-config");
	}

	/** L'écran de réglages, ou null sans Cloth Config. */
	public static Screen ecran(Screen parent) {
		return disponibles() ? EcranReglages.creer(parent) : null;
	}
}

package fr.piwi.moisson.reglages;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Bouton « Configurer » de Mod Menu. Chargé seulement si Mod Menu est là ; l'écran lui-même vient de
 * Cloth Config, qu'on ne touche pas s'il manque (le mod marche alors avec config/moisson.json seul).
 */
public final class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return Reglages::ecran;
	}
}

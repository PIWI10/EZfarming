package fr.piwi.moisson;

import com.mojang.blaze3d.platform.InputConstants;
import fr.piwi.moisson.compat.Compat;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MoissonClient implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("moisson");
	public static final String VERSION = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("ezfarming")
			.map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");

	private static final Session SESSION = new Session();
	/** Toutes les 2 s, on regarde si config/moisson.json a été modifié à la main. */
	private static final int VERIF_CONFIG = 40;
	private static MoissonConfig config = new MoissonConfig();
	private static KeyMapping toggleKey;
	private static KeyMapping ligneKey;
	private static int ticks;

	public static Session session() {
		return SESSION;
	}

	public static MoissonConfig config() {
		return config;
	}

	public static void remplacer(MoissonConfig nouvelle) {
		config = nouvelle;
	}

	public static KeyMapping toggleKey() {
		return toggleKey;
	}

	public static KeyMapping ligneKey() {
		return ligneKey;
	}

	/** L'écran de réglages s'ouvre au tick suivant : le chat d'où vient la commande se ferme d'abord. */
	private static boolean reglagesDemandes;

	/** Demande l'écran de réglages ; faux si Cloth Config n'est pas installé. */
	public static boolean demanderReglages() {
		if (!fr.piwi.moisson.reglages.Reglages.disponibles()) {
			return false;
		}
		reglagesDemandes = true;
		return true;
	}

	@Override
	public void onInitializeClient() {
		config = MoissonConfig.load(null);

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("moisson", "main"));
		// F8 : libre chez lui (lettres et chiffres pris, ) et = servent à sa macro de clic). Jamais une touche
		// morte comme ^ en AZERTY : la méthode de saisie l'avale et Minecraft ne voit jamais l'appui.
		toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.moisson.toggle", InputConstants.KEY_F8, category));

		// F7 : tout droit devant soi le long de la rangée, jusqu'au bout.
		ligneKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.moisson.ligne", InputConstants.KEY_F7, category));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			long debut = System.nanoTime();
			while (toggleKey.consumeClick()) {
				SESSION.toggle(mc);
			}
			while (ligneKey.consumeClick()) {
				SESSION.toggleLigne(mc);
			}
			SESSION.tick(mc);
			if (reglagesDemandes) {
				reglagesDemandes = false;
				Compat.setScreen(mc, fr.piwi.moisson.reglages.Reglages.ecran(Compat.screen(mc)));
			}
			Hud.maj(SESSION);
			if (SESSION.isActive()) {
				Perf.TICK.ajouter(System.nanoTime() - debut);
			}
			if (++ticks % VERIF_CONFIG == 0 && MoissonConfig.modifieDehors()) {
				config = MoissonConfig.load(config);
				boolean lu = !MoissonConfig.illisible();
				LOGGER.info(lu ? "config/moisson.json relu" : "config/moisson.json pas relu");
				if (mc.player != null) {
					mc.player.sendOverlayMessage(Component.translatable(lu ? "moisson.config.recharge" : "moisson.config.illisible"));
				}
			}
		});
		Compat.enregistrerHud(Identifier.fromNamespaceAndPath("moisson", "hud"), Hud::afficher);
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
			SESSION.fermetureDuJeu(mc);
			Fichiers.terminer();
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> Commandes.enregistrer(dispatcher));

		LOGGER.info("EZfarming prête");
	}
}

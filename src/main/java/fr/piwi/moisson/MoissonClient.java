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

	private static final Session SESSION = new Session();
	/** Toutes les 2 s, on regarde si config/moisson.json a été modifié à la main. */
	private static final int VERIF_CONFIG = 40;
	private static MoissonConfig config = new MoissonConfig();
	private static KeyMapping toggleKey;
	private static int ticks;

	public static Session session() {
		return SESSION;
	}

	public static MoissonConfig config() {
		return config;
	}

	public static KeyMapping toggleKey() {
		return toggleKey;
	}

	@Override
	public void onInitializeClient() {
		config = MoissonConfig.load();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("moisson", "main"));
		// ^ (à droite du P en AZERTY, [ en QWERTY) : chez lui lettres et chiffres sont tous pris (9 = case 9
		// de la barre, 0 = Hameçon), ) et = servent à sa macro de clic.
		toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.moisson.toggle", InputConstants.KEY_LBRACKET, category));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			long debut = System.nanoTime();
			while (toggleKey.consumeClick()) {
				SESSION.toggle(mc);
			}
			SESSION.tick(mc);
			Hud.maj(SESSION);
			if (SESSION.isActive()) {
				Perf.TICK.ajouter(System.nanoTime() - debut);
			}
			if (++ticks % VERIF_CONFIG == 0 && MoissonConfig.modifieDehors()) {
				config = MoissonConfig.load();
				LOGGER.info("config/moisson.json relu");
				if (mc.player != null) {
					mc.player.sendOverlayMessage(Component.translatable("moisson.config.recharge"));
				}
			}
		});
		Compat.enregistrerHud(Identifier.fromNamespaceAndPath("moisson", "hud"), Hud::afficher);
		ClientLifecycleEvents.CLIENT_STOPPING.register(SESSION::fermetureDuJeu);
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> Commandes.enregistrer(dispatcher));

		LOGGER.info("Moisson prête");
	}
}

package fr.piwi.moisson;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Commandes côté client (le serveur ne les voit pas) :
 * /moisson : bilan ; /moisson go | stop : lancer ou couper la ferme ; /moisson reglages : écran de réglages (Lunar ne montre pas le bouton de Mod Menu) ;
 * /moisson rayon N : taille de la zone ; /moisson perf : coût du mod ;
 * /moisson hud [on|off] : affiche ou masque le panneau. config/moisson.json est relu tout seul.
 */
final class Commandes {
	private Commandes() {
	}

	static void enregistrer(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		// /ezfarming, et /moisson (l'ancien nom du mod) qui fait exactement la même chose.
		for (String nom : new String[] {"ezfarming", "moisson"}) {
			enregistrer(dispatcher, nom);
		}
	}

	private static void enregistrer(CommandDispatcher<FabricClientCommandSource> dispatcher, String nom) {
		dispatcher.register(ClientCommands.literal(nom)
				.executes(Commandes::bilan)
				.then(ClientCommands.literal("perf").executes(Commandes::perf))
				// Lancer ou couper depuis le chat, quelle que soit la touche.
				.then(ClientCommands.literal("go").executes(ctx -> {
					MoissonClient.session().demarrerDepuisCommande();
					return 1;
				}))
				.then(ClientCommands.literal("ligne").executes(ctx -> {
					MoissonClient.session().demarrerLigneDepuisCommande();
					return 1;
				}))
				.then(ClientCommands.literal("stop").executes(ctx -> {
					MoissonClient.session().arreterDepuisCommande();
					return 1;
				}))
				.then(ClientCommands.literal("reglages").executes(ctx -> {
					if (!MoissonClient.demanderReglages()) {
						ctx.getSource().sendFeedback(Component.translatable("moisson.config.sans_cloth"));
					}
					return 1;
				}))
				.then(ClientCommands.literal("rayon")
						.then(ClientCommands.argument("blocs", IntegerArgumentType.integer(2, 64))
								.executes(ctx -> rayon(ctx, IntegerArgumentType.getInteger(ctx, "blocs")))))
				// Journal détaillé dans latest.log (suivi toutes les 2 s, cases laissées…), pour comprendre un souci.
				.then(ClientCommands.literal("trace").executes(ctx -> {
					Session.trace = !Session.trace;
					ctx.getSource().sendFeedback(Component.translatable(Session.trace ? "moisson.trace.on" : "moisson.trace.off"));
					return 1;
				}))
				.then(ClientCommands.literal("hud")
						.executes(ctx -> hud(ctx, !MoissonClient.config().hud))
						.then(ClientCommands.literal("on").executes(ctx -> hud(ctx, true)))
						.then(ClientCommands.literal("off").executes(ctx -> hud(ctx, false)))));
	}

	private static int bilan(CommandContext<FabricClientCommandSource> ctx) {
		Session s = MoissonClient.session();
		for (Component ligne : Hud.lignes(s)) {
			ctx.getSource().sendFeedback(ligne);
		}
		if (s.derniereRaison() != null) {
			ctx.getSource().sendFeedback(Component.translatable(s.derniereRaison().cle(), s.recoltes(), s.replantees()));
		}
		return 1;
	}

	private static int perf(CommandContext<FabricClientCommandSource> ctx) {
		ctx.getSource().sendFeedback(Component.translatable("moisson.perf.tick", ms(Perf.TICK.moyenneMs()), ms(Perf.TICK.maxMs()), Perf.TICK.nombre()));
		ctx.getSource().sendFeedback(Component.translatable("moisson.perf.hud", ms(Perf.HUD.moyenneMs()), ms(Perf.HUD.maxMs()), Perf.HUD.nombre()));
		return 1;
	}

	private static String ms(double ms) {
		return String.format(Locale.ROOT, "%.3f", ms);
	}

	private static int rayon(CommandContext<FabricClientCommandSource> ctx, int blocs) {
		MoissonConfig config = MoissonClient.config();
		config.rayon = blocs;
		config.normaliser();
		config.sauver();
		ctx.getSource().sendFeedback(Component.translatable("moisson.rayon", config.rayon * 2 + 1));
		return 1;
	}

	private static int hud(CommandContext<FabricClientCommandSource> ctx, boolean visible) {
		MoissonConfig config = MoissonClient.config();
		config.hud = visible;
		config.sauver();
		ctx.getSource().sendFeedback(Component.translatable(config.hud ? "moisson.hud.on" : "moisson.hud.off"));
		return 1;
	}
}

package fr.piwi.moisson;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Petit panneau à gauche de l'écran pendant la ferme auto : ce qu'il fait, récoltes, semis, butin.
 * Les lignes sont préparées une fois par tick (Hud.maj) ; à chaque image, on ne fait que les dessiner.
 */
final class Hud {
	private static final int MARGE = 4;
	private static final int FOND = 0x80000000;
	private static final int TEXTE = 0xFFE0E0E0;
	private static final int TITRE = 0xFF7CFC6A;

	private static List<Component> lignes = List.of();
	private static int largeur;

	private Hud() {
	}

	static void maj(Session session) {
		if (!MoissonClient.config().hud || !session.isActive()) {
			lignes = List.of();
			return;
		}
		Font font = Minecraft.getInstance().font;
		lignes = lignes(session);
		int l = 0;
		for (Component ligne : lignes) {
			l = Math.max(l, font.width(ligne));
		}
		largeur = l;
	}

	static void afficher(GuiGraphicsExtractor g) {
		long debut = System.nanoTime();
		List<Component> aDessiner = lignes;
		if (!aDessiner.isEmpty()) {
			Font font = Minecraft.getInstance().font;
			int hauteur = aDessiner.size() * (font.lineHeight + 1) - 1;
			int x = MARGE;
			int y = Math.max(MARGE, g.guiHeight() / 2 - hauteur / 2 - 20);
			g.fill(x - 2, y - 2, x + largeur + 2, y + hauteur + 2, FOND);
			for (int i = 0; i < aDessiner.size(); i++) {
				g.text(font, aDessiner.get(i), x, y + i * (font.lineHeight + 1), i == 0 ? TITRE : TEXTE);
			}
			Perf.HUD.ajouter(System.nanoTime() - debut);
		}
	}

	static List<Component> lignes(Session session) {
		List<Component> lignes = new ArrayList<>();
		lignes.add(Component.translatable("moisson.hud.titre", Component.translatable("moisson.etat." + cle(session.etat()))));
		lignes.add(Component.translatable("moisson.hud.recoltes", session.recoltes()));
		if (session.couloirs() > 0) {
			lignes.add(Component.translatable("moisson.hud.couloir", session.couloir(), session.couloirs()));
		}
		if (session.parHeure() > 0) {
			lignes.add(Component.translatable("moisson.hud.rythme", session.parHeure()));
		}
		if (session.shulkersRemplis() > 0) {
			lignes.add(Component.translatable("moisson.hud.shulkers", session.shulkersRemplis()));
		}
		lignes.add(Component.translatable("moisson.hud.replantees", session.replantees(), session.aResemer()));
		if (session.nonConfirmees() > 0) {
			lignes.add(Component.translatable("moisson.hud.non_confirmees", session.nonConfirmees()).withStyle(ChatFormatting.GOLD));
		}
		if (session.recoltesRefusees() > 0) {
			lignes.add(Component.translatable("moisson.hud.refusees", session.recoltesRefusees()).withStyle(ChatFormatting.GOLD));
		}
		if (session.cueillies() > 0) {
			lignes.add(Component.translatable("moisson.hud.cueillies", session.cueillies()));
		}
		if (session.engrais() > 0) {
			lignes.add(Component.translatable("moisson.hud.engrais", session.engrais()));
		}
		if (session.horsDAtteinte() > 0) {
			lignes.add(Component.translatable("moisson.hud.hors", session.horsDAtteinte()).withStyle(ChatFormatting.GOLD));
		}
		session.butin().entrySet().stream()
				.sorted(Map.Entry.<Item, Integer>comparingByValue().reversed())
				.limit(4)
				.forEach(e -> lignes.add(Component.literal("  " + e.getValue() + " × ")
						.append(new ItemStack(e.getKey()).getHoverName())));
		return lignes;
	}

	private static String cle(String etat) {
		return switch (etat) {
			case "marche" -> "marche";
			case "vise", "récolte" -> "recolte";
			case "sème" -> "seme";
			case "pause" -> "pause";
			case "range" -> "range";
			default -> "attend";
		};
	}
}

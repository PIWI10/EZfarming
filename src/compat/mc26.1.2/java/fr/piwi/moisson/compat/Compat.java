package fr.piwi.moisson.compat;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;

/** Différences d'API propres à Minecraft 26.1.2. */
public final class Compat {
	private Compat() {
	}

	/** L'écran ouvert, null en jeu. */
	public static net.minecraft.client.gui.screens.Screen screen(Minecraft mc) {
		return mc.screen;
	}

	public static void setScreen(Minecraft mc, net.minecraft.client.gui.screens.Screen screen) {
		mc.setScreen(screen);
	}

	public static boolean screenOpen(Minecraft mc) {
		return mc.screen != null;
	}

	/** Ce que fait Minecraft.continueAttack (26.1.2) après chaque tick de minage réussi. */
	public static void afterMiningTick(ClientLevel level, LocalPlayer player, BlockPos pos, Direction face) {
		level.addBreakingBlockEffect(pos, face);
		player.swing(InteractionHand.MAIN_HAND);
	}

	/** Ce que fait Minecraft.startUseItem (26.1.2) après un clic droit réussi sur un bloc : le geste du bras. */
	public static void afterUseItemOn(LocalPlayer player, InteractionHand hand, ItemStack used, InteractionResult result) {
		if (result instanceof InteractionResult.Success success && success.swingSource() == InteractionResult.SwingSource.CLIENT) {
			player.swing(hand);
		}
	}

	/** Le panneau, dessiné après le reste de l'interface. */
	public static void enregistrerHud(Identifier id, Consumer<GuiGraphicsExtractor> dessin) {
		HudElementRegistry.addLast(id, (graphics, delta) -> dessin.accept(graphics));
	}

	/** Petit son d'interface quand la ferme s'arrête toute seule. */
	public static void sonArret(Minecraft mc) {
		mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 1.0f));
	}
}

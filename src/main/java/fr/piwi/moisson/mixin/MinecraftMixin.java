package fr.piwi.moisson.mixin;

import fr.piwi.moisson.MoissonClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pendant la ferme auto, c'est Moisson qui pilote le minage : sans ça, le jeu annulerait à chaque tick
 * (clic gauche relâché) le melon ou le cactus en train d'être cassé.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void moisson$continueAttack(boolean leftClick, CallbackInfo ci) {
		if (MoissonClient.session().isActive()) {
			ci.cancel();
		}
	}
}

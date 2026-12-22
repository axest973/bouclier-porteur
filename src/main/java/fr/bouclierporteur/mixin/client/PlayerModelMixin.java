package fr.bouclierporteur.mixin.client;

import fr.bouclierporteur.client.AnimationBras;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Priorite tardive : passe apres les autres mods d'animation. */
@Mixin(value = PlayerModel.class, priority = 1500)
public abstract class PlayerModelMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
	private void bouclierPorteur$poser(AvatarRenderState etat, CallbackInfo ci) {
		AnimationBras.poser((PlayerModel) (Object) this, etat);
	}
}

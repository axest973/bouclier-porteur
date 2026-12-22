package fr.bouclierporteur.mixin;

import fr.bouclierporteur.Boucles;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
	/** Dernier filet : cette methode s'appelle sans fin si une boucle existe malgre tout. */
	@Inject(method = "getKnownMovement()Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
	private void bouclierPorteur$casserBoucle(CallbackInfoReturnable<Vec3> cir) {
		ServerPlayer joueur = (ServerPlayer) (Object) this;
		if (Boucles.existe(joueur)) {
			Boucles.signaler("Boucle de montures cassee", joueur);
			joueur.removeVehicle();
			cir.setReturnValue(Vec3.ZERO);
		}
	}

	/**
	 * Quand un joueur se déconnecte, Minecraft retire du monde la monture dont il était le seul
	 * passager. Ici la monture est un joueur : il faut descendre avant.
	 */
	@Inject(method = "disconnect()V", at = @At("HEAD"))
	private void bouclierPorteur$descendreAvantDeconnexion(CallbackInfo ci) {
		ServerPlayer joueur = (ServerPlayer) (Object) this;
		if (joueur.getVehicle() instanceof Player) {
			joueur.stopRiding();
		}
	}
}

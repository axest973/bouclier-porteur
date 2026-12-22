package fr.bouclierporteur.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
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

package fr.bouclierporteur.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import fr.bouclierporteur.Boucles;
import fr.bouclierporteur.BouclierPorteur;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityMixin {
	/** Minecraft interdit de monter sur un joueur : on l'autorise s'il porte le bouclier. */
	@ModifyExpressionValue(
			method = "startRiding(Lnet/minecraft/world/entity/Entity;ZZ)Z",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/EntityType;canSerialize()Z"))
	private boolean bouclierPorteur$autoriserJoueur(boolean original, Entity monture, boolean force) {
		return original || force && monture instanceof Player porteur && BouclierPorteur.porteBouclier(porteur);
	}

	/** Refuse toute boucle entre joueurs, y compris s'asseoir sur soi-même, quel que soit le mod. */
	@Inject(method = "startRiding(Lnet/minecraft/world/entity/Entity;ZZ)Z", at = @At("HEAD"), cancellable = true)
	private void bouclierPorteur$refuserBoucle(Entity monture, boolean force, boolean evenement,
			CallbackInfoReturnable<Boolean> cir) {
		Entity passager = (Entity) (Object) this;
		if (monture instanceof Player && Boucles.creerait(passager, monture)) {
			if (!passager.level().isClientSide()) {
				Boucles.signaler("Monture en boucle refusee", passager);
			}
			cir.setReturnValue(false);
		}
	}

	/** Répartit les passagers sur le bouclier au lieu de les empiler au même endroit. */
	@Inject(
			method = "positionRider(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity$MoveFunction;)V",
			at = @At("HEAD"), cancellable = true)
	private void bouclierPorteur$placer(Entity passager, Entity.MoveFunction deplacer, CallbackInfo ci) {
		if (!((Object) this instanceof Player porteur) || !BouclierPorteur.porteBouclier(porteur)) {
			return;
		}
		int place = porteur.getPassengers().indexOf(passager);
		if (place < 0) {
			return;
		}
		int total = porteur.getPassengers().size();
		double x = 0;
		double z = 0;
		if (total == 2) {
			x = place == 0 ? 0.5 : -0.5;
		} else if (total > 2) {
			x = place % 2 == 0 ? 0.5 : -0.5;
			z = place < 2 ? 0.65 : -0.65;
		}
		Vec3 decalage = new Vec3(x, 0, z).yRot((float) Math.toRadians(-porteur.yBodyRot));
		// 0.25 : tête + épaisseur du bouclier. Un joueur assis est posé sur les hanches, un mob sur les pieds.
		double y = porteur.getY() + porteur.getBbHeight() + 0.25 - passager.getVehicleAttachmentPoint(porteur).y;
		deplacer.accept(passager, porteur.getX() + decalage.x, y, porteur.getZ() + decalage.z);
		ci.cancel();
	}
}

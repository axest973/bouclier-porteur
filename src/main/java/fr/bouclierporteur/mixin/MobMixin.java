package fr.bouclierporteur.mixin;

import fr.bouclierporteur.Lancer;
import fr.bouclierporteur.Transport;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
public abstract class MobMixin {
	/** Une creature portee ou lancee n'attaque pas, ne se deplace pas et n'explose pas. */
	@Inject(method = "serverAiStep()V", at = @At("HEAD"), cancellable = true)
	private void bouclierPorteur$pause(CallbackInfo ci) {
		Mob mob = (Mob) (Object) this;
		if (Transport.estPorte(mob) || Lancer.enVol(mob)) {
			mob.xxa = 0;
			mob.yya = 0;
			mob.zza = 0;
			mob.setJumping(false);
			ci.cancel();
		}
	}
}

package fr.bouclierporteur.client;

import fr.bouclierporteur.Lancer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/** Vol du joueur local apres un lancer : il ne peut pas depasser la portee, meme en se dirigeant en l'air. */
final class VolClient {
	private static final double LIMITE = Lancer.PORTEE_MAX - 0.5;
	private static final int DUREE_MAX = 200;

	private static Lancer.Envol vol;
	private static int ticks;
	private static int auSol;

	private VolClient() {
	}

	static void commencer(LocalPlayer joueur, Lancer.Envol envol) {
		if (joueur.isPassenger()) {
			joueur.stopRiding();
		}
		vol = envol;
		ticks = 0;
		auSol = 0;
		joueur.setDeltaMovement(envol.x(), envol.y(), envol.z());
		joueur.setOnGround(false);
		limiter(joueur);
	}

	static void tick(LocalPlayer joueur) {
		if (vol == null) {
			return;
		}
		auSol = joueur != null && joueur.onGround() ? auSol + 1 : 0;
		if (joueur == null || !joueur.isAlive() || joueur.isPassenger() || joueur.isInWater()
				|| joueur.isFallFlying() || joueur.getAbilities().flying
				|| auSol >= 2 || ++ticks > DUREE_MAX) {
			vol = null;
			return;
		}
		limiter(joueur);
	}

	private static void limiter(LocalPlayer joueur) {
		Vec3 vitesse = joueur.getDeltaMovement();
		double x = joueur.getX() - vol.departX();
		double z = joueur.getZ() - vol.departZ();
		double actuelle = Math.hypot(x, z);
		if (actuelle > Lancer.PORTEE_MAX + 10) {
			vol = null; // teleporte entre-temps
		} else if (actuelle >= LIMITE) {
			// Leger rappel, plus fort que ce que les touches de deplacement ajoutent en l'air.
			joueur.setDeltaMovement(-0.05 * x / actuelle, vitesse.y, -0.05 * z / actuelle);
		} else {
			double prochaine = Math.hypot(x + vitesse.x, z + vitesse.z);
			if (prochaine > LIMITE) {
				double facteur = Math.clamp((LIMITE - actuelle) / Math.hypot(vitesse.x, vitesse.z), 0D, 1D);
				joueur.setDeltaMovement(vitesse.x * facteur, vitesse.y, vitesse.z * facteur);
			}
		}
	}
}

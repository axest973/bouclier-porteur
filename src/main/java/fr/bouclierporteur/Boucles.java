package fr.bouclierporteur;

import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Un joueur assis sur lui-meme, ou deux joueurs assis l'un sur l'autre, font planter le serveur.
 * Minecraft ne s'en protege pas entierement, car il interdit d'ordinaire de monter sur un joueur.
 */
public final class Boucles {
	private static final Logger JOURNAL = LoggerFactory.getLogger("Bouclier Porteur");
	private static final int PROFONDEUR_MAX = 64;

	private Boucles() {
	}

	/** Vrai si asseoir {@code passager} sur {@code monture} formerait une boucle. */
	public static boolean creerait(Entity passager, Entity monture) {
		Entity courant = monture;
		for (int i = 0; courant != null && i < PROFONDEUR_MAX; i++) {
			if (courant == passager) {
				return true;
			}
			courant = courant.getVehicle();
		}
		return courant != null;
	}

	/** Vrai si l'entite est deja prise dans une boucle de montures. */
	public static boolean existe(Entity entite) {
		return entite.getVehicle() != null && creerait(entite, entite.getVehicle());
	}

	/** La trace indique quel mod a provoque la situation. */
	public static void signaler(String message, Entity entite) {
		JOURNAL.warn("{} ({})", message, entite.getPlainTextName(), new Throwable("origine de l'appel"));
	}
}

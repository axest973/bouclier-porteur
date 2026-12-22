package fr.bouclierporteur;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.blay09.mods.waystones.api.WaystoneTeleportContext;
import net.blay09.mods.waystones.api.event.WaystoneTeleportEntityEvent;
import net.blay09.mods.waystones.api.event.WaystoneTeleportEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Juste avant que Waystones déplace le porteur, on descend ses passagers et on les ajoute
 * au voyage. Une fois tout le monde arrivé, on les remet sur le bouclier.
 */
public final class TeleportationWaystone {
	/** Laisse le temps aux clients de charger l'arrivée, surtout en changeant de dimension. */
	private static final int DELAI_TICKS = 10;

	private static final Map<WaystoneTeleportContext, List<UUID>> EN_COURS = new IdentityHashMap<>();
	private static final List<Remontee> A_REMONTER = new ArrayList<>();

	private record Remontee(UUID porteur, List<UUID> passagers, int tick) {
	}

	private TeleportationWaystone() {
	}

	public static void initialiser() {
		WaystoneTeleportEntityEvent.Pre.EVENT.register(evenement -> {
			WaystoneTeleportContext contexte = evenement.getContext();
			if (evenement.isCanceled() || evenement.getEntity() != contexte.getEntity()
					|| !(evenement.getEntity() instanceof ServerPlayer porteur)) {
				return;
			}
			List<Entity> passagers = Transport.passagersDe(porteur);
			if (passagers.isEmpty()) {
				return;
			}
			EN_COURS.put(contexte, passagers.stream().map(Entity::getUUID).toList());
			for (Entity passager : passagers) {
				passager.stopRiding();
				if (!contexte.getAdditionalEntities().contains(passager)) {
					contexte.addAdditionalEntity(passager);
				}
			}
		});

		// Complete est émis en cas de succès comme d'échec : personne ne reste à terre.
		WaystoneTeleportEvent.Complete.EVENT.register(evenement -> {
			List<UUID> passagers = EN_COURS.remove(evenement.getContext());
			if (passagers != null && evenement.getContext().getEntity() instanceof ServerPlayer porteur) {
				MinecraftServer serveur = porteur.level().getServer();
				A_REMONTER.add(new Remontee(porteur.getUUID(), passagers, serveur.getTickCount() + DELAI_TICKS));
			}
		});
	}

	static void tick(MinecraftServer serveur) {
		A_REMONTER.removeIf(remontee -> {
			int restant = remontee.tick() - serveur.getTickCount();
			if (restant > DELAI_TICKS) {
				return true; // vestige d'un monde solo fermé entre-temps
			}
			if (restant > 0) {
				return false;
			}
			ServerPlayer porteur = serveur.getPlayerList().getPlayer(remontee.porteur());
			if (porteur != null) {
				for (UUID id : remontee.passagers()) {
					Entity passager = porteur.level().getEntity(id);
					if (passager != null && passager.distanceToSqr(porteur) < 256) {
						Transport.faireMonter(passager, porteur);
					}
				}
			}
			return true;
		});
	}
}

package fr.bouclierporteur;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Monter, descendre et garder les clients synchronisés. Tout l'état vit côté serveur. */
public final class Transport {
	/** passager -> porteur, uniquement pour les joueurs montés grâce au bouclier. */
	private static final Map<UUID, UUID> PASSAGERS = new HashMap<>();
	/** Dernière liste de passagers envoyée à chaque porteur. */
	private static final Map<UUID, List<Integer>> DERNIER_ENVOI = new HashMap<>();

	private Transport() {
	}

	public static void initialiser() {
		// Avant les autres mods : Carry On utilise aussi accroupi + clic droit sur un joueur.
		Identifier phase = Identifier.fromNamespaceAndPath(BouclierPorteur.MOD_ID, "avant");
		UseEntityCallback.EVENT.addPhaseOrdering(phase, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(phase, (joueur, monde, main, cible, impact) -> {
			if (main != InteractionHand.MAIN_HAND || !(cible instanceof Player autre)
					|| joueur.isSpectator() || autre.isSpectator() || !joueur.getMainHandItem().isEmpty()) {
				return InteractionResult.PASS;
			}

			Player porteur;
			Player passager;
			if (joueur.isShiftKeyDown() && BouclierPorteur.porteBouclier(joueur)) {
				// Le porteur, accroupi, soulève le joueur visé.
				porteur = joueur;
				passager = autre;
			} else if (!joueur.isShiftKeyDown() && BouclierPorteur.porteBouclier(autre)) {
				// Le joueur grimpe de lui-même sur le porteur.
				porteur = autre;
				passager = joueur;
			} else {
				return InteractionResult.PASS;
			}

			if (porteur instanceof ServerPlayer p && passager instanceof ServerPlayer q) {
				if (p.getPassengers().size() >= BouclierPorteur.MAX_PASSAGERS) {
					((ServerPlayer) joueur).sendOverlayMessage(
							Component.translatable("message.bouclier_porteur.complet"));
				} else {
					faireMonter(q, p);
				}
			}
			return InteractionResult.SUCCESS;
		});

		// Un passager dont la tête touche un plafond ne doit pas étouffer.
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entite, source, montant) ->
				!(source.is(DamageTypes.IN_WALL) && PASSAGERS.containsKey(entite.getUUID())));

		ServerTickEvents.END_SERVER_TICK.register(Transport::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(serveur -> {
			PASSAGERS.clear();
			DERNIER_ENVOI.clear();
		});
	}

	public static boolean faireMonter(ServerPlayer passager, ServerPlayer porteur) {
		if (Boucles.creerait(passager, porteur) || passager.level() != porteur.level()
				|| !passager.isAlive() || !porteur.isAlive()
				|| porteur.getPassengers().size() >= BouclierPorteur.MAX_PASSAGERS
				|| !BouclierPorteur.porteBouclier(porteur)) {
			return false;
		}
		if (!passager.startRiding(porteur, true, false)) {
			return false;
		}
		PASSAGERS.put(passager.getUUID(), porteur.getUUID());
		return true;
	}

	/** Les joueurs actuellement portés grâce au bouclier. */
	public static List<ServerPlayer> passagersDe(ServerPlayer porteur) {
		List<ServerPlayer> resultat = new ArrayList<>();
		for (Entity entite : porteur.getPassengers()) {
			if (entite instanceof ServerPlayer passager
					&& porteur.getUUID().equals(PASSAGERS.get(passager.getUUID()))) {
				resultat.add(passager);
			}
		}
		return resultat;
	}

	private static void tick(MinecraftServer serveur) {
		TeleportationWaystone.tick(serveur);

		PASSAGERS.entrySet().removeIf(lien -> {
			ServerPlayer passager = serveur.getPlayerList().getPlayer(lien.getKey());
			if (passager == null || !(passager.getVehicle() instanceof ServerPlayer porteur)
					|| !porteur.getUUID().equals(lien.getValue())) {
				return true;
			}
			if (!BouclierPorteur.porteBouclier(porteur)) {
				passager.stopRiding();
				return true;
			}
			return false;
		});

		// Minecraft prévient les joueurs alentour mais jamais le porteur lui-même.
		List<ServerPlayer> joueurs = serveur.getPlayerList().getPlayers();
		for (ServerPlayer joueur : joueurs) {
			List<Integer> ids = joueur.getPassengers().stream().map(Entity::getId).toList();
			if (!ids.equals(DERNIER_ENVOI.getOrDefault(joueur.getUUID(), List.of()))) {
				joueur.connection.send(new ClientboundSetPassengersPacket(joueur));
				DERNIER_ENVOI.put(joueur.getUUID(), ids);
			}
		}
		DERNIER_ENVOI.entrySet().removeIf(envoi -> envoi.getValue().isEmpty()
				|| serveur.getPlayerList().getPlayer(envoi.getKey()) == null);
	}
}

package fr.bouclierporteur;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Monter, descendre et garder les clients synchronisés. Tout l'état vit côté serveur. */
public final class Transport {
	/** passager -> porteur, uniquement pour les joueurs montés grâce au bouclier. */
	private static final Map<UUID, UUID> PASSAGERS = new HashMap<>();
	/** Dernière liste de passagers envoyée à chaque porteur. */
	private static final Map<UUID, List<Integer>> DERNIER_ENVOI = new HashMap<>();

	private static final TagKey<EntityType<?>> INTERDITS = TagKey.create(
			Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(BouclierPorteur.MOD_ID, "interdits"));
	/** Golem de fer et ravageur : 100. Warden : 500. */
	private static final float VIE_MAX = 150;

	private Transport() {
	}

	public static void initialiser() {
		// Avant les autres mods : Carry On utilise aussi accroupi + clic droit sur un joueur.
		Identifier phase = Identifier.fromNamespaceAndPath(BouclierPorteur.MOD_ID, "avant");
		UseEntityCallback.EVENT.addPhaseOrdering(phase, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(phase, (joueur, monde, main, cible, impact) -> {
			if (main != InteractionHand.MAIN_HAND || joueur.isSpectator() || cible.isSpectator()
					|| !joueur.getMainHandItem().isEmpty()) {
				return InteractionResult.PASS;
			}

			Player porteur;
			Entity passager;
			if (joueur.isShiftKeyDown() && BouclierPorteur.porteBouclier(joueur)
					&& (cible instanceof Player || cible instanceof Mob)) {
				// Le porteur, accroupi, soulève le joueur ou la créature visée.
				porteur = joueur;
				passager = cible;
			} else if (!joueur.isShiftKeyDown() && cible instanceof Player autre
					&& BouclierPorteur.porteBouclier(racine(autre)) && racine(autre) != racine(joueur)) {
				// Le joueur grimpe de lui-même. Un passager est à hauteur des yeux et cache le porteur :
				// cliquer sur l'un ou sur l'autre revient au même.
				porteur = racine(autre);
				passager = joueur;
			} else {
				return InteractionResult.PASS;
			}

			if (porteur instanceof ServerPlayer p) {
				if (passager instanceof Mob mob && estInterdit(mob)) {
					prevenir(joueur, "interdit");
				} else if (p.getPassengers().size() >= BouclierPorteur.MAX_PASSAGERS) {
					prevenir(joueur, "complet");
				} else {
					faireMonter(passager, p);
				}
			}
			return InteractionResult.SUCCESS;
		});

		// Un passager dont la tête touche un plafond ne doit pas étouffer.
		// Et une créature portée ne blesse pas les joueurs au contact.
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entite, source, montant) ->
				!(source.is(DamageTypes.IN_WALL) && PASSAGERS.containsKey(entite.getUUID()))
						&& !(entite instanceof Player && source.getDirectEntity() instanceof Mob mob && estPorte(mob)));

		// À l'arrêt, les créatures doivent être au sol pour être sauvegardées avec le monde.
		ServerLifecycleEvents.SERVER_STOPPING.register(serveur -> {
			for (ServerPlayer joueur : serveur.getPlayerList().getPlayers()) {
				passagersDe(joueur).forEach(Entity::stopRiding);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Transport::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(serveur -> {
			PASSAGERS.clear();
			DERNIER_ENVOI.clear();
			Lancer.vider();
		});
	}

	static void prevenir(Player joueur, String message) {
		((ServerPlayer) joueur).sendOverlayMessage(
				Component.translatable("message." + BouclierPorteur.MOD_ID + "." + message));
	}

	/** Boss connus, plus toute créature dont la vie maximale trahit un boss ajouté par un mod. */
	public static boolean estInterdit(Mob mob) {
		return mob.is(INTERDITS) || mob.getMaxHealth() > VIE_MAX;
	}

	public static boolean estPorte(Mob mob) {
		return mob.getVehicle() instanceof Player porteur
				&& porteur.getUUID().equals(PASSAGERS.get(mob.getUUID()));
	}

	/** Le porteur tout en bas : un joueur déjà assis sur un bouclier ne porte personne lui-même. */
	private static Player racine(Player joueur) {
		Player courant = joueur;
		for (int i = 0; i < 8 && courant.getVehicle() instanceof Player porteur
				&& BouclierPorteur.porteBouclier(porteur); i++) {
			courant = porteur;
		}
		return courant;
	}

	/** Tout le monde côte à côte : quiconque est assis sur un passager rejoint le bouclier, ou descend. */
	private static void aplatir(ServerPlayer porteur) {
		if (!BouclierPorteur.porteBouclier(porteur) || racine(porteur) != porteur) {
			return;
		}
		for (Entity passager : List.copyOf(porteur.getPassengers())) {
			if (!(passager instanceof Player)) {
				continue; // un cavalier squelette reste sur son araignée
			}
			for (Entity audessus : List.copyOf(passager.getPassengers())) {
				audessus.stopRiding();
				faireMonter(audessus, porteur);
			}
		}
	}

	public static boolean faireMonter(Entity passager, ServerPlayer vise) {
		ServerPlayer porteur = racine(vise) instanceof ServerPlayer bas ? bas : vise;
		if (Boucles.creerait(passager, porteur) || passager.level() != porteur.level()
				|| !passager.isAlive() || !porteur.isAlive()
				|| porteur.getPassengers().size() >= BouclierPorteur.MAX_PASSAGERS
				|| !BouclierPorteur.porteBouclier(porteur)) {
			return false;
		}
		if (passager instanceof Mob mob) {
			if (estInterdit(mob)) {
				return false;
			}
			// On ne prend pas l'animal apprivoisé d'un autre joueur.
			if (mob instanceof TamableAnimal animal && animal.getOwnerReference() != null
					&& !animal.getOwnerReference().matches(porteur)) {
				return false;
			}
			mob.ejectPassengers();
			mob.getNavigation().stop();
			mob.setTarget(null);
			if (mob instanceof Creeper creeper) {
				creeper.setSwellDir(-1);
			}
		}
		if (!passager.startRiding(porteur, true, false)) {
			return false;
		}
		PASSAGERS.put(passager.getUUID(), porteur.getUUID());
		return true;
	}

	/** Joueurs et créatures actuellement portés grâce au bouclier. */
	public static List<Entity> passagersDe(ServerPlayer porteur) {
		List<Entity> resultat = new ArrayList<>();
		for (Entity passager : porteur.getPassengers()) {
			if (porteur.getUUID().equals(PASSAGERS.get(passager.getUUID()))) {
				resultat.add(passager);
			}
		}
		return resultat;
	}

	private static void tick(MinecraftServer serveur) {
		TeleportationWaystone.tick(serveur);
		Lancer.tick(serveur);

		// La main gauche soutient le bouclier : ce qu'on y met revient dans l'inventaire.
		for (ServerPlayer joueur : serveur.getPlayerList().getPlayers()) {
			ItemStack mainGauche = joueur.getOffhandItem();
			if (joueur.isAlive() && !mainGauche.isEmpty() && BouclierPorteur.porteBouclier(joueur)) {
				joueur.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
				if (joueur.getMainHandItem().isEmpty()) {
					joueur.setItemInHand(InteractionHand.MAIN_HAND, mainGauche);
				} else {
					joueur.getInventory().placeItemBackInInventory(mainGauche);
				}
				prevenir(joueur, "main_gauche");
			}
		}

		List.copyOf(serveur.getPlayerList().getPlayers()).forEach(Transport::aplatir);

		Set<UUID> encorePortes = new HashSet<>();
		for (ServerPlayer porteur : serveur.getPlayerList().getPlayers()) {
			for (Entity passager : passagersDe(porteur)) {
				if (BouclierPorteur.porteBouclier(porteur)) {
					encorePortes.add(passager.getUUID());
				} else {
					passager.stopRiding();
				}
			}
		}
		PASSAGERS.keySet().retainAll(encorePortes);

		// Minecraft ne prévient jamais le porteur lui-même, et oublie les passagers qui montent ou descendent
		// au même tick qu'un autre : leur client le croit encore assis. On renvoie donc la liste à tous.
		List<ServerPlayer> joueurs = serveur.getPlayerList().getPlayers();
		for (ServerPlayer joueur : joueurs) {
			List<Integer> ids = joueur.getPassengers().stream().map(Entity::getId).toList();
			if (!ids.equals(DERNIER_ENVOI.getOrDefault(joueur.getUUID(), List.of()))) {
				ClientboundSetPassengersPacket paquet = new ClientboundSetPassengersPacket(joueur);
				joueur.connection.send(paquet);
				PlayerLookup.tracking(joueur).forEach(temoin -> temoin.connection.send(paquet));
				DERNIER_ENVOI.put(joueur.getUUID(), ids);
			}
		}
		DERNIER_ENVOI.entrySet().removeIf(envoi -> envoi.getValue().isEmpty()
				|| serveur.getPlayerList().getPlayer(envoi.getKey()) == null);
	}
}

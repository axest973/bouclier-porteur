package fr.bouclierporteur;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** Lance le dernier passager (joueur ou creature) pose sur le bouclier, sans jamais depasser la portee maximale. */
public final class Lancer {
	public static final double PORTEE_MAX = 15;
	/** En dessous, on depose la creature devant soi au lieu de la lancer. */
	public static final float PUISSANCE_MIN = 0.15F;
	private static final int SUIVI_MAX_TICKS = 200;

	private static final Map<UUID, Vol> EN_VOL = new HashMap<>();

	private static final class Vol {
		final LivingEntity mob;
		final Vec3 depart;
		int ticks;
		int auSol;

		Vol(LivingEntity mob, Vec3 depart) {
			this.mob = mob;
			this.depart = depart;
		}
	}

	/** Envoye par le client au relachement de la touche. */
	public record Demande(float puissance) implements CustomPacketPayload {
		public static final Type<Demande> TYPE = new Type<>(
				Identifier.fromNamespaceAndPath(BouclierPorteur.MOD_ID, "lancer"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Demande> CODEC = StreamCodec.composite(
				ByteBufCodecs.FLOAT, Demande::puissance, Demande::new);

		@Override
		public Type<Demande> type() {
			return TYPE;
		}
	}

	/** Envoye au joueur lance : son propre client calcule son vol et applique la portee. */
	public record Envol(double departX, double departZ, double x, double y, double z) implements CustomPacketPayload {
		public static final Type<Envol> TYPE = new Type<>(
				Identifier.fromNamespaceAndPath(BouclierPorteur.MOD_ID, "envol"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Envol> CODEC = StreamCodec.composite(
				ByteBufCodecs.DOUBLE, Envol::departX, ByteBufCodecs.DOUBLE, Envol::departZ,
				ByteBufCodecs.DOUBLE, Envol::x, ByteBufCodecs.DOUBLE, Envol::y, ByteBufCodecs.DOUBLE, Envol::z,
				Envol::new);

		@Override
		public Type<Envol> type() {
			return TYPE;
		}
	}

	private Lancer() {
	}

	public static void initialiser() {
		PayloadTypeRegistry.serverboundPlay().register(Demande.TYPE, Demande.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Envol.TYPE, Envol.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Demande.TYPE, (demande, contexte) ->
				lancer(contexte.player(), demande.puissance()));
	}

	public static boolean lancer(ServerPlayer porteur, float demandee) {
		if (!Float.isFinite(demandee) || !porteur.isAlive() || !BouclierPorteur.porteBouclier(porteur)) {
			return false;
		}
		float puissance = Math.clamp(demandee, 0F, 1F);
		LivingEntity mob = null;
		for (var passager : Transport.passagersDe(porteur)) {
			if (passager instanceof LivingEntity m) {
				mob = m;
			}
		}
		if (mob == null) {
			return false;
		}

		mob.stopRiding();
		if (mob instanceof ServerPlayer joueur) {
			// Sans cela, son client se croit encore assis et ignore la suite.
			joueur.connection.send(new ClientboundSetPassengersPacket(porteur));
		}
		double angle = Math.toRadians(porteur.getYRot());
		Vec3 devant = new Vec3(-Math.sin(angle), 0, Math.cos(angle));
		if (puissance < PUISSANCE_MIN) {
			double ecart = 0.6 + mob.getBbWidth() / 2;
			placer(mob, porteur.position().add(devant.x * ecart, 0.1, devant.z * ecart));
			mob.setDeltaMovement(Vec3.ZERO);
			mob.resetFallDistance();
			return true;
		}

		placer(mob, porteur.position().add(0, porteur.getBbHeight() + 0.3, 0));
		double inclinaison = Math.toRadians(porteur.getXRot());
		double horizontal = 1.4 * puissance * Math.cos(inclinaison);
		double vertical = Math.max(0.1, 0.3 + 0.6 * puissance - 0.5 * puissance * Math.sin(inclinaison));
		mob.setDeltaMovement(devant.x * horizontal, vertical, devant.z * horizontal);
		mob.setOnGround(false);
		mob.resetFallDistance();
		mob.needsSync = true;
		Vol vol = new Vol(mob, porteur.position());
		EN_VOL.put(mob.getUUID(), vol);
		if (mob instanceof ServerPlayer joueur) {
			Vec3 vitesse = joueur.getDeltaMovement();
			if (ServerPlayNetworking.canSend(joueur, Envol.TYPE)) {
				ServerPlayNetworking.send(joueur, new Envol(vol.depart.x, vol.depart.z, vitesse.x, vitesse.y, vitesse.z));
			}
		} else {
			limiter(vol);
		}

		porteur.swing(InteractionHand.MAIN_HAND, true);
		porteur.level().playSound(null, porteur.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
				SoundSource.PLAYERS, 1F, 0.7F + 0.5F * puissance);
		return true;
	}

	/** Place la creature, sauf si elle finirait dans un mur : elle reste alors ou elle est descendue. */
	private static void placer(LivingEntity mob, Vec3 position) {
		Vec3 avant = mob.position();
		mob.setPos(position);
		if (!mob.level().noCollision(mob)) {
			mob.setPos(avant);
		}
		if (mob instanceof ServerPlayer joueur) {
			joueur.teleportTo(joueur.getX(), joueur.getY(), joueur.getZ());
		}
	}

	/** Reduit la vitesse pour que le prochain deplacement reste dans la portee. */
	private static void limiter(Vol vol) {
		Vec3 vitesse = vol.mob.getDeltaMovement();
		double x = vol.mob.getX() - vol.depart.x;
		double z = vol.mob.getZ() - vol.depart.z;
		double limite = PORTEE_MAX - 0.2;
		double actuelle = Math.hypot(x, z);
		double prochaine = Math.hypot(x + vitesse.x, z + vitesse.z);
		if (prochaine <= limite || prochaine <= actuelle) {
			return;
		}
		double longueur = Math.hypot(vitesse.x, vitesse.z);
		double facteur = Math.clamp((limite - actuelle) / longueur, 0D, 1D);
		vol.mob.setDeltaMovement(vitesse.x * facteur, vitesse.y, vitesse.z * facteur);
		vol.mob.needsSync = true;
	}

	static void tick(MinecraftServer serveur) {
		Iterator<Vol> vols = EN_VOL.values().iterator();
		while (vols.hasNext()) {
			Vol vol = vols.next();
			if (vol.mob.isRemoved() || !vol.mob.isAlive() || vol.mob.isPassenger()
					|| ++vol.ticks > SUIVI_MAX_TICKS || !(vol.mob.level() instanceof ServerLevel)) {
				vols.remove();
				continue;
			}
			vol.auSol = vol.mob.onGround() || vol.mob.isInWater() ? vol.auSol + 1 : 0;
			if (vol.auSol > 5) {
				vols.remove();
				continue;
			}
			// Seule la chute sous le point de depart compte : un lancer sur terrain plat ne blesse pas.
			vol.mob.fallDistance = Math.max(0, vol.depart.y - vol.mob.getY());
			if (vol.mob instanceof Mob) {
				limiter(vol);
			}
		}
	}

	/** Vrai tant que la creature n'a pas atterri : son intelligence reste en pause. */
	public static boolean enVol(Mob mob) {
		return EN_VOL.containsKey(mob.getUUID());
	}

	static void vider() {
		EN_VOL.clear();
	}
}

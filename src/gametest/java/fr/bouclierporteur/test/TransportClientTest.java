package fr.bouclierporteur.test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import fr.bouclierporteur.BouclierPorteur;
import fr.bouclierporteur.Transport;
import io.netty.channel.embedded.EmbeddedChannel;
import net.blay09.mods.waystones.api.Waystone;
import net.blay09.mods.waystones.api.WaystoneTypes;
import net.blay09.mods.waystones.api.WaystonesAPI;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.MixinEnvironment;

public class TransportClientTest implements FabricClientGameTest {
	private final List<ServerPlayer> amis = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		MixinEnvironment.getCurrentEnvironment().audit();

		try (TestSingleplayerContext monde = context.worldBuilder().create()) {
			monde.getConnection().waitForChunksRender();
			var serveur = monde.getServer();

			serveur.runOnServer(s -> {
				ServerPlayer porteur = porteur(s);
				verifier(s.getRecipeManager().getRecipes().stream().anyMatch(r ->
						r.id().identifier().getNamespace().equals(BouclierPorteur.MOD_ID)), "recette absente");
				for (int i = 0; i < 5; i++) {
					amis.add(ajouterJoueur(s, porteur, "Ami" + (i + 1)));
				}
				verifier(!Transport.faireMonter(amis.get(0), porteur), "monte sans bouclier");
				porteur.setItemSlot(EquipmentSlot.HEAD, new ItemStack(BouclierPorteur.BOUCLIER));
			});
			context.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			context.waitTicks(20);
			context.takeScreenshot("1_bouclier_sur_la_tete");
			// Trois amis en vitrine : bouclier sur la tete, puis en main vu de chaque cote
			serveur.runOnServer(s -> {
				ServerPlayer p = porteur(s);
				for (int i = 0; i < 3; i++) {
					ServerPlayer ami = amis.get(i);
					ami.setItemSlot(i == 0 ? EquipmentSlot.HEAD : EquipmentSlot.MAINHAND,
							new ItemStack(BouclierPorteur.BOUCLIER));
					double angle = Math.toRadians(p.getYRot());
					double cote = i == 0 ? 0 : i == 1 ? 1.6 : -1.6;
					ami.snapTo(p.getX() + 1.5 * -Math.sin(angle) + cote * Math.cos(angle), p.getY(),
							p.getZ() + 1.5 * Math.cos(angle) + cote * Math.sin(angle),
							p.getYRot() + (i == 1 ? 90 : i == 2 ? -90 : 0), 0);
					ami.setYHeadRot(ami.getYRot());
					ami.setYBodyRot(ami.getYRot());
				}
			});
			context.runOnClient(c -> c.player.setXRot(-55));
			context.waitTicks(20);
			context.takeScreenshot("1b_vue_de_dessus");
			context.runOnClient(c -> c.player.setXRot(-10));
			context.waitTicks(5);
			context.takeScreenshot("1b2_cotes");
			serveur.runOnServer(s -> {
				for (int i = 0; i < 3; i++) {
					amis.get(i).setItemSlot(i == 0 ? EquipmentSlot.HEAD : EquipmentSlot.MAINHAND, ItemStack.EMPTY);
					amis.get(i).snapTo(porteur(s).getX() + 3, porteur(s).getY(), porteur(s).getZ());
				}
			});

			// Apparence en main, de jour
			serveur.runOnServer(s -> porteur(s).setItemSlot(EquipmentSlot.MAINHAND,
					new ItemStack(BouclierPorteur.BOUCLIER)));
			context.runOnClient(c -> c.player.setXRot(0));
			context.waitTicks(15);
			context.takeScreenshot("1c_en_main_3e_personne");
			context.getInput().holdKey(options -> options.keyUse);
			context.waitTicks(10);
			context.takeScreenshot("1d_blocage_3e_personne");
			context.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
			context.waitTicks(5);
			context.takeScreenshot("1e_blocage_1re_personne");
			context.getInput().releaseKey(options -> options.keyUse);
			context.waitTicks(15);
			context.takeScreenshot("1f_en_main_1re_personne");
			serveur.runOnServer(s -> porteur(s).setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY));
			context.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			context.waitTicks(5);

			serveur.runOnServer(s -> {
				for (int i = 0; i < 4; i++) {
					verifier(Transport.faireMonter(amis.get(i), porteur(s)), "l'ami " + i + " ne monte pas");
				}
				verifier(!Transport.faireMonter(amis.get(4), porteur(s)), "un 5e passager est accepte");
			});
			context.waitTicks(20);
			verifierPassagers(context, serveur.computeOnServer(s -> porteur(s).getPassengers().size()), 4);
			context.takeScreenshot("2_quatre_passagers");

			// Meme dimension
			serveur.runOnServer(s -> teleporter(s, s.overworld(), 300));
			context.waitTicks(100);
			serveur.runOnServer(s -> verifierArrivee(s, Level.OVERWORLD, 300));
			verifierPassagers(context, 4, 4);
			context.takeScreenshot("3_apres_waystone");

			// Autre dimension
			serveur.runOnServer(s -> teleporter(s, s.getLevel(Level.NETHER), 60));
			context.waitTicks(200);
			serveur.runOnServer(s -> verifierArrivee(s, Level.NETHER, 60));
			verifierPassagers(context, 4, 4);
			context.takeScreenshot("4_nether");

			// Descendre, puis deconnexion du dernier passager : le porteur doit rester dans le monde
			serveur.runOnServer(s -> {
				for (int i = 1; i < 4; i++) {
					amis.get(i).stopRiding();
				}
			});
			context.waitTicks(5);
			verifierPassagers(context, 1, 1);
			serveur.runOnServer(s -> amis.get(0).connection.onDisconnect(
					new DisconnectionDetails(Component.literal("fin du test"))));
			context.waitTicks(5);
			serveur.runOnServer(s -> {
				verifier(!porteur(s).isRemoved(), "le porteur a disparu du monde");
				verifier(porteur(s).getPassengers().isEmpty(), "passager fantome");
				verifier(Transport.faireMonter(amis.get(1), porteur(s)), "ne remonte pas");
			});
			context.waitTicks(5);

			// Retirer le bouclier fait descendre tout le monde
			serveur.runOnServer(s -> porteur(s).setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY));
			context.waitTicks(5);
			verifierPassagers(context, serveur.computeOnServer(s -> porteur(s).getPassengers().size()), 0);

			// Le vrai client en passager
			serveur.runOnServer(s -> {
				amis.get(1).setItemSlot(EquipmentSlot.HEAD, new ItemStack(BouclierPorteur.BOUCLIER));
				verifier(Transport.faireMonter(porteur(s), amis.get(1)), "le vrai joueur ne monte pas");
			});
			context.waitTicks(10);
			context.runOnClient(c -> verifier(c.player.isPassenger(), "le client ne se voit pas passager"));
			context.takeScreenshot("5_vue_passager");
			context.getInput().holdKeyFor(options -> options.keyShift, 5);
			context.waitTicks(5);
			context.runOnClient(c -> verifier(!c.player.isPassenger(), "s'accroupir ne fait pas descendre"));

			// Bouclier en main
			serveur.runOnServer(s -> porteur(s).setItemSlot(EquipmentSlot.MAINHAND,
					new ItemStack(BouclierPorteur.BOUCLIER)));
			context.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
			context.waitTicks(20);
			context.takeScreenshot("6_en_main");
			context.getInput().holdKey(options -> options.keyUse);
			context.waitTicks(10);
			serveur.runOnServer(s -> verifier(porteur(s).isBlocking(), "le bouclier ne bloque pas"));
			context.takeScreenshot("7_blocage");
			context.getInput().releaseKey(options -> options.keyUse);

			// Accroupi + clic droit
			context.waitTicks(5);
			context.getInput().holdKey(options -> options.keyShift);
			context.waitTicks(5);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(5);
			context.getInput().releaseKey(options -> options.keyShift);
			serveur.runOnServer(s -> verifier(BouclierPorteur.porteBouclier(porteur(s))
					&& porteur(s).getMainHandItem().isEmpty(), "accroupi + clic droit n'equipe pas"));
		}
	}

	private static ServerPlayer porteur(MinecraftServer serveur) {
		return serveur.getPlayerList().getPlayers().getFirst();
	}

	private static ServerPlayer ajouterJoueur(MinecraftServer serveur, ServerPlayer pres, String nom) {
		var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), nom), false);
		ServerPlayer joueur = new ServerPlayer(serveur, pres.level(), cookie.gameProfile(), cookie.clientInformation());
		Connection connexion = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connexion);
		serveur.getPlayerList().placeNewPlayer(connexion, joueur, cookie);
		joueur.snapTo(pres.getX() + 2, pres.getY(), pres.getZ());
		return joueur;
	}

	private static void teleporter(MinecraftServer serveur, ServerLevel niveau, int coord) {
		BlockPos pos = new BlockPos(coord, 100, coord);
		niveau.getChunk(pos);
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-5, -1, -5), pos.offset(5, 6, 5))) {
			niveau.setBlockAndUpdate(p, p.getY() < 100
					? net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()
					: net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
		}
		Waystone waystone = WaystonesAPI.placeWaystone(niveau, pos, WaystoneTypes.ANDESITE).orElseThrow();
		WaystonesAPI.forceTeleportAsync(WaystonesAPI.createUnboundTeleportContext(porteur(serveur), waystone));
	}

	private void verifierArrivee(MinecraftServer serveur, net.minecraft.resources.ResourceKey<Level> dimension, int coord) {
		ServerPlayer porteur = porteur(serveur);
		verifier(porteur.level().dimension() == dimension, "porteur dans la mauvaise dimension");
		verifier(Math.abs(porteur.getX() - coord) < 4, "porteur mal arrive : " + porteur.position());
		verifier(porteur.getPassengers().size() == 4, "passagers apres voyage : " + porteur.getPassengers().size());
		for (int i = 0; i < 4; i++) {
			verifier(amis.get(i).level() == porteur.level(), "ami " + i + " reste dans l'autre dimension");
			verifier(amis.get(i).distanceTo(porteur) < 4, "ami " + i + " trop loin");
		}
	}

	private static void verifierPassagers(ClientGameTestContext context, int serveur, int attendu) {
		verifier(serveur == attendu, "serveur : " + serveur + " passagers au lieu de " + attendu);
		int client = context.computeOnClient(c -> c.player.getPassengers().size());
		verifier(client == attendu, "client : " + client + " passagers au lieu de " + attendu);
	}

	private static void verifier(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}

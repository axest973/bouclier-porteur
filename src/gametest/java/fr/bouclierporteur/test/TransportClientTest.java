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
			monde.getClientLevel().waitForChunksRender();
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
			testerMainGauche(context, monde);
			testerVraisClics(context, monde);
			testerEquipement(context, monde);
			// Mannequins : tete penchee (face du bouclier), puis bouclier en main vu des deux cotes
			serveur.runOnServer(s -> {
				ServerPlayer p = porteur(s);
				double angle = Math.toRadians(p.getYRot());
				for (int i = 0; i < 3; i++) {
					double cote = (i - 1) * 1.4;
					String equipement = i == 1
							? "equipment:{head:{id:\"bouclier_porteur:bouclier_porteur\"}},Pose:{Head:[70f,0f,0f]}"
							: "equipment:{mainhand:{id:\"bouclier_porteur:bouclier_porteur\"}}";
					s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), String.format(java.util.Locale.ROOT,
							"summon minecraft:armor_stand %.2f %.2f %.2f {Tags:[\"vitrine\"],ShowArms:1b,Rotation:[%.1ff,0f],%s}",
							p.getX() - 1.2 * Math.sin(angle) + cote * Math.cos(angle), p.getY(),
							p.getZ() + 1.2 * Math.cos(angle) + cote * Math.sin(angle),
							p.getYRot() + (i - 1) * 90, equipement));
				}
			});
			context.waitTicks(20);
			context.takeScreenshot("1b_mannequins");
			serveur.runCommand("kill @e[tag=vitrine]");
			context.waitTicks(25);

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

			testerLancerJoueur(context, monde);
			testerCreatures(context, monde);

			// Boucles : soi-meme, l'un sur l'autre, puis boucle forcee par un mod fautif
			serveur.runOnServer(s -> {
				ServerPlayer p = porteur(s);
				ServerPlayer ami = amis.get(0);
				ami.setItemSlot(EquipmentSlot.HEAD, new ItemStack(BouclierPorteur.BOUCLIER));
				verifier(!p.startRiding(p, true, false), "un joueur s'assoit sur lui-meme");
				verifier(!p.startRiding(ami, true, false), "boucle entre deux joueurs");
				verifier(!Transport.faireMonter(p, ami), "boucle par le bouclier");
				p.getKnownMovement();
				ami.getKnownMovement();
				try {
					var champ = net.minecraft.world.entity.Entity.class.getDeclaredField("vehicle");
					champ.setAccessible(true);
					champ.set(p, p);
					boolean plante = false;
					try {
						p.getKnownMovement();
					} catch (StackOverflowError e) {
						plante = true;
					}
					verifier(!plante, "le garde-fou ne protege pas du plantage");
					verifier(p.getVehicle() == null, "boucle non cassee");
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
				ami.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
				verifier(p.getPassengers().size() == 4, "passagers perdus");

				// Vrais clics, avec Carry On installe : un seul mod doit repondre
				ami.stopRiding();
				p.setShiftKeyDown(true);
				for (int i = 0; i < 3; i++) {
					net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker().interact(
							p, p.level(), net.minecraft.world.InteractionHand.MAIN_HAND, ami, null);
				}
				p.setShiftKeyDown(false);
				verifier(ami.getVehicle() == p, "accroupi + clic droit ne souleve pas");
				ami.stopRiding();
				net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker().interact(
						ami, p.level(), net.minecraft.world.InteractionHand.MAIN_HAND, p, null);
				verifier(ami.getVehicle() == p, "clic droit ne fait pas grimper");
			});
			context.waitTicks(20);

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

	private static net.minecraft.world.entity.Mob creer(MinecraftServer s, String type) {
		ServerPlayer p = porteur(s);
		s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), String.format(java.util.Locale.ROOT,
				"summon %s %.2f %.2f %.2f {Tags:[\"essai\"],PersistenceRequired:1b}", type, p.getX() + 2, p.getY(), p.getZ()));
		return p.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, p.getBoundingBox().inflate(20),
				m -> m.entityTags().contains("essai") && m.getType() == net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
						.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(type)) && !m.isPassenger()).getFirst();
	}

	private static void cliquer(ServerPlayer p, net.minecraft.world.entity.Entity cible) {
		p.setShiftKeyDown(true);
		net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker().interact(
				p, p.level(), net.minecraft.world.InteractionHand.MAIN_HAND, cible, null);
		p.setShiftKeyDown(false);
	}

	private net.minecraft.world.entity.Mob mob;
	private double distanceMax;
	private double distanceFinale;
	private int ticksVol;

	private void lancerEtMesurer(ClientGameTestContext context, TestSingleplayerContext monde, String nom, double minimum) {
		var serveur = monde.getServer();
		double[] depart = serveur.computeOnServer(s -> new double[] {porteur(s).getX(), porteur(s).getZ()});
		distanceMax = 0;
		ticksVol = 0;
		context.getInput().holdKey(fr.bouclierporteur.client.BouclierPorteurClient.touche);
		context.waitTicks(12);
		context.takeScreenshot(nom + "_charge");
		context.waitTicks(15);
		context.getInput().releaseKey(fr.bouclierporteur.client.BouclierPorteurClient.touche);
		for (int i = 0; i < 90; i++) {
			context.waitTick();
			if (nom.equals("9_plat") && i >= 1 && i <= 9 && i % 2 == 1) {
				context.takeScreenshot("9_geste_" + i);
			}
			if (i == 10) {
				context.takeScreenshot(nom + "_en_vol");
			}
			serveur.runOnServer(s -> {
				double d = Math.hypot(mob.getX() - depart[0], mob.getZ() - depart[1]);
				if (fr.bouclierporteur.Lancer.enVol(mob)) {
					distanceMax = Math.max(distanceMax, d);
					ticksVol++;
				}
				distanceFinale = d;
			});
		}
		System.out.println("[essai] " + nom + " vol " + distanceMax + " (" + ticksVol + " ticks), puis a pied " + distanceFinale);
		verifier(!mob.isPassenger(), nom + " : pas lance");
		verifier(distanceMax <= 15.0, nom + " : trop loin " + distanceMax);
		verifier(distanceMax >= minimum, nom + " : trop court " + distanceMax);
	}

	/** Place un joueur simule devant le vrai joueur, et montre son casque au client. */
	private static void placerDevant(MinecraftServer s, ServerPlayer ami, double distance) {
		ServerPlayer p = porteur(s);
		double angle = Math.toRadians(p.getYRot());
		ami.stopRiding();
		ami.teleportTo(p.getX() - distance * Math.sin(angle), p.getY(), p.getZ() + distance * Math.cos(angle));
		p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket(ami.getId(),
				List.of(com.mojang.datafixers.util.Pair.of(EquipmentSlot.HEAD, ami.getItemBySlot(EquipmentSlot.HEAD).copy()))));
	}

	/** Tout passe par la visee et le clic du vrai client, comme en jeu. */
	private void testerVraisClics(ClientGameTestContext context, TestSingleplayerContext monde) {
		var serveur = monde.getServer();
		context.runOnClient(c -> {
			c.options.setCameraType(CameraType.FIRST_PERSON);
			c.player.setXRot(0);
		});
		List<String> echecs = new ArrayList<>();
		double[] base = serveur.computeOnServer(s -> new double[] {porteur(s).getX(), porteur(s).getY(), porteur(s).getZ()});

		// 1. Le vrai joueur vise un porteur qui a deja quelqu'un, avec puis sans bouclier sur ce passager
		for (boolean passagerEquipe : new boolean[] {false, true}) {
			serveur.runOnServer(s -> {
				porteur(s).setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
				porteur(s).teleportTo(base[0], base[1], base[2]);
				amis.get(0).setItemSlot(EquipmentSlot.HEAD, new ItemStack(BouclierPorteur.BOUCLIER));
				amis.get(1).setItemSlot(EquipmentSlot.HEAD,
						passagerEquipe ? new ItemStack(BouclierPorteur.BOUCLIER) : ItemStack.EMPTY);
				placerDevant(s, amis.get(1), 2);
				placerDevant(s, amis.get(0), 2);
				Transport.faireMonter(amis.get(1), amis.get(0));
			});
			context.waitTicks(15);
			context.takeScreenshot("0_visee_" + passagerEquipe);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(10);
			String monture = serveur.computeOnServer(s -> porteur(s).getVehicle() == null ? "rien"
					: porteur(s).getVehicle().getPlainTextName());
			System.out.println("[essai] clic a hauteur des yeux, passager equipe " + passagerEquipe + " : monte sur " + monture);
			if (!monture.equals("Ami1")) {
				echecs.add("clic " + passagerEquipe + " -> " + monture);
			}
			serveur.runOnServer(s -> {
				if (amis.get(0).getPassengers().size() != 2) {
					echecs.add("pas deux passagers cote a cote");
				}
				porteur(s).stopRiding();
				amis.get(1).stopRiding();
				porteur(s).teleportTo(base[0], base[1], base[2]);
				amis.get(1).setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			});
			context.waitTicks(5);
			int fantomes = context.computeOnClient(c -> (int) c.level.players().stream().filter(j -> j.isPassenger()).count());
			System.out.println("[essai] passagers fantomes a l'ecran apres descente simultanee : " + fantomes);
			if (fantomes > 0) {
				echecs.add("fantomes " + fantomes);
			}
		}

		// 2. Le vrai joueur souleve quatre amis l'un apres l'autre, dont certains ont aussi un bouclier
		serveur.runOnServer(s -> {
			porteur(s).setItemSlot(EquipmentSlot.HEAD, new ItemStack(BouclierPorteur.BOUCLIER));
			for (int i = 0; i < 5; i++) {
				amis.get(i).setItemSlot(EquipmentSlot.HEAD,
						i % 2 == 0 ? new ItemStack(BouclierPorteur.BOUCLIER) : ItemStack.EMPTY);
				placerDevant(s, amis.get(i), -6);
			}
		});
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyShift);
		for (int i = 0; i < 4; i++) {
			int n = i;
			serveur.runOnServer(s -> placerDevant(s, amis.get(n), 2));
			context.waitTicks(10);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(10);
		}
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(10);
		serveur.runOnServer(s -> {
			for (int i = 0; i < 4; i++) {
				var v = amis.get(i).getVehicle();
				System.out.println("[essai] souleve : ami " + (i + 1) + " sur " + (v == null ? "rien" : v.getPlainTextName())
						+ " a " + amis.get(i).position().subtract(porteur(s).position()));
				if (v != porteur(s)) {
					echecs.add("souleve " + (i + 1));
				}
			}
		});
		double ecart = context.computeOnClient(c -> {
			double min = 99;
			var liste = c.player.getPassengers();
			for (int i = 0; i < liste.size(); i++) {
				for (int j = 0; j < i; j++) {
					min = Math.min(min, Math.hypot(liste.get(i).getX() - liste.get(j).getX(), liste.get(i).getZ() - liste.get(j).getZ()));
				}
			}
			return min;
		});
		System.out.println("[essai] ecart minimal entre passagers " + ecart);
		context.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		context.waitTicks(5);
		context.takeScreenshot("0_souleves");

		// 3. Un autre mod ou un clic fait monter le 5e sur un passager : pas de tour
		serveur.runOnServer(s -> {
			amis.get(3).stopRiding();
			amis.get(3).startRiding(amis.get(0), true, false);
			verifier(amis.get(3).getVehicle() == amis.get(0), "le test ne cree pas de tour");
		});
		context.waitTicks(3);
		boolean tour = serveur.computeOnServer(s -> amis.get(3).getVehicle() != porteur(s) || !amis.get(0).getPassengers().isEmpty());
		System.out.println("[essai] tour de joueurs : " + tour);
		if (tour) {
			echecs.add("tour");
		}
		verifier(echecs.isEmpty(), "clics : " + echecs);
		serveur.runOnServer(s -> {
			for (ServerPlayer ami : amis) {
				ami.stopRiding();
				ami.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
				placerDevant(s, ami, 0);
				ami.teleportTo(porteur(s).getX() + 2, porteur(s).getY(), porteur(s).getZ());
			}
		});
		context.waitTicks(5);
	}

	private void testerMainGauche(ClientGameTestContext context, TestSingleplayerContext monde) {
		var serveur = monde.getServer();
		serveur.runOnServer(s -> {
			ServerPlayer p = porteur(s);
			p.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			double angle = Math.toRadians(p.getYRot());
			for (int i = 0; i < 4; i++) {
				double cote = (i - 1.5) * 1.5;
				s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), String.format(java.util.Locale.ROOT,
						"summon minecraft:armor_stand %.2f %.2f %.2f {Tags:[\"vitrine\"],ShowArms:1b,Rotation:[%.1ff,0f],equipment:{%s:{id:\"bouclier_porteur:bouclier_porteur\"}}}",
						p.getX() + cote * Math.cos(angle) - 0.8 * Math.sin(angle), p.getY(),
						p.getZ() + cote * Math.sin(angle) + 0.8 * Math.cos(angle),
						p.getYRot() + (i % 2 == 0 ? -90 : 90), i < 2 ? "mainhand" : "offhand"));
			}
		});
		context.waitTicks(15);
		context.takeScreenshot("0g_vitrine_droite_puis_gauche");
		serveur.runCommand("kill @e[tag=vitrine]");
		context.waitTicks(25);
		for (EquipmentSlot main : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
			serveur.runOnServer(s -> porteur(s).setItemSlot(main, new ItemStack(BouclierPorteur.BOUCLIER)));
			for (CameraType vue : CameraType.values()) {
				context.runOnClient(c -> c.options.setCameraType(vue));
				context.waitTicks(10);
				context.takeScreenshot("0g_" + main.getName() + "_" + vue.name().toLowerCase());
				context.getInput().holdKey(options -> options.keyUse);
				context.waitTicks(8);
				context.takeScreenshot("0g_" + main.getName() + "_" + vue.name().toLowerCase() + "_blocage");
				context.getInput().releaseKey(options -> options.keyUse);
				context.waitTicks(5);
			}
			serveur.runOnServer(s -> porteur(s).setItemSlot(main, ItemStack.EMPTY));
			context.waitTicks(3);
		}
		context.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		serveur.runOnServer(s -> porteur(s).setItemSlot(EquipmentSlot.HEAD, new ItemStack(BouclierPorteur.BOUCLIER)));
		context.waitTicks(10);
	}

	private void testerEquipement(ClientGameTestContext context, TestSingleplayerContext monde) {
		var serveur = monde.getServer();
		serveur.runOnServer(s -> {
			ServerPlayer p = porteur(s);
			verifier(p.getArmorValue() == 1, "armure : " + p.getArmorValue());
			var registre = s.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
			ItemStack pile = new ItemStack(BouclierPorteur.BOUCLIER);
			for (var enchantement : registre.listElements().toList()) {
				String nom = enchantement.key().identifier().getPath();
				boolean attendu = List.of("mending", "protection", "unbreaking").contains(nom);
				verifier(pile.canBeEnchantedWith(enchantement,
						net.fabricmc.fabric.api.item.v1.EnchantingContext.ACCEPTABLE) == attendu, "enchantement " + nom);
			}
			verifier(pile.isEnchantable(), "refuse par la table d'enchantement");

			// Main gauche occupee : ni clic, ni emplacement du casque
			p.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			ItemStack torche = new ItemStack(net.minecraft.world.item.Items.TORCH, 5);
			p.setItemSlot(EquipmentSlot.OFFHAND, torche);
			p.setItemSlot(EquipmentSlot.MAINHAND, pile);
			p.setShiftKeyDown(true);
			pile.use(p.level(), p, net.minecraft.world.InteractionHand.MAIN_HAND);
			verifier(!BouclierPorteur.porteBouclier(p), "equipe malgre la main gauche occupee");
			verifier(!p.inventoryMenu.getSlot(5).mayPlace(pile), "casque accepte malgre la main gauche occupee");
			p.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			verifier(p.inventoryMenu.getSlot(5).mayPlace(pile), "casque refuse avec la main gauche libre");
			pile.use(p.level(), p, net.minecraft.world.InteractionHand.MAIN_HAND);
			p.setShiftKeyDown(false);
			verifier(BouclierPorteur.porteBouclier(p), "non equipe avec la main gauche libre");

			// Objet mis ensuite dans la main gauche : il revient, sans perte
			p.setItemSlot(EquipmentSlot.OFFHAND, torche);
		});
		context.waitTicks(3);
		serveur.runOnServer(s -> {
			ServerPlayer p = porteur(s);
			verifier(p.getOffhandItem().isEmpty() && p.getMainHandItem().getCount() == 5, "torches perdues");
			p.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);

			// Raccommodage et Protection en conditions reelles
			var registre = s.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
			ItemStack tete = p.getItemBySlot(EquipmentSlot.HEAD);
			p.hurtServer(p.level(), p.damageSources().generic(), 10);
			perteSans = p.getMaxHealth() - p.getHealth();
			p.setHealth(p.getMaxHealth());
			p.invulnerableTime = 0;
			tete.enchant(registre.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION), 4);
			p.hurtServer(p.level(), p.damageSources().generic(), 10);
			float perteAvec = p.getMaxHealth() - p.getHealth();
			System.out.println("[essai] degats sans protection " + perteSans + ", avec " + perteAvec);
			verifier(perteAvec < perteSans, "Protection sans effet");
			p.setHealth(p.getMaxHealth());
			tete.enchant(registre.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.MENDING), 1);
			tete.setDamageValue(100);
			net.minecraft.world.entity.ExperienceOrb.award(p.level(), p.position(), 20);
		});
		context.waitTicks(40);
		serveur.runOnServer(s -> {
			ItemStack tete = porteur(s).getItemBySlot(EquipmentSlot.HEAD);
			System.out.println("[essai] usure apres raccommodage " + tete.getDamageValue());
			verifier(tete.getDamageValue() < 100, "Raccommodage sans effet");
			porteur(s).setItemSlot(EquipmentSlot.HEAD, new ItemStack(BouclierPorteur.BOUCLIER));
		});
		context.waitTicks(10);
	}

	private float perteSans;

	/** Le vrai client est lance par un ami ; il court et saute en l'air pour tenter d'aller plus loin. */
	private void testerLancerJoueur(ClientGameTestContext context, TestSingleplayerContext monde) {
		var serveur = monde.getServer();
		serveur.runOnServer(s -> {
			amis.forEach(net.minecraft.world.entity.Entity::stopRiding);
			// Ce que fait la touche R du porteur, avec un ami comme passager
			verifier(Transport.faireMonter(amis.get(1), porteur(s)), "ami non monte");
		});
		context.waitTicks(5);
		context.getInput().holdKeyFor(fr.bouclierporteur.client.BouclierPorteurClient.touche, 20);
		context.waitTicks(5);
		serveur.runOnServer(s -> verifier(!amis.get(1).isPassenger(), "ami non lance par la touche"));

		for (int hauteur : new int[] {0, 50}) {
			serveur.runOnServer(s -> {
				ServerPlayer p = porteur(s);
				ServerPlayer lanceur = amis.get(0);
				BlockPos sol = p.blockPosition().above(hauteur);
				if (hauteur > 0) {
					p.level().setBlockAndUpdate(sol.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
				}
				lanceur.teleportTo(sol.getX() + 0.5, sol.getY(), sol.getZ() + 0.5);
				lanceur.setYRot(p.getYRot());
				lanceur.setXRot(0);
				lanceur.setItemSlot(EquipmentSlot.HEAD, new ItemStack(BouclierPorteur.BOUCLIER));
				verifier(Transport.faireMonter(p, lanceur), "le vrai joueur ne monte pas");
			});
			context.waitTicks(15);
			double[] depart = serveur.computeOnServer(s -> new double[] {amis.get(0).getX(), amis.get(0).getZ()});
			context.getInput().holdKey(options -> options.keyUp);
			context.getInput().holdKey(options -> options.keySprint);
			serveur.runOnServer(s -> verifier(fr.bouclierporteur.Lancer.lancer(amis.get(0), 1F), "pas de lancer"));
			double max = 0;
			boolean parti = false;
			for (int i = 0; i < 160; i++) {
				context.waitTick();
				if (i == 12) {
					context.takeScreenshot("12_joueur_lance_" + hauteur);
				}
				double[] etat = context.computeOnClient(c -> new double[] {
						Math.hypot(c.player.getX() - depart[0], c.player.getZ() - depart[1]), c.player.onGround() ? 1 : 0});
				parti |= etat[1] == 0 && i > 3;
				max = Math.max(max, etat[0]);
				if (parti && etat[1] == 1) {
					break;
				}
			}
			context.getInput().releaseKey(options -> options.keyUp);
			context.getInput().releaseKey(options -> options.keySprint);
			System.out.println("[essai] joueur lance de " + hauteur + " distance " + max);
			verifier(max <= 15.0, "joueur trop loin : " + max);
			verifier(max >= 9, "joueur trop pres : " + max);
			context.waitTicks(5);
			if (hauteur == 0) {
				serveur.runOnServer(s -> verifier(porteur(s).getHealth() == porteur(s).getMaxHealth(), "blesse sur terrain plat"));
				serveur.runCommand("gamemode creative Player0");
			}
		}
		serveur.runCommand("gamemode survival Player0");
		serveur.runOnServer(s -> {
			amis.get(0).setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			for (int i = 0; i < 4; i++) {
				amis.get(i).teleportTo(porteur(s).getX() + 1, porteur(s).getY(), porteur(s).getZ());
				verifier(Transport.faireMonter(amis.get(i), porteur(s)), "un ami ne remonte pas");
			}
		});
		context.waitTicks(20);
	}

	private void testerCreatures(ClientGameTestContext context, TestSingleplayerContext monde) {
		var serveur = monde.getServer();
		serveur.runCommand("difficulty normal");
		serveur.runOnServer(s -> {
			amis.forEach(net.minecraft.world.entity.Entity::stopRiding);
			for (String boss : List.of("warden", "wither", "elder_guardian")) {
				var b = creer(s, boss);
				cliquer(porteur(s), b);
				verifier(!b.isPassenger(), boss + " a ete porte");
				b.discard();
			}
			for (String type : List.of("creeper", "zombie", "cow", "slime")) {
				var m = creer(s, type);
				cliquer(porteur(s), m);
				verifier(m.getVehicle() == porteur(s), type + " n'est pas porte");
			}
		});
		context.waitTicks(100);
		serveur.runOnServer(s -> {
			verifier(porteur(s).getHealth() == porteur(s).getMaxHealth(), "le porteur est blesse");
			verifier(porteur(s).getPassengers().size() == 4, "creature perdue : " + porteur(s).getPassengers().size());
		});
		verifierPassagers(context, 4, 4);
		context.takeScreenshot("8_quatre_creatures");
		serveur.runOnServer(s -> List.copyOf(porteur(s).getPassengers()).forEach(net.minecraft.world.entity.Entity::discard));
		serveur.runCommand("kill @e[tag=essai]");
		context.waitTicks(5);

		// Terrain plat, regard droit puis vers le haut
		for (float inclinaison : new float[] {0, -35}) {
			serveur.runOnServer(s -> {
				mob = creer(s, "cow");
				cliquer(porteur(s), mob);
			});
			context.runOnClient(c -> c.player.setXRot(inclinaison));
			context.waitTicks(5);
			lancerEtMesurer(context, monde, inclinaison == 0 ? "9_plat" : "10_vers_le_haut", 9);
			serveur.runOnServer(s -> mob.discard());
		}

		// Du haut d'une tour : la chute ne doit pas allonger la portee, meme pour un mob volant
		context.runOnClient(c -> c.player.setXRot(0));
		serveur.runOnServer(s -> {
			ServerPlayer p = porteur(s);
			BlockPos haut = p.blockPosition().above(50);
			p.level().setBlockAndUpdate(haut.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
			p.teleportTo(haut.getX() + 0.5, haut.getY(), haut.getZ() + 0.5);
		});
		context.waitTicks(20);
		for (String type : List.of("chicken", "zombie")) {
			serveur.runOnServer(s -> {
				mob = creer(s, type);
				cliquer(porteur(s), mob);
			});
			context.waitTicks(5);
			lancerEtMesurer(context, monde, "11_tour_" + type, 9);
			serveur.runOnServer(s -> mob.discard());
		}

		// Appui bref : poser ; puis waystone avec une creature
		serveur.runOnServer(s -> {
			ServerPlayer p = porteur(s);
			p.teleportTo(p.getX(), p.getY() - 50, p.getZ());
			p.resetFallDistance();
		});
		context.waitTicks(20);
		serveur.runOnServer(s -> {
			mob = creer(s, "cow");
			cliquer(porteur(s), mob);
		});
		context.waitTicks(5);
		context.getInput().holdKeyFor(fr.bouclierporteur.client.BouclierPorteurClient.touche, 1);
		context.waitTicks(5);
		serveur.runOnServer(s -> {
			verifier(!mob.isPassenger() && mob.distanceTo(porteur(s)) < 3, "appui bref ne pose pas");
			cliquer(porteur(s), mob);
			teleporter(s, s.getLevel(Level.NETHER), 200);
		});
		context.waitTicks(150);
		serveur.runOnServer(s -> {
			verifier(porteur(s).level().dimension() == Level.NETHER, "pas dans le Nether");
			verifier(porteur(s).getPassengers().size() == 1
					&& porteur(s).getFirstPassenger() instanceof net.minecraft.world.entity.animal.cow.Cow, "vache perdue en route");
			porteur(s).getFirstPassenger().discard();
			teleporter(s, s.overworld(), 200);
		});
		context.waitTicks(100);
		serveur.runOnServer(s -> {
			for (int i = 0; i < 5; i++) {
				amis.get(i).teleportTo(porteur(s).level(), porteur(s).getX() + 2, porteur(s).getY(), porteur(s).getZ(),
						java.util.Set.of(), 0, 0, true);
			}
			for (int i = 0; i < 4; i++) {
				verifier(Transport.faireMonter(amis.get(i), porteur(s)), "un ami ne remonte pas");
			}
		});
		context.waitTicks(20);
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

package fr.bouclierporteur.client;

import com.mojang.blaze3d.platform.InputConstants;
import fr.bouclierporteur.BouclierPorteur;
import fr.bouclierporteur.Lancer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import org.lwjgl.glfw.GLFW;

public class BouclierPorteurClient implements ClientModInitializer {
	private static final Identifier FOND = Identifier.withDefaultNamespace("hud/jump_bar_background");
	private static final Identifier CHARGE = Identifier.withDefaultNamespace("hud/jump_bar_progress");
	private static final int LARGEUR = 182;
	/** Une seconde pour charger a fond. */
	private static final int TICKS_CHARGE = 20;

	public static KeyMapping touche;
	private static int ticks;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category categorie = KeyMapping.Category.register(
				Identifier.fromNamespaceAndPath(BouclierPorteur.MOD_ID, "principal"));
		touche = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.bouclier_porteur.lancer",
				InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, categorie));

		ClientPlayNetworking.registerGlobalReceiver(Lancer.Envol.TYPE, (envol, contexte) ->
				VolClient.commencer(contexte.player(), envol));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			VolClient.tick(client.player);
			if (!peutLancer(client)) {
				ticks = 0;
			} else if (touche.isDown()) {
				ticks = Math.min(ticks + 1, TICKS_CHARGE);
			} else if (ticks > 0) {
				ClientPlayNetworking.send(new Lancer.Demande(puissance()));
				ticks = 0;
			}
		});

		// Meme barre que le saut du cheval, a la place de la barre d'experience pendant la charge.
		HudElementRegistry.attachElementAfter(VanillaHudElements.INFO_BAR,
				Identifier.fromNamespaceAndPath(BouclierPorteur.MOD_ID, "charge"), (graphiques, temps) -> {
					if (ticks <= 0) {
						return;
					}
					int x = (graphiques.guiWidth() - LARGEUR) / 2;
					int y = graphiques.guiHeight() - 29;
					graphiques.blitSprite(RenderPipelines.GUI_TEXTURED, FOND, x, y, LARGEUR, 5);
					int rempli = Math.round(puissance() * LARGEUR);
					graphiques.blitSprite(RenderPipelines.GUI_TEXTURED, CHARGE, LARGEUR, 5, 0, 0, x, y, rempli, 5);
				});
	}

	private static float puissance() {
		return (float) ticks / TICKS_CHARGE;
	}

	private static boolean peutLancer(Minecraft client) {
		return client.player != null && client.screen == null
				&& BouclierPorteur.porteBouclier(client.player)
				&& client.player.getPassengers().stream().anyMatch(LivingEntity.class::isInstance);
	}
}

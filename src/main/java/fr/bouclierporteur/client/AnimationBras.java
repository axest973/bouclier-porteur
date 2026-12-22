package fr.bouclierporteur.client;

import java.util.Map;
import java.util.WeakHashMap;

import fr.bouclierporteur.BouclierPorteur;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;

/** Le bras gauche soutient le bouclier, puis accompagne le lancer vers l'avant. */
public final class AnimationBras {
	private static final float DUREE_LANCER = 10;
	/** Absent : pas de bouclier. 0 : soutien. Entre 0 et 1 : lancer en cours. */
	private static final RenderStateDataKey<Float> GESTE = RenderStateDataKey.create(() -> "bouclier porteur");
	private static final Map<Avatar, Float> DEBUTS = new WeakHashMap<>();

	private AnimationBras() {
	}

	public static void extraire(Avatar avatar, AvatarRenderState etat, float partiel) {
		if (!avatar.getItemBySlot(EquipmentSlot.HEAD).is(BouclierPorteur.BOUCLIER)) {
			etat.setData(GESTE, null);
			DEBUTS.remove(avatar);
			return;
		}
		// Le serveur annonce le lancer a tous par un geste de la main gauche, vide par obligation.
		float age = avatar.tickCount + partiel;
		boolean geste = avatar.swinging && avatar.swingingArm == InteractionHand.OFF_HAND;
		Float debut = DEBUTS.get(avatar);
		if (debut == null && geste) {
			debut = age;
			DEBUTS.put(avatar, debut);
		}
		float progres = debut == null ? 0 : (age - debut) / DUREE_LANCER;
		if (progres < 0 || progres >= 1) {
			progres = 0;
			if (!geste) {
				DEBUTS.remove(avatar);
			}
		}
		etat.setData(GESTE, progres);
	}

	public static void poser(PlayerModel modele, AvatarRenderState etat) {
		Float progres = etat.getData(GESTE);
		if (progres == null || etat.isVisuallySwimming || etat.isFallFlying) {
			return;
		}
		HumanoidArm cote = etat.mainArm.getOpposite();
		ModelPart bras = modele.getArm(cote);
		float sens = cote == HumanoidArm.LEFT ? 1 : -1;
		float respiration = (float) Math.sin(etat.ageInTicks * 0.1F) * 0.03F;
		// D'abord un leger elan vers l'arriere, puis la poussee vers l'avant et le retour.
		float elan = progres < 0.2F ? (float) Math.sin(progres / 0.2F * Math.PI) * 0.35F : 0;
		float poussee = progres < 0.2F ? 0 : (float) Math.sin((progres - 0.2F) / 0.8F * Math.PI) * 1.7F;
		bras.xRot = (float) -Math.PI + 0.5F * modele.head.xRot + respiration - elan + poussee;
		bras.yRot = 0;
		bras.zRot = sens * 0.08F;
	}
}

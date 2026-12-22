package fr.bouclierporteur.mixin;

import fr.bouclierporteur.BouclierPorteur;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	/** L'emplacement du casque refuse le bouclier tant que la main gauche est occupee. */
	@Inject(method = "isEquippableInSlot", at = @At("HEAD"), cancellable = true)
	private void bouclierPorteur$mainGaucheLibre(ItemStack pile, EquipmentSlot emplacement,
			CallbackInfoReturnable<Boolean> cir) {
		if (emplacement == EquipmentSlot.HEAD && pile.is(BouclierPorteur.BOUCLIER)
				&& (Object) this instanceof Player joueur) {
			ItemStack mainGauche = joueur.getOffhandItem();
			if (!mainGauche.isEmpty() && mainGauche != pile) {
				cir.setReturnValue(false);
			}
		}
	}
}

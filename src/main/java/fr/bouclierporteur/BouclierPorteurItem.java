package fr.bouclierporteur;

import java.util.List;
import java.util.Optional;

import net.fabricmc.fabric.api.item.v1.EnchantingContext;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;

/** En main : bloque comme un bouclier. Accroupi + clic droit : se pose sur la tête. */
public class BouclierPorteurItem extends ShieldItem {
	public BouclierPorteurItem(Properties proprietes) {
		super(proprietes.delayedComponent(DataComponents.BLOCKS_ATTACKS, contexte -> new BlocksAttacks(
				0.25F,
				1.0F,
				List.of(new BlocksAttacks.DamageReduction(90.0F, Optional.empty(), 0.0F, 1.0F)),
				new BlocksAttacks.ItemDamageFunction(3.0F, 1.0F, 1.0F),
				Optional.of(contexte.getOrThrow(DamageTypeTags.BYPASSES_SHIELD)),
				Optional.of(SoundEvents.SHIELD_BLOCK),
				Optional.of(SoundEvents.SHIELD_BREAK))));
	}

	/** Table d'enchantement, enclume et livres : seulement ces trois enchantements. */
	@Override
	public boolean canBeEnchantedWith(ItemStack pile, Holder<Enchantment> enchantement, EnchantingContext contexte) {
		return (enchantement.is(Enchantments.MENDING) || enchantement.is(Enchantments.PROTECTION)
				|| enchantement.is(Enchantments.UNBREAKING))
				&& super.canBeEnchantedWith(pile, enchantement, contexte);
	}

	@Override
	public InteractionResult use(Level monde, Player joueur, InteractionHand main) {
		if (joueur.isShiftKeyDown() && joueur.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
			// Le bouclier lui-même peut venir de la main gauche : elle sera alors libérée.
			if (main == InteractionHand.MAIN_HAND && !joueur.getOffhandItem().isEmpty()) {
				if (joueur instanceof ServerPlayer serveur) {
					Transport.prevenir(serveur, "main_gauche");
				}
				return InteractionResult.FAIL;
			}
			if (!monde.isClientSide()) {
				ItemStack enMain = joueur.getItemInHand(main);
				joueur.setItemSlot(EquipmentSlot.HEAD, enMain.copy());
				joueur.setItemInHand(main, ItemStack.EMPTY);
			}
			return InteractionResult.SUCCESS;
		}
		return super.use(monde, joueur, main);
	}
}

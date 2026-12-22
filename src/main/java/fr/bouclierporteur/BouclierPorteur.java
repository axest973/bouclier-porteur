package fr.bouclierporteur;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemAttributeModifiers;

public class BouclierPorteur implements ModInitializer {
	public static final String MOD_ID = "bouclier_porteur";
	public static final int MAX_PASSAGERS = 4;

	public static final ResourceKey<Item> CLE_BOUCLIER = ResourceKey.create(
			Registries.ITEM, Identifier.fromNamespaceAndPath(MOD_ID, "bouclier_porteur"));

	public static final Item BOUCLIER = new BouclierPorteurItem(new Item.Properties()
			.setId(CLE_BOUCLIER)
			.durability(500)
			.enchantable(10)
			.attributes(ItemAttributeModifiers.builder()
					.add(Attributes.ARMOR, new AttributeModifier(
							Identifier.fromNamespaceAndPath(MOD_ID, "armure"), 1, AttributeModifier.Operation.ADD_VALUE),
							EquipmentSlotGroup.HEAD)
					.build())
			.equippableUnswappable(EquipmentSlot.HEAD));

	@Override
	public void onInitialize() {
		Registry.register(BuiltInRegistries.ITEM, CLE_BOUCLIER, BOUCLIER);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT)
				.register(contenu -> contenu.accept(BOUCLIER));

		Transport.initialiser();
		Lancer.initialiser();
		TeleportationWaystone.initialiser();
	}

	public static boolean porteBouclier(Player joueur) {
		return joueur.getItemBySlot(EquipmentSlot.HEAD).is(BOUCLIER);
	}
}

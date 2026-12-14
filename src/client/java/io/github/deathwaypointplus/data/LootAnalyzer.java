package io.github.deathwaypointplus.data;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class LootAnalyzer {
	public record RecoveryDiff(int totalStacks, int recoveredStacks, int missingStacks, Map<String, Integer> currentCounts) {
		public boolean isItemRecovered(ItemSnapshot snap) {
			return currentCounts.getOrDefault(snap.itemId(), 0) >= snap.count();
		}

		public int currentCountFor(ItemSnapshot snap) {
			return currentCounts.getOrDefault(snap.itemId(), 0);
		}
	}

	private LootAnalyzer() {
	}

	public static List<ItemSnapshot> captureInventory(LocalPlayer player) {
		List<ItemSnapshot> out = new ArrayList<>();
		if (player == null) {
			return out;
		}
		Inventory inv = player.getInventory();
		int mainSize = inv.getNonEquipmentItems().size();
		for (int i = 0; i < mainSize; i++) {
			ItemStack stack = inv.getItem(i);
			if (!stack.isEmpty()) {
				String label = i < 9 ? "Hotbar " + (i + 1) : "Slot " + (i + 1);
				out.add(snapshotStack(i, label, stack));
			}
		}

		EquipmentSlot[] equipSlots = {
				EquipmentSlot.HEAD,
				EquipmentSlot.CHEST,
				EquipmentSlot.LEGS,
				EquipmentSlot.FEET,
				EquipmentSlot.OFFHAND
		};
		int slotIndex = 100;
		for (EquipmentSlot eq : equipSlots) {
			ItemStack stack = player.getItemBySlot(eq);
			if (!stack.isEmpty()) {
				out.add(snapshotStack(slotIndex, formatSlot(eq), stack));
			}
			slotIndex++;
		}
		return out;
	}

	private static ItemSnapshot snapshotStack(int slot, String slotLabel, ItemStack stack) {
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		String baseName = stack.getItemName().getString();
		String hoverName = stack.getHoverName().getString();
		String customName = hoverName.equals(baseName) ? "" : hoverName;

		List<String> enchants = new ArrayList<>();
		ItemEnchantments map = stack.getEnchantments();
		if (map != null && !map.isEmpty()) {
			for (Object2IntMap.Entry<Holder<Enchantment>> entry : map.entrySet()) {
				enchants.add(Enchantment.getFullname(entry.getKey(), entry.getIntValue()).getString());
			}
		}

		int value = scoreItem(id, stack.getCount(), enchants.size());
		return new ItemSnapshot(
				slot,
				slotLabel,
				id,
				baseName,
				customName,
				stack.getCount(),
				stack.getDamageValue(),
				stack.getMaxDamage(),
				enchants,
				value
		);
	}

	public static int scoreItem(String itemId, int count, int enchantCount) {
		String id = itemId.toLowerCase(Locale.ROOT);
		int base;
		if (id.contains("elytra") || id.contains("nether_star") || id.contains("beacon") || id.contains("heavy_core") || id.contains("mace")) {
			base = 120;
		} else if (id.contains("netherite")) {
			base = 95;
		} else if (id.contains("shulker_box")) {
			base = 85;
		} else if (id.contains("totem_of_undying") || id.contains("trident") || id.contains("enchanted_golden_apple")) {
			base = 75;
		} else if (id.contains("diamond")) {
			base = 45;
		} else if (id.contains("emerald") || id.contains("gold") || id.contains("ancient_debris") || id.contains("ender_chest")) {
			base = 18;
		} else if (id.contains("iron") || id.contains("copper") || id.contains("bow") || id.contains("crossbow") || id.contains("shield")) {
			base = 10;
		} else {
			base = 2;
		}
		int stackBonus = Math.min(count, 64) * (base >= 45 ? 4 : 1);
		int enchantBonus = enchantCount * 22;
		return base + stackBonus + enchantBonus;
	}

	public static int totalLootScore(List<ItemSnapshot> items, int xpLevel) {
		int total = Math.min(xpLevel, 60) * 5;
		if (items != null) {
			for (ItemSnapshot item : items) {
				total += item.valueScore();
			}
		}
		return total;
	}

	public static String lootTierLabel(int score) {
		if (score >= 900) return "Mythic";
		if (score >= 450) return "High";
		if (score >= 160) return "Medium";
		if (score > 0) return "Light";
		return "Empty";
	}

	public static DeathRecord.HazardLevel classifyHazard(String cause) {
		if (cause == null) {
			return DeathRecord.HazardLevel.NONE;
		}
		String c = cause.toLowerCase(Locale.ROOT);
		if (c.contains("fell out of the world") || c.contains("void") || c.contains("didn't want to live in the same world")) {
			return DeathRecord.HazardLevel.VOID;
		}
		if (c.contains("lava") || c.contains("flames") || c.contains("burned") || c.contains("fire") || c.contains("magma") || c.contains("blaze")) {
			return DeathRecord.HazardLevel.LAVA_FIRE;
		}
		if (c.contains("blew up") || c.contains("blown up") || c.contains("explosion") || c.contains("creeper") || c.contains("intentional game design")) {
			return DeathRecord.HazardLevel.EXPLOSION;
		}
		return DeathRecord.HazardLevel.NONE;
	}

	public static String suggestCorpseRunTip(String cause, String dimension, DeathRecord.HazardLevel hazard) {
		if (hazard == DeathRecord.HazardLevel.VOID) {
			return "Void death: dropped items are likely gone. Check Last Safe Ground.";
		}
		if (hazard == DeathRecord.HazardLevel.LAVA_FIRE) {
			return "Bring Fire Resistance, water/blocks, and check for fireproof Netherite.";
		}
		if (hazard == DeathRecord.HazardLevel.EXPLOSION) {
			return "Bring a shield and blocks; crater may have scattered drops.";
		}
		String c = cause == null ? "" : cause.toLowerCase(Locale.ROOT);
		if (c.contains("drowned") || c.contains("water")) {
			return "Bring doors, Respiration gear, or Water Breathing.";
		}
		if (c.contains("warden") || c.contains("sonic")) {
			return "Bring wool blocks, snowballs, and sneak on approach.";
		}
		if (c.contains("fell") || c.contains("hit the ground") || c.contains("kinetic")) {
			return "Bring a water bucket, hay bale, or Feather Falling boots.";
		}
		if (c.contains("froze") || c.contains("frost") || c.contains("powder snow")) {
			return "Wear leather boots and carry a shovel or bucket.";
		}
		if ("minecraft:the_nether".equals(dimension)) {
			return "Wear one gold piece, pack cobble, and watch for Ghasts.";
		}
		if ("minecraft:the_end".equals(dimension)) {
			return "Carry Ender Pearls, building blocks, and a carved pumpkin.";
		}
		return "Pack food, spare blocks, and a shield before heading back.";
	}

	public static RecoveryDiff computeRecoveryDiff(DeathRecord record, LocalPlayer player) {
		Map<String, Integer> current = new HashMap<>();
		if (player != null) {
			for (ItemSnapshot snap : captureInventory(player)) {
				current.merge(snap.itemId(), snap.count(), Integer::sum);
			}
		}
		if (record == null || record.lostItems == null || record.lostItems.isEmpty()) {
			return new RecoveryDiff(0, 0, 0, current);
		}
		int recovered = 0;
		for (ItemSnapshot lost : record.lostItems) {
			if (current.getOrDefault(lost.itemId(), 0) >= lost.count()) {
				recovered++;
			}
		}
		int total = record.lostItems.size();
		return new RecoveryDiff(total, recovered, total - recovered, current);
	}

	private static String formatSlot(EquipmentSlot slot) {
		return switch (slot) {
			case HEAD -> "Helmet";
			case CHEST -> "Chestplate";
			case LEGS -> "Leggings";
			case FEET -> "Boots";
			case OFFHAND -> "Offhand";
			default -> slot.getName();
		};
	}
}

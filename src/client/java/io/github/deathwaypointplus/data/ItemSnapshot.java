package io.github.deathwaypointplus.data;

import java.util.List;

public record ItemSnapshot(
		int slot,
		String slotLabel,
		String itemId,
		String displayName,
		String customName,
		int count,
		int damage,
		int maxDamage,
		List<String> enchantments,
		int valueScore
) {
	public String label() {
		if (customName != null && !customName.isBlank() && !customName.equals(displayName)) {
			return customName + " (" + displayName + ")";
		}
		return displayName;
	}

	public boolean isDamaged() {
		return maxDamage > 0 && damage > 0;
	}

	public int durabilityPercent() {
		if (maxDamage <= 0) {
			return 100;
		}
		return Math.max(0, Math.min(100, (int) Math.round(((maxDamage - damage) * 100.0) / maxDamage)));
	}
}

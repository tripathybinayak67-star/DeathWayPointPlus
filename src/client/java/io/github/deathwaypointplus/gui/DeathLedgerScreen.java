package io.github.deathwaypointplus.gui;

import io.github.deathwaypointplus.config.ModConfig;
import io.github.deathwaypointplus.data.DeathRecord;
import io.github.deathwaypointplus.data.DeathStore;
import io.github.deathwaypointplus.data.ItemSnapshot;
import io.github.deathwaypointplus.data.LootAnalyzer;
import io.github.deathwaypointplus.data.PortalMath;
import io.github.deathwaypointplus.tracker.DeathTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class DeathLedgerScreen extends Screen {
	private enum Tab {
		HISTORY,
		ANALYTICS,
		SETTINGS
	}

	private enum Filter {
		ALL,
		OPEN,
		STARRED
	}

	private Tab currentTab = Tab.HISTORY;
	private Filter currentFilter = Filter.ALL;

	private List<DeathRecord> visibleDeaths = new ArrayList<>();
	private int selectedIndex = 0;
	private int listScroll = 0;
	private int itemScroll = 0;
	private String statusBanner = "";

	private EditBox noteBox;

	public DeathLedgerScreen() {
		super(Component.translatable("screen.deathwaypointplus.title"));
	}

	@Override
	protected void init() {
		super.init();
		refreshDeaths();
		rebuildWidgets();
	}

	private void refreshDeaths() {
		List<DeathRecord> all = DeathStore.get().getDeaths();
		List<DeathRecord> filtered = new ArrayList<>();
		for (DeathRecord r : all) {
			boolean match = switch (currentFilter) {
				case ALL -> true;
				case OPEN -> !r.recovered;
				case STARRED -> r.starred;
			};
			if (match) {
				filtered.add(r);
			}
		}
		visibleDeaths = filtered;
		if (visibleDeaths.isEmpty()) {
			selectedIndex = 0;
			listScroll = 0;
		} else {
			selectedIndex = Math.max(0, Math.min(selectedIndex, visibleDeaths.size() - 1));
		}
		itemScroll = 0;
	}

	@Override
	protected void rebuildWidgets() {
		clearWidgets();
		noteBox = null;

		int panelW = Math.min(540, width - 24);
		int panelX = (width - panelW) / 2;
		int topY = 16;

		// Top navigation tabs
		addRenderableWidget(Button.builder(Component.literal("History"), b -> switchTab(Tab.HISTORY))
				.bounds(panelX, topY, 74, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Analytics"), b -> switchTab(Tab.ANALYTICS))
				.bounds(panelX + 78, topY, 74, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Settings"), b -> switchTab(Tab.SETTINGS))
				.bounds(panelX + 156, topY, 74, 20).build());

		addRenderableWidget(Button.builder(Component.literal("Export MD"), b -> runExport(true))
				.bounds(panelX + panelW - 144, topY, 68, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Export CSV"), b -> runExport(false))
				.bounds(panelX + panelW - 72, topY, 72, 20).build());

		if (currentTab == Tab.HISTORY) {
			buildHistoryControls(panelX, panelW, topY + 26);
		} else if (currentTab == Tab.SETTINGS) {
			buildSettingsControls(panelX, panelW, topY + 32);
		}

		addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose())
				.bounds(panelX + panelW - 66, height - 26, 66, 20).build());
	}

	private void buildHistoryControls(int panelX, int panelW, int startY) {
		int leftW = Math.min(188, panelW / 3 + 12);
		addRenderableWidget(Button.builder(Component.literal("Filter: " + currentFilter.name()), b -> {
			Filter[] vals = Filter.values();
			currentFilter = vals[(currentFilter.ordinal() + 1) % vals.length];
			refreshDeaths();
			rebuildWidgets();
		}).bounds(panelX, startY, leftW, 18).build());

		DeathRecord sel = selectedRecord();
		if (sel == null) {
			return;
		}

		int rightX = panelX + leftW + 10;
		int rightW = panelW - leftW - 10;

		noteBox = new EditBox(font, rightX, startY + 76, Math.max(100, rightW - 58), 18, Component.literal("Note"));
		noteBox.setMaxLength(120);
		noteBox.setValue(sel.note == null ? "" : sel.note);
		addRenderableWidget(noteBox);

		addRenderableWidget(Button.builder(Component.literal("Save"), b -> {
			if (noteBox != null) {
				DeathStore.get().setNote(sel.id, noteBox.getValue());
				statusBanner = "Saved note for Death #" + sel.id;
			}
		}).bounds(rightX + rightW - 54, startY + 76, 54, 18).build());

		int btnY = height - 52;
		int bw = Math.max(52, (rightW - 18) / 4);
		addRenderableWidget(Button.builder(Component.literal("Pin Beam"), b -> {
			DeathStore.get().pinDeath(sel.id);
			ModConfig cfg = ModConfig.get();
			cfg.beamEnabled = true;
			cfg.save();
			statusBanner = "Pinned beam to Death #" + sel.id;
		}).bounds(rightX, btnY, bw, 18).build());

		addRenderableWidget(Button.builder(Component.literal("Share"), b -> {
			if (minecraft != null && minecraft.player != null && minecraft.player.connection != null) {
				String line = String.format("Death #%d at %s (%s) - %s",
						sel.id, sel.coordsString(), sel.shortDimension(), sel.cause);
				minecraft.player.connection.sendChat(line);
				statusBanner = "Shared Death #" + sel.id + " to chat";
			}
		}).bounds(rightX + bw + 4, btnY, bw, 18).build());

		addRenderableWidget(Button.builder(Component.literal("Copy"), b -> {
			if (minecraft != null) {
				minecraft.keyboardHandler.setClipboard(sel.coordsString() + " (" + sel.shortDimension() + ")");
				statusBanner = "Copied coordinates to clipboard";
			}
		}).bounds(rightX + (bw + 4) * 2, btnY, bw, 18).build());

		addRenderableWidget(Button.builder(Component.literal(sel.starred ? "Unstar" : "Star"), b -> {
			DeathStore.get().toggleStar(sel.id);
			refreshDeaths();
			rebuildWidgets();
		}).bounds(rightX + (bw + 4) * 3, btnY, bw, 18).build());

		int btnY2 = height - 30;
		addRenderableWidget(Button.builder(Component.literal(sel.recovered ? "Recovered" : "Mark Rec"), b -> {
			DeathStore.get().markRecovered(sel.id);
			refreshDeaths();
			rebuildWidgets();
		}).bounds(rightX, btnY2, bw, 18).build());

		addRenderableWidget(Button.builder(Component.literal("Portal Pin"), b -> {
			boolean pinned = DeathTracker.get().togglePortalTargetPinned();
			statusBanner = "Cross-dimension Portal Beam: " + (pinned ? "ON" : "OFF");
		}).bounds(rightX + bw + 4, btnY2, bw, 18).build());

		addRenderableWidget(Button.builder(Component.literal("Delete"), b -> {
			DeathStore.get().deleteDeath(sel.id);
			refreshDeaths();
			rebuildWidgets();
			statusBanner = "Deleted record";
		}).bounds(rightX + (bw + 4) * 2, btnY2, bw, 18).build());
	}

	private void buildSettingsControls(int panelX, int panelW, int startY) {
		ModConfig cfg = ModConfig.get();
		int colW = (panelW - 12) / 2;
		int rightX = panelX + colW + 12;
		int rowH = 24;

		addToggle(panelX, startY, colW, "Death Beam", cfg.beamEnabled, () -> cfg.beamEnabled = !cfg.beamEnabled);
		addToggle(rightX, startY, colW, "Multi-Beam Mode", cfg.multiBeamMode, () -> cfg.multiBeamMode = !cfg.multiBeamMode);

		addToggle(panelX, startY + rowH, colW, "3D Hologram Tag", cfg.showHologramLabel, () -> cfg.showHologramLabel = !cfg.showHologramLabel);
		addToggle(rightX, startY + rowH, colW, "Ground Ring", cfg.showGroundRing, () -> cfg.showGroundRing = !cfg.showGroundRing);

		addToggle(panelX, startY + rowH * 2, colW, "Last Safe Anchor", cfg.showSafeAnchor, () -> cfg.showSafeAnchor = !cfg.showSafeAnchor);
		addToggle(rightX, startY + rowH * 2, colW, "Black-Box 10s Trail", cfg.showBlackBoxTrail, () -> cfg.showBlackBoxTrail = !cfg.showBlackBoxTrail);

		addToggle(panelX, startY + rowH * 3, colW, "Compass HUD", cfg.compassHudEnabled, () -> cfg.compassHudEnabled = !cfg.compassHudEnabled);
		addToggle(rightX, startY + rowH * 3, colW, "Despawn Timer", cfg.despawnTimerEnabled, () -> cfg.despawnTimerEnabled = !cfg.despawnTimerEnabled);

		addToggle(panelX, startY + rowH * 4, colW, "Pause Unloaded Timer", cfg.pauseDespawnWhenUnloaded, () -> cfg.pauseDespawnWhenUnloaded = !cfg.pauseDespawnWhenUnloaded);
		addToggle(rightX, startY + rowH * 4, colW, "Cursed Zone Alerts", cfg.cursedZoneAlerts, () -> cfg.cursedZoneAlerts = !cfg.cursedZoneAlerts);

		addToggle(panelX, startY + rowH * 5, colW, "Breadcrumb Trail", cfg.breadcrumbTrailEnabled, () -> cfg.breadcrumbTrailEnabled = !cfg.breadcrumbTrailEnabled);
		addToggle(rightX, startY + rowH * 5, colW, "Audio Sonar Ping", cfg.audioSonarEnabled, () -> cfg.audioSonarEnabled = !cfg.audioSonarEnabled);

		addToggle(panelX, startY + rowH * 6, colW, "Auto-Clear on Arrival", cfg.autoClearOnArrival, () -> cfg.autoClearOnArrival = !cfg.autoClearOnArrival);
		addRenderableWidget(Button.builder(Component.literal("Beam Color: " + cfg.colorMode.name()), b -> {
			cfg.cycleColorMode();
			rebuildWidgets();
		}).bounds(rightX, startY + rowH * 6, colW, 20).build());
	}

	private void addToggle(int x, int y, int w, String label, boolean state, Runnable flipper) {
		String text = label + ": " + (state ? "ON" : "OFF");
		addRenderableWidget(Button.builder(Component.literal(text), b -> {
			flipper.run();
			ModConfig.get().save();
			rebuildWidgets();
		}).bounds(x, y, w, 20).build());
	}

	private void switchTab(Tab next) {
		currentTab = next;
		rebuildWidgets();
	}

	private void runExport(boolean markdown) {
		try {
			Path p = markdown ? DeathStore.get().exportMarkdown() : DeathStore.get().exportCsv();
			statusBanner = "Exported: " + p.getFileName();
		} catch (Exception e) {
			statusBanner = "Export error: " + e.getMessage();
		}
	}

	private DeathRecord selectedRecord() {
		if (visibleDeaths.isEmpty() || selectedIndex < 0 || selectedIndex >= visibleDeaths.size()) {
			return null;
		}
		return visibleDeaths.get(selectedIndex);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		graphics.fill(0, 0, width, height, 0xCC0B0E17);

		int panelW = Math.min(540, width - 24);
		int panelX = (width - panelW) / 2;

		graphics.fill(panelX - 6, 10, panelX + panelW + 6, height - 8, 0xDD131826);
		graphics.outline(panelX - 6, 10, panelW + 12, height - 18, 0xFF31415E);

		if (currentTab == Tab.HISTORY) {
			renderHistoryTab(graphics, panelX, panelW, 42);
		} else if (currentTab == Tab.ANALYTICS) {
			renderAnalyticsTab(graphics, panelX, panelW, 46);
		} else {
			graphics.text(font, "Configure beam visuals, navigation helpers, and despawn tracking.", panelX, 38, 0xFF9EB2CC);
		}

		if (!statusBanner.isBlank()) {
			graphics.text(font, statusBanner, panelX, height - 20, 0xFF66E0FF);
		}

		super.extractRenderState(graphics);
	}

	private void renderHistoryTab(GuiGraphicsExtractor graphics, int panelX, int panelW, int startY) {
		int leftW = Math.min(188, panelW / 3 + 12);
		int listTop = startY + 22;
		int listBottom = height - 30;
		int rowH = 30;

		graphics.fill(panelX, listTop, panelX + leftW, listBottom, 0xAA0E121D);
		graphics.outline(panelX, listTop, leftW, listBottom - listTop, 0xFF28354D);

		int maxVisible = Math.max(1, (listBottom - listTop - 4) / rowH);
		if (visibleDeaths.isEmpty()) {
			graphics.centeredText(font, "No deaths recorded", panelX + leftW / 2, listTop + 20, 0xFF8A99B0);
		} else {
			for (int i = 0; i < maxVisible; i++) {
				int idx = listScroll + i;
				if (idx >= visibleDeaths.size()) {
					break;
				}
				DeathRecord r = visibleDeaths.get(idx);
				int ry = listTop + 2 + i * rowH;
				boolean sel = (idx == selectedIndex);
				graphics.fill(panelX + 2, ry, panelX + leftW - 2, ry + rowH - 2, sel ? 0xCC1E3552 : 0x77161D2C);
				if (sel) {
					graphics.outline(panelX + 2, ry, leftW - 4, rowH - 2, 0xFF4CE1FF);
				}

				String title = (r.starred ? "* " : "") + "#" + r.id + " " + r.shortDimension() + (r.recovered ? " [OK]" : "");
				graphics.text(font, trim(title, leftW - 10), panelX + 6, ry + 4, r.recovered ? 0xFF7BE89A : 0xFFEAF3FF);
				String sub = r.coordsString() + " · " + r.lostItems.size() + " stacks";
				graphics.text(font, trim(sub, leftW - 10), panelX + 6, ry + 16, 0xFF93A7C4);
			}
		}

		DeathRecord sel = selectedRecord();
		if (sel == null) {
			return;
		}

		int rightX = panelX + leftW + 10;
		int rightW = panelW - leftW - 10;

		String header = "Death #" + sel.id + " · " + sel.timestamp;
		graphics.text(font, header, rightX, startY + 2, 0xFF4CE1FF);
		graphics.text(font, "Coords: " + sel.coordsString() + " (" + sel.shortDimension() + ", " + sel.biome + ")", rightX, startY + 14, 0xFFE4ECF7);
		graphics.text(font, trim("Cause: " + sel.cause, rightW), rightX, startY + 26, 0xFFFFB4B4);

		String meta = "XP: " + sel.xpLevel + " · Loot: " + sel.lootScore + " (" + LootAnalyzer.lootTierLabel(sel.lootScore) + ")";
		if (sel.hazardLevel != DeathRecord.HazardLevel.NONE) {
			meta += " · RISK: " + sel.hazardLevel.name();
		}
		graphics.text(font, trim(meta, rightW), rightX, startY + 38, 0xFFFFD166);

		String tip = sel.recoveryTip != null ? sel.recoveryTip : "";
		if (minecraft != null && minecraft.level != null) {
			String curDim = minecraft.level.dimension().identifier().toString();
			Optional<PortalMath.PortalTarget> portal = PortalMath.convertForDimension(sel, curDim);
			if (portal.isPresent()) {
				tip = "Portal Link -> " + portal.get().coordsString() + " | " + tip;
			}
		}
		graphics.text(font, trim("Tip: " + tip, rightW), rightX, startY + 50, 0xFF9CE8C2);
		graphics.text(font, "Note:", rightX, startY + 64, 0xFFAAB8D0);

		// Lost Inventory + Live Recovery Diff panel
		int invTop = startY + 98;
		int invBottom = height - 58;
		graphics.fill(rightX, invTop, rightX + rightW, invBottom, 0xAA0E121D);
		graphics.outline(rightX, invTop, rightW, invBottom - invTop, 0xFF28354D);

		LootAnalyzer.RecoveryDiff diff = LootAnalyzer.computeRecoveryDiff(sel, minecraft != null ? minecraft.player : null);
		String invHeader = String.format("Lost Inventory (%d stacks) · Live Diff: %d recovered, %d missing",
				sel.lostItems.size(), diff.recoveredStacks(), diff.missingStacks());
		graphics.text(font, trim(invHeader, rightW - 10), rightX + 6, invTop + 5, 0xFFD2E4FA);

		int itemY = invTop + 18;
		int itemRowH = 13;
		int maxItems = Math.max(1, (invBottom - itemY - 4) / itemRowH);
		if (sel.lostItems.isEmpty()) {
			graphics.text(font, "No items were in inventory at death.", rightX + 6, itemY + 4, 0xFF8090A8);
		} else {
			for (int i = 0; i < maxItems; i++) {
				int idx = itemScroll + i;
				if (idx >= sel.lostItems.size()) {
					break;
				}
				ItemSnapshot item = sel.lostItems.get(idx);
				boolean rec = diff.isItemRecovered(item);
				String badge = rec ? "[OK] " : "[--] ";
				StringBuilder row = new StringBuilder();
				row.append(badge).append(item.count()).append("x ").append(item.label());
				if (!item.enchantments().isEmpty()) {
					row.append(" [").append(String.join(", ", item.enchantments())).append("]");
				} else if (item.isDamaged()) {
					row.append(" (").append(item.durabilityPercent()).append("%)");
				}
				int color = rec ? 0xFF7BE89A : 0xFFE5ECF5;
				graphics.text(font, trim(row.toString(), rightW - 12), rightX + 6, itemY + i * itemRowH, color);
			}
		}
	}

	private void renderAnalyticsTab(GuiGraphicsExtractor graphics, int panelX, int panelW, int startY) {
		DeathStore.DeathStats s = DeathStore.get().computeStats();
		graphics.text(font, "World Survival & Death Analytics", panelX, startY, 0xFF4CE1FF);

		int cardW = (panelW - 10) / 2;
		drawStatCard(graphics, panelX, startY + 18, cardW, 40, "Total Deaths", s.totalDeaths() + " (" + s.recoveredCount() + " recovered)");
		drawStatCard(graphics, panelX + cardW + 10, startY + 18, cardW, 40, "Current Survival Streak", DeathTracker.formatDuration(s.currentStreakSeconds()));

		drawStatCard(graphics, panelX, startY + 64, cardW, 40, "Longest Survival Streak", DeathTracker.formatDuration(s.longestStreakSeconds()));
		drawStatCard(graphics, panelX + cardW + 10, startY + 64, cardW, 40, "Average Recovery Time", DeathTracker.formatDuration(s.avgRecoverySeconds()));

		drawStatCard(graphics, panelX, startY + 110, cardW, 40, "Deadliest Cause", s.deadliestCause());
		drawStatCard(graphics, panelX + cardW + 10, startY + 110, cardW, 40, "Deadliest Dimension", s.deadliestDimension());

		drawStatCard(graphics, panelX, startY + 156, cardW, 40, "Deadliest Elevation Band", s.deadliestYBand());
		drawStatCard(graphics, panelX + cardW + 10, startY + 156, cardW, 40, "Cursed Zones (2+ Deaths)", String.valueOf(s.cursedZoneCount()));
	}

	private void drawStatCard(GuiGraphicsExtractor graphics, int x, int y, int w, int h, String label, String value) {
		graphics.fill(x, y, x + w, y + h, 0xAA0E121D);
		graphics.outline(x, y, w, h, 0xFF2B3B56);
		graphics.text(font, label, x + 8, y + 7, 0xFF93A7C4);
		graphics.text(font, trim(value, w - 16), x + 8, y + 21, 0xFFEAF4FF);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (currentTab == Tab.HISTORY && event.isLeftMouse()) {
			int panelW = Math.min(540, width - 24);
			int panelX = (width - panelW) / 2;
			int leftW = Math.min(188, panelW / 3 + 12);
			int listTop = 64;
			int listBottom = height - 30;
			double mx = event.x();
			double my = event.y();

			if (mx >= panelX && mx <= panelX + leftW && my >= listTop && my <= listBottom) {
				int clicked = listScroll + (int) ((my - listTop - 2) / 30);
				if (clicked >= 0 && clicked < visibleDeaths.size()) {
					selectedIndex = clicked;
					itemScroll = 0;
					rebuildWidgets();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (currentTab == Tab.HISTORY) {
			int panelW = Math.min(540, width - 24);
			int panelX = (width - panelW) / 2;
			int leftW = Math.min(188, panelW / 3 + 12);
			int delta = scrollY > 0 ? -1 : 1;

			if (mouseX >= panelX && mouseX <= panelX + leftW) {
				int maxScroll = Math.max(0, visibleDeaths.size() - 5);
				listScroll = Math.max(0, Math.min(maxScroll, listScroll + delta));
				return true;
			}
			DeathRecord sel = selectedRecord();
			if (sel != null && mouseX > panelX + leftW) {
				int maxItemScroll = Math.max(0, sel.lostItems.size() - 5);
				itemScroll = Math.max(0, Math.min(maxItemScroll, itemScroll + delta));
				return true;
			}
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private String trim(String text, int maxPx) {
		if (text == null) return "";
		if (font.width(text) <= maxPx) {
			return text;
		}
		return font.plainSubstrByWidth(text, Math.max(10, maxPx - 8)) + "...";
	}
}

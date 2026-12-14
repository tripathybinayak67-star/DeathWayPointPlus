package io.github.deathwaypointplus.render;

import io.github.deathwaypointplus.config.ModConfig;
import io.github.deathwaypointplus.data.DeathRecord;
import io.github.deathwaypointplus.data.DeathStore;
import io.github.deathwaypointplus.data.PortalMath;
import io.github.deathwaypointplus.tracker.DeathTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

import java.util.Optional;

public final class CompassHud {
	private CompassHud() {
	}

	public static void extract(GuiGraphicsExtractor graphics) {
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		if (player == null || client.level == null) {
			return;
		}

		ModConfig cfg = ModConfig.get();
		Font font = client.font;
		int screenW = graphics.guiWidth();
		int centerX = screenW / 2;
		int topY = 8;

		Optional<DeathRecord> activeOpt = DeathStore.get().getActiveWaypoint();
		if (cfg.compassHudEnabled && activeOpt.isPresent()) {
			DeathRecord active = activeOpt.get();
			String currentDim = client.level.dimension().identifier().toString();
			boolean sameDim = currentDim.equals(active.dimension);
			Optional<PortalMath.PortalTarget> portalOpt = sameDim
					? Optional.empty()
					: PortalMath.convertForDimension(active, currentDim);

			if (sameDim || portalOpt.isPresent()) {
				double tx = sameDim ? active.x : portalOpt.get().x();
				double ty = sameDim ? active.y : portalOpt.get().y();
				double tz = sameDim ? active.z : portalOpt.get().z();
				drawCompassStrip(graphics, font, player, centerX, topY, tx, ty, tz, active, sameDim);
				topY += 32;
			}
		}

		int cursed = DeathTracker.get().getCursedZoneCount();
		if (cfg.cursedZoneAlerts && cursed >= 2) {
			String warning = "CURSED GROUND: " + cursed + " prior deaths nearby";
			int w = font.width(warning) + 14;
			int x0 = centerX - w / 2;
			graphics.fill(x0, topY, x0 + w, topY + 14, 0xB8320D14);
			graphics.outline(x0, topY, w, 14, 0xFFFF5A5A);
			graphics.centeredText(font, warning, centerX, topY + 3, 0xFFFFB0B0);
		}
	}

	private static void drawCompassStrip(
			GuiGraphicsExtractor graphics,
			Font font,
			LocalPlayer player,
			int centerX,
			int y,
			double tx,
			double ty,
			double tz,
			DeathRecord rec,
			boolean sameDim
	) {
		int halfW = 92;
		int x0 = centerX - halfW;
		int x1 = centerX + halfW;

		graphics.fill(x0, y, x1, y + 16, 0x9910141F);
		graphics.outline(x0, y, halfW * 2, 16, 0x883A4E6C);

		float yaw = Mth.wrapDegrees(player.getYRot());
		drawCardinal(graphics, font, centerX, y + 4, halfW, yaw, 180.0f, "N");
		drawCardinal(graphics, font, centerX, y + 4, halfW, yaw, -90.0f, "E");
		drawCardinal(graphics, font, centerX, y + 4, halfW, yaw, 0.0f, "S");
		drawCardinal(graphics, font, centerX, y + 4, halfW, yaw, 90.0f, "W");

		double dx = tx - player.getX();
		double dz = tz - player.getZ();
		float targetYaw = (float) (Math.toDegrees(Math.atan2(-dx, dz)));
		float rel = Mth.wrapDegrees(targetYaw - yaw);
		float clamped = Math.clamp(rel, -90.0f, 90.0f);
		int pipX = centerX + (int) ((clamped / 90.0f) * (halfW - 10));
		int pipColor = sameDim ? 0xFF4CE1FF : 0xFFD06BFF;

		graphics.fill(pipX - 3, y + 2, pipX + 3, y + 14, pipColor);
		graphics.centeredText(font, sameDim ? "X" : "P", pipX, y + 4, 0xFF0A0E16);

		int dist = (int) Math.round(Math.sqrt(dx * dx + Math.pow(ty - player.getY(), 2) + dz * dz));
		int dy = (int) Math.floor(ty) - player.blockPosition().getY();
		String elev = dy > 3 ? " ▲+" + dy : (dy < -3 ? " ▼" + dy : " ●");

		StringBuilder info = new StringBuilder();
		if (sameDim) {
			info.append("Death #").append(rec.id).append(" · ").append(dist).append("m").append(elev);
		} else {
			info.append("Portal -> #").append(rec.id).append(" · ").append(dist).append("m");
		}

		int infoColor = 0xFFE5F6FF;
		if (ModConfig.get().despawnTimerEnabled && !rec.recovered) {
			double rem = rec.remainingDespawnSeconds();
			if (rem <= 0.0) {
				info.append(" · DESPAWNED?");
				infoColor = 0xFFFF7070;
			} else {
				int mins = (int) (rem / 60);
				int secs = (int) (rem % 60);
				info.append(String.format(" · %d:%02d", mins, secs));
				if (rem < 60.0) {
					infoColor = 0xFFFF6B6B;
				} else if (rem < 150.0) {
					infoColor = 0xFFFFD166;
				}
			}
		}

		graphics.centeredText(font, info.toString(), centerX, y + 19, infoColor);
	}

	private static void drawCardinal(
			GuiGraphicsExtractor graphics,
			Font font,
			int centerX,
			int y,
			int halfW,
			float playerYaw,
			float dirYaw,
			String label
	) {
		float diff = Mth.wrapDegrees(dirYaw - playerYaw);
		if (Math.abs(diff) > 84.0f) {
			return;
		}
		int px = centerX + (int) ((diff / 90.0f) * (halfW - 10));
		graphics.centeredText(font, label, px, y, 0xFFAAB8D0);
	}
}

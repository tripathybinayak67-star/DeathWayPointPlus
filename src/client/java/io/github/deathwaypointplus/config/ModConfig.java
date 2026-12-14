package io.github.deathwaypointplus.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ModConfig {
	public enum ColorMode {
		DIMENSION,
		HAZARD,
		CUSTOM
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path CONFIG_PATH = FabricLoader.getInstance()
			.getConfigDir()
			.resolve("deathwaypointplus")
			.resolve("config.json");

	public boolean beamEnabled = true;
	public boolean multiBeamMode = false;
	public int multiBeamLimit = 4;
	public float beamInnerRadius = 0.16f;
	public float beamOuterRadius = 0.28f;
	public int beamHeight = 320;
	public ColorMode colorMode = ColorMode.DIMENSION;
	public int customBeamColor = 0x4CE1FF;
	public boolean showHologramLabel = true;
	public boolean showGroundRing = true;
	public boolean showSafeAnchor = true;
	public boolean showBlackBoxTrail = true;

	public boolean compassHudEnabled = true;
	public boolean despawnTimerEnabled = true;
	public boolean pauseDespawnWhenUnloaded = true;
	public boolean cursedZoneAlerts = true;
	public double cursedZoneRadius = 24.0;

	public boolean breadcrumbTrailEnabled = false;
	public boolean audioSonarEnabled = false;
	public float sonarVolume = 0.45f;

	public boolean autoClearOnArrival = true;
	public double arrivalRadius = 5.5;
	public boolean chatSummaryOnDeath = true;
	public int maxHistoryPerWorld = 250;

	private static ModConfig instance;

	public static ModConfig get() {
		if (instance == null) {
			instance = load();
		}
		return instance;
	}

	public static ModConfig load() {
		if (Files.exists(CONFIG_PATH)) {
			try {
				String raw = Files.readString(CONFIG_PATH);
				ModConfig parsed = GSON.fromJson(raw, ModConfig.class);
				if (parsed != null) {
					parsed.clamp();
					return parsed;
				}
			} catch (Exception ignored) {
			}
		}
		ModConfig defaults = new ModConfig();
		defaults.save();
		return defaults;
	}

	public void save() {
		clamp();
		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			Files.writeString(CONFIG_PATH, GSON.toJson(this));
		} catch (IOException ignored) {
		}
	}

	public void cycleColorMode() {
		ColorMode[] values = ColorMode.values();
		colorMode = values[(colorMode.ordinal() + 1) % values.length];
		save();
	}

	private void clamp() {
		multiBeamLimit = Math.max(1, Math.min(12, multiBeamLimit));
		beamInnerRadius = Math.max(0.05f, Math.min(0.6f, beamInnerRadius));
		beamOuterRadius = Math.max(beamInnerRadius + 0.04f, Math.min(1.0f, beamOuterRadius));
		beamHeight = Math.max(48, Math.min(512, beamHeight));
		cursedZoneRadius = Math.max(8.0, Math.min(96.0, cursedZoneRadius));
		arrivalRadius = Math.max(2.0, Math.min(20.0, arrivalRadius));
		sonarVolume = Math.max(0.05f, Math.min(1.0f, sonarVolume));
		maxHistoryPerWorld = Math.max(20, Math.min(2000, maxHistoryPerWorld));
		if (colorMode == null) {
			colorMode = ColorMode.DIMENSION;
		}
	}
}

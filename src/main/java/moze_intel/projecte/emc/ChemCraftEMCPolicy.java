package moze_intel.projecte.emc;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import moze_intel.projecte.PECore;
import moze_intel.projecte.api.nss.NSSItem;
import moze_intel.projecte.api.nss.NormalizedSimpleStack;
import moze_intel.projecte.config.ProjectEConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

/** Strict ChemCraft policy applied at both mapper collection and final EMC-map boundaries. */
public final class ChemCraftEMCPolicy {

	private static final Gson GSON = new Gson();
	private static Set<ResourceLocation> whitelist = Set.of();
	private static Set<ResourceLocation> blacklist = Set.of();
	private static Map<ResourceLocation, Long> customValues = Map.of();
	private static boolean loaded;

	private ChemCraftEMCPolicy() {
	}

	public static void load() {
		whitelist = readItemList("emc_whitelist.json");
		blacklist = readItemList("item_blacklist.json");
		customValues = readCustomValues();
		loaded = true;
	}

	public static boolean isLoaded() {
		return loaded;
	}

	public static boolean isAllowed(@Nullable NormalizedSimpleStack item) {
		if (!(item instanceof NSSItem nssItem)) {
			return false;
		}
		if (!nssItem.representsTag()) {
			return isAllowed(nssItem.getResourceLocation());
		}
		// A tag is allowed only when it resolves to a non-empty set of explicitly allowed items.
		Set<ResourceLocation> members = new HashSet<>();
		nssItem.forEachElement(element -> {
			if (element instanceof NSSItem member && !member.representsTag()) {
				members.add(member.getResourceLocation());
			}
		});
		return !members.isEmpty() && members.stream().allMatch(ChemCraftEMCPolicy::isAllowed);
	}

	public static boolean isAllowed(ResourceLocation item) {
		return isAllowed(item, whitelist, blacklist, customValues);
	}

	static boolean isAllowed(ResourceLocation item, Set<ResourceLocation> permitted, Set<ResourceLocation> denied, Map<ResourceLocation, Long> values) {
		return !denied.contains(item) && permitted.contains(item) && !Long.valueOf(0).equals(values.get(item));
	}

	public static boolean isRegistryItemAllowed(ResourceLocation item) {
		return isAllowed(item) && ForgeRegistries.ITEMS.containsKey(item);
	}

	public static Map<ResourceLocation, Long> getCustomValues() {
		return customValues;
	}

	public static String fingerprint() {
		String canonical = "whitelist=" + whitelist.stream().map(ResourceLocation::toString).sorted().toList() +
				";blacklist=" + blacklist.stream().map(ResourceLocation::toString).sorted().toList() +
				";custom=" + customValues.entrySet().stream().sorted(Map.Entry.comparingByKey())
				.map(entry -> entry.getKey() + "=" + entry.getValue()).toList();
		try {
			byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
			return java.util.HexFormat.of().formatHex(digest);
		} catch (java.security.NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 is unavailable", ex);
		}
	}

	private static Set<ResourceLocation> readItemList(String fileName) {
		JsonObject root = readObject(fileName, "{\"items\":[]}");
		Set<ResourceLocation> result = new HashSet<>();
		if (!root.has("items") || !root.get("items").isJsonArray()) {
			PECore.LOGGER.warn("{} must contain an 'items' array; ignoring its contents", fileName);
			return result;
		}
		for (JsonElement item : root.getAsJsonArray("items")) {
			if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) {
				PECore.LOGGER.warn("Ignoring non-string item entry in {}: {}", fileName, item);
				continue;
			}
			parseId(item.getAsString(), fileName).ifPresent(result::add);
		}
		return result;
	}

	private static Map<ResourceLocation, Long> readCustomValues() {
		JsonObject root = readObject("custom_emc.json", "{}");
		Map<ResourceLocation, Long> result = new HashMap<>();
		// Preserve compatibility with ProjectE's former {"entries":[{"item":"...","emc":...}]} format.
		if (root.has("entries") && root.get("entries").isJsonArray()) {
			for (JsonElement element : root.getAsJsonArray("entries")) {
				if (!element.isJsonObject()) {
					continue;
				}
				JsonObject entry = element.getAsJsonObject();
				if (entry.has("item") && entry.get("item").isJsonPrimitive() && entry.get("item").getAsJsonPrimitive().isString() && entry.has("emc")) {
					addCustomValue(result, entry.get("item").getAsString(), entry.get("emc"), "custom_emc.json");
				}
			}
		} else {
			for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
				if (entry.getKey().equals("__comment")) {
					continue;
				}
				addCustomValue(result, entry.getKey(), entry.getValue(), "custom_emc.json");
			}
		}
		return result;
	}

	private static void addCustomValue(Map<ResourceLocation, Long> result, String idText, JsonElement value, String fileName) {
		// ProjectE's legacy format can include NBT; exclusions apply to the item registry ID as a whole.
		String itemId = idText.split("\\{", 2)[0];
		parseId(itemId, fileName).ifPresent(id -> {
			try {
				long emc = value.getAsLong();
				if (emc < 0) {
					PECore.LOGGER.warn("Ignoring negative EMC value for {} in {}", id, fileName);
				} else {
					result.put(id, emc);
				}
			} catch (RuntimeException ex) {
				PECore.LOGGER.warn("Ignoring invalid EMC value for {} in {}: {}", id, fileName, value);
			}
		});
	}

	private static java.util.Optional<ResourceLocation> parseId(String value, String fileName) {
		try {
			ResourceLocation id = new ResourceLocation(value);
			if (!ForgeRegistries.ITEMS.containsKey(id)) {
				PECore.LOGGER.warn("Item {} from {} is not present in the loaded item registry", id, fileName);
				return java.util.Optional.empty();
			}
			return java.util.Optional.of(id);
		} catch (RuntimeException ex) {
			PECore.LOGGER.warn("Ignoring invalid item registry ID '{}' in {}", value, fileName);
			return java.util.Optional.empty();
		}
	}

	private static JsonObject readObject(String fileName, String defaults) {
		Path path = ProjectEConfig.CONFIG_DIR.resolve(fileName);
		try {
			Files.createDirectories(path.getParent());
			if (Files.notExists(path)) {
				Files.writeString(path, defaults + System.lineSeparator(), StandardCharsets.UTF_8);
				PECore.LOGGER.info("Created {}", path);
			}
			JsonElement parsed = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), JsonElement.class);
			if (parsed != null && parsed.isJsonObject()) {
				return parsed.getAsJsonObject();
			}
			PECore.LOGGER.warn("{} must contain a JSON object; using an empty configuration", path);
		} catch (IOException | JsonParseException ex) {
			PECore.LOGGER.error("Could not load {}", path, ex);
		}
		return new JsonObject();
	}
}

package moze_intel.projecte.emc;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Set;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import moze_intel.projecte.api.mapper.arithmetic.IValueArithmetic;
import moze_intel.projecte.api.mapper.collector.IExtendedMappingCollector;
import moze_intel.projecte.api.nss.NSSItem;
import moze_intel.projecte.api.nss.NormalizedSimpleStack;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class ChemCraftEMCPolicyTest {

	private static ResourceLocation id(String value) {
		return new ResourceLocation(value);
	}

	@Test
	void onlyExplicitlyWhitelistedItemsAreEligible() {
		assertTrue(ChemCraftEMCPolicy.isAllowed(id("minecraft:diamond"), Set.of(id("minecraft:diamond")), Set.of(), Map.of()));
		assertFalse(ChemCraftEMCPolicy.isAllowed(id("minecraft:emerald"), Set.of(id("minecraft:diamond")), Set.of(), Map.of()));
	}

	@Test
	void blacklistOverridesWhitelistAndCustomValue() {
		ResourceLocation item = id("mekanism:ingot_refined_obsidian");
		assertFalse(ChemCraftEMCPolicy.isAllowed(item, Set.of(item), Set.of(item), Map.of(item, 4096L)));
	}

	@Test
	void zeroCustomValueExcludesAnOtherwiseWhitelistedItem() {
		ResourceLocation item = id("ad_astra:desh_ingot");
		assertFalse(ChemCraftEMCPolicy.isAllowed(item, Set.of(item), Set.of(), Map.of(item, 0L)));
	}

	@Test
	void positiveCustomValueDoesNotGrantWhitelistEligibility() {
		ResourceLocation item = id("addictives:sample_item");
		assertFalse(ChemCraftEMCPolicy.isAllowed(item, Set.of(), Set.of(), Map.of(item, 12L)));
		assertTrue(ChemCraftEMCPolicy.isAllowed(item, Set.of(item), Set.of(), Map.of(item, 12L)));
	}

	@Test
	void mapperCollectorRejectsRecipesWithUnlistedOutputsOrIngredients() {
		ResourceLocation allowedId = id("chemcraft:allowed_material");
		ResourceLocation unlistedId = id("chemcraft:unlisted_component");
		NormalizedSimpleStack allowed = NSSItem.createItem(allowedId);
		NormalizedSimpleStack unlisted = NSSItem.createItem(unlistedId);
		LongArithmetic arithmetic = new LongArithmetic();
		RecordingCollector inner = new RecordingCollector(arithmetic);
		PolicyMappingCollector<LongArithmetic> policy = new PolicyMappingCollector<>(inner, item -> item.equals(allowed));

		policy.addConversion(1, allowed, Map.of(allowed, 1));
		policy.addConversion(1, unlisted, Map.of(allowed, 1));
		policy.addConversion(1, allowed, Map.of(unlisted, 1));
		policy.setValueBefore(unlisted, 99L);

		assertTrue(inner.conversions.size() == 1);
		assertTrue(inner.values.isEmpty());
	}

	private static final class LongArithmetic implements IValueArithmetic<Long> {
		@Override public boolean isZero(Long value) { return value == 0; }
		@Override public Long getZero() { return 0L; }
		@Override public Long add(Long a, Long b) { return a + b; }
		@Override public Long mul(long a, Long b) { return a * b; }
		@Override public Long div(Long a, long b) { return a / b; }
		@Override public Long getFree() { return Long.MIN_VALUE; }
		@Override public boolean isFree(Long value) { return value == Long.MIN_VALUE; }
	}

	private static final class RecordingCollector implements IExtendedMappingCollector<NormalizedSimpleStack, Long, LongArithmetic> {
		private final LongArithmetic arithmetic;
		private final List<NormalizedSimpleStack> conversions = new ArrayList<>();
		private final Map<NormalizedSimpleStack, Long> values = new HashMap<>();

		private RecordingCollector(LongArithmetic arithmetic) { this.arithmetic = arithmetic; }
		@Override public void addConversion(int outnumber, NormalizedSimpleStack output, Map<NormalizedSimpleStack, Integer> ingredients, LongArithmetic ignored) { conversions.add(output); }
		@Override public void addConversion(int outnumber, NormalizedSimpleStack output, Iterable<NormalizedSimpleStack> ingredients, LongArithmetic ignored) { conversions.add(output); }
		@Override public void addConversion(int outnumber, NormalizedSimpleStack output, Map<NormalizedSimpleStack, Integer> ingredients) { conversions.add(output); }
		@Override public void addConversion(int outnumber, NormalizedSimpleStack output, Iterable<NormalizedSimpleStack> ingredients) { conversions.add(output); }
		@Override public void setValueFromConversion(int outnumber, NormalizedSimpleStack output, Iterable<NormalizedSimpleStack> ingredients) { values.put(output, 1L); }
		@Override public void setValueFromConversion(int outnumber, NormalizedSimpleStack output, Map<NormalizedSimpleStack, Integer> ingredients) { values.put(output, 1L); }
		@Override public void setValueBefore(NormalizedSimpleStack item, Long value) { values.put(item, value); }
		@Override public void setValueAfter(NormalizedSimpleStack item, Long value) { values.put(item, value); }
		@Override public void finishCollection() { }
		@Override public LongArithmetic getArithmetic() { return arithmetic; }
	}
}

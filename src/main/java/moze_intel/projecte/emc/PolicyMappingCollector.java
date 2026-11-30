package moze_intel.projecte.emc;

import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import moze_intel.projecte.api.mapper.arithmetic.IValueArithmetic;
import moze_intel.projecte.api.mapper.collector.IExtendedMappingCollector;
import moze_intel.projecte.api.nss.NormalizedSimpleStack;

/** Drops mapper values and recipes that involve items outside the active EMC policy. */
public class PolicyMappingCollector<A extends IValueArithmetic<?>> implements IExtendedMappingCollector<NormalizedSimpleStack, Long, A> {

	private final IExtendedMappingCollector<NormalizedSimpleStack, Long, A> inner;
	private final Predicate<NormalizedSimpleStack> isAllowed;

	public PolicyMappingCollector(IExtendedMappingCollector<NormalizedSimpleStack, Long, A> inner) {
		this(inner, ChemCraftEMCPolicy::isAllowed);
	}

	PolicyMappingCollector(IExtendedMappingCollector<NormalizedSimpleStack, Long, A> inner, Predicate<NormalizedSimpleStack> isAllowed) {
		this.inner = inner;
		this.isAllowed = isAllowed;
	}

	@Override
	public void addConversion(int outnumber, NormalizedSimpleStack output, Map<NormalizedSimpleStack, Integer> ingredients) {
		addConversion(outnumber, output, ingredients, getArithmetic());
	}

	@Override
	public void addConversion(int outnumber, NormalizedSimpleStack output, Map<NormalizedSimpleStack, Integer> ingredientsWithAmount, A arithmeticForConversion) {
		if (isEligibleRecipe(output, ingredientsWithAmount)) {
			inner.addConversion(outnumber, output, ingredientsWithAmount, arithmeticForConversion);
		}
	}

	@Override
	public void addConversion(int outnumber, NormalizedSimpleStack output, Iterable<NormalizedSimpleStack> ingredients) {
		addConversion(outnumber, output, ingredients, getArithmetic());
	}

	@Override
	public void addConversion(int outnumber, NormalizedSimpleStack output, Iterable<NormalizedSimpleStack> ingredients, A arithmeticForConversion) {
		List<NormalizedSimpleStack> copied = new ArrayList<>();
		ingredients.forEach(copied::add);
		if (isAllowed.test(output) && copied.stream().allMatch(isAllowed)) {
			inner.addConversion(outnumber, output, copied, arithmeticForConversion);
		}
	}

	@Override
	public void setValueFromConversion(int outnumber, NormalizedSimpleStack output, Map<NormalizedSimpleStack, Integer> ingredientsWithAmount) {
		if (isEligibleRecipe(output, ingredientsWithAmount)) {
			inner.setValueFromConversion(outnumber, output, ingredientsWithAmount);
		}
	}

	@Override
	public void setValueFromConversion(int outnumber, NormalizedSimpleStack output, Iterable<NormalizedSimpleStack> ingredients) {
		List<NormalizedSimpleStack> copied = new ArrayList<>();
		ingredients.forEach(copied::add);
		if (isAllowed.test(output) && copied.stream().allMatch(isAllowed)) {
			inner.setValueFromConversion(outnumber, output, copied);
		}
	}

	@Override
	public void setValueBefore(NormalizedSimpleStack item, Long value) {
		if (isAllowed.test(item)) {
			inner.setValueBefore(item, value);
		}
	}

	@Override
	public void setValueAfter(NormalizedSimpleStack item, Long value) {
		if (isAllowed.test(item)) {
			inner.setValueAfter(item, value);
		}
	}

	private boolean isEligibleRecipe(NormalizedSimpleStack output, Map<NormalizedSimpleStack, Integer> ingredients) {
		return isAllowed.test(output) && ingredients.keySet().stream().allMatch(isAllowed);
	}

	@Override
	public A getArithmetic() {
		return inner.getArithmetic();
	}

	@Override
	public void finishCollection() {
		inner.finishCollection();
	}
}

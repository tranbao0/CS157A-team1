package com.coursecraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

// plan remove refusal: named prerequisites say "needs", UD GE losses say what falls short
class PlanRemoveMessageTest {

	private final UpperDivisionGeRule.Loss belowUnits = new UpperDivisionGeRule.Loss(true, List.of(), Set.of(76));

	@Test
	void unitLossDoesNotSoundLikePrerequisite() {
		assertEquals("Without METR 10, METR 112 would fall below the 60 units of upper division standing it needs."
				+ " Remove METR 112 first.",
				PlanService.removeRefusal("METR 10", List.of(), Map.of("METR 112", belowUnits)));
	}

	@Test
	void prerequisiteKeepsNeedsWording() {
		assertEquals("CS 160 needs CS 151. Remove CS 160 first.",
				PlanService.removeRefusal("CS 151", List.of("CS 160"), Map.of()));
	}

	@Test
	void bothKindsNameEachCourseOnce() {
		Map<String, UpperDivisionGeRule.Loss> losses = new TreeMap<>();
		losses.put("CS 160", belowUnits);
		assertEquals("CS 160 needs CS 100W. Without CS 100W, CS 160 would fall below the 60 units of upper division"
				+ " standing it needs. Remove CS 160 first.",
				PlanService.removeRefusal("CS 100W", List.of("CS 160"), losses));
	}
}

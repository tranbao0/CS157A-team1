package com.coursecraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.coursecraft.model.GeSequence;

// no database: 1 and 2 are Area 4 courses, 3 is 4-unit 5A course, 50 and 51 make up one sequence for UD3 and UD4
class GeAreaCreditTest {

	private final GeAreaCredit credit = new GeAreaCredit(
			Map.of(1, "4", 2, "4", 3, "5A"),
			Map.of(1, 3.0, 2, 3.0, 3, 4.0, 50, 2.0, 51, 1.0),
			Map.of("4", 2),
			List.of(new GeSequence(1, "Capstone sequence", Set.of(50, 51), Set.of("UD3", "UD4"))));

	@Test
	void areaThatNeedsTwoCoursesIsMetOnlyByTwo() {
		assertEquals(1, credit.remaining("4", credit.countAreas(List.of(1))));
		assertEquals(0, credit.remaining("4", credit.countAreas(List.of(1, 2))));
		assertEquals(1, credit.coursesNeeded("5A"));
	}

	@Test
	void fourUnitScienceCourseAlsoCountsForLab() {
		Map<String, Integer> counts = credit.countAreas(List.of(3));
		assertEquals(0, credit.remaining("5A", counts));
		assertEquals(0, credit.remaining("5C", counts));
	}

	@Test
	void sequenceCountsOnlyWhenEveryCourseIsThere() {
		assertEquals(1, credit.remaining("UD3", credit.countAreas(List.of(50))));
		assertNull(credit.findCompletedSequence("UD3", List.of(50)));

		Map<String, Integer> counts = credit.countAreas(List.of(50, 51));
		assertEquals(0, credit.remaining("UD3", counts));
		assertEquals(0, credit.remaining("UD4", counts));
		assertEquals("Capstone sequence", credit.findCompletedSequence("UD4", List.of(50, 51)).getName());
	}
}

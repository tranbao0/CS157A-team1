package com.coursecraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.coursecraft.model.PlannedCourse;

// no database: 37 = ENGL 1B and 66 = ENGL 2 close each other, 24 = PHIL 57 has no exclusion
class CourseExclusionsTest {

	private final CourseExclusions exclusions = new CourseExclusions(
			Map.of(37, Set.of(66), 66, Set.of(37)), Map.of(37, "ENGL 1B", 66, "ENGL 2"));

	private PlannedCourse planned(int courseId, String termLabel) {
		return new PlannedCourse(1, courseId, "C " + courseId, "", 3, 9, termLabel, "Spring", 20272, null);
	}

	@Test
	void passedCourseClosesTheOther() {
		assertEquals("ENGL 2 is not open to students who completed ENGL 1B.",
				exclusions.findConflict(66, Set.of(37), List.of()));
		assertTrue(exclusions.isClosed(66, Set.of(37)));
	}

	@Test
	void plannedCourseClosesTheOtherInAnyTerm() {
		assertEquals("ENGL 1B is not open to students who complete ENGL 2, which is in your plan for Spring 2027.",
				exclusions.findConflict(37, Set.of(), List.of(planned(66, "Spring 2027"))));
	}

	// saved ENGL 1B gives no credit once ENGL 2 is passed, unless it is the course being removed
	@Test
	void closedPlanRowsDoNotCount() {
		List<PlannedCourse> plan = List.of(planned(37, "Spring 2027"), planned(24, "Spring 2027"));
		assertEquals(List.of(plan.get(1)), exclusions.withoutClosed(plan, Set.of(66), 0));
		assertEquals(plan, exclusions.withoutClosed(plan, Set.of(66), 37));
		assertEquals(plan, exclusions.withoutClosed(plan, Set.of(), 0));
	}

	@Test
	void unrelatedCoursesStayOpen() {
		assertNull(exclusions.findConflict(24, Set.of(37, 66), List.of()));
		assertNull(exclusions.findConflict(66, Set.of(24), List.of(planned(24, "Spring 2027"))));
		assertFalse(exclusions.isClosed(37, Set.of(24)));
		assertNull(CourseExclusions.NONE.findConflict(66, Set.of(37), List.of()));
	}
}

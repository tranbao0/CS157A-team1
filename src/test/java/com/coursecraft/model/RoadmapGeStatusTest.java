package com.coursecraft.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

// transcript GE row text under area name: Area 4 needs 2 courses and says so before the first one
class RoadmapGeStatusTest {

	@Test
	void areaThatNeedsTwoShowsCountBeforeFirstCourse() {
		assertEquals("0 of 2 courses", new RoadmapGeStatus("4", "", null, true, 2, List.of()).getProgressText());
	}

	@Test
	void areaThatNeedsTwoShowsCountAndCourseAfterFirstCourse() {
		assertEquals("1 of 2 courses (HIST 15)",
				new RoadmapGeStatus("4", "", null, true, 2, List.of("HIST 15")).getProgressText());
	}

	@Test
	void metAreaAndUnstartedOneCourseAreaShowNoCount() {
		assertEquals("", new RoadmapGeStatus("4", "", "HIST 15, POLS 15", true, 2, List.of()).getProgressText());
		assertEquals("", new RoadmapGeStatus("1A", "", null, true, 1, List.of()).getProgressText());
	}
}

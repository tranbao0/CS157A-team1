package com.coursecraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.coursecraft.model.GeSequence;
import com.coursecraft.model.GeneratedPlan;
import com.coursecraft.model.PlannedCourse;
import com.coursecraft.model.PrerequisiteGroup;
import com.coursecraft.model.ProposedEntry;
import com.coursecraft.model.ProposedTerm;
import com.coursecraft.model.RoadmapCourse;
import com.coursecraft.model.RoadmapGeStatus;
import com.coursecraft.model.SessionInfo;
import com.coursecraft.model.TranscriptCourse;
import com.coursecraft.model.UnplacedCourse;

class PlanGeneratorTest {

	private static final UpperDivisionGeRule NO_UD_GE_RULE = new UpperDivisionGeRule(
			Map.of(), Map.of(), Set.of(), Set.of(), Set.of(), Set.of());

	@Test
	void fillsTheFirstTermWithRoomAfterRoadmapPlacement() {
		List<RoadmapCourse> roadmap = List.of(unitCourse(1, 1, 17), required(2, 2));
		assertEquals(List.of("7:1", "9:2"), geSchedule(roadmap, List.of(), List.of(), Map.of(), Map.of(), List.of()));
		assertEquals(List.of("7:1", "9:2", "9:10*"), geSchedule(roadmap, List.of(), List.of(),
				Map.of(10, geCourse(10, "CS", "10", "1B", "3")), Map.of(), List.of(openArea("1B"))));
	}

	@Test
	void skipsAreasCoveredByTranscriptPlacementsSavedOrProposedCourses() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				2, geCourse(2, "CS", "2", "5A", "4"),
				3, geCourse(3, "CS", "3", "3A", "3"),
				4, geCourse(4, "CS", "4", "3B", "3"),
				10, geCourse(10, "CS", "10", "1A", "3"),
				11, geCourse(11, "CS", "11", "4", "3"),
				12, geCourse(12, "CS", "12", "5C", "1"));
		List<RoadmapGeStatus> areas = List.of(new RoadmapGeStatus("1A", "", "Placement (W-I)", true),
				new RoadmapGeStatus("4", "", "HIST 15", true), openArea("3A"), openArea("3B"),
				openArea("5A"), openArea("5C"), openArea("6"));
		assertEquals(List.of("7:3", "7:4*", "9:1"),
				geSchedule(List.of(required(1, 1), required(3, 1)), List.of(planned(2, 20264)),
						List.of(group(1, 4)), catalog, Map.of(), areas));
	}

	@Test
	void countsNewSciencePickWithLabForArea5C() {
		assertEquals(List.of("7:10*"), geSchedule(List.of(), List.of(), List.of(),
				Map.of(10, geCourse(10, "CS", "10", "5B", "4"), 11, geCourse(11, "CS", "11", "5C", "1")),
				Map.of(), List.of(openArea("5C"), openArea("5B"))));
	}

	@Test
	void ranksOptionsByRiskThenCourseCodeAndTriesTheNextOption() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				7, geCourse(7, "AA", "1", "1B", "3"),
				8, geCourse(8, "COMM", "41", "1B", "3"),
				9, geCourse(9, "COMM", "100", "1B", "3"),
				10, geCourse(10, "ENGL", "1", "1B", "3"));
		List<RoadmapGeStatus> areas = List.of(openArea("1B"));
		Map<Integer, String> risks = Map.of(7, "High", 8, "Low");
		assertEquals(List.of("7:8*"), geSchedule(List.of(), List.of(), List.of(), catalog, risks, areas));
		assertEquals(List.of("7:9*"), geSchedule(List.of(), List.of(), List.of(group(8, 99)), catalog, risks, areas));
		assertEquals(List.of("8:No room under 19 units by Fall 2027."),
				geSchedule(List.of(), savedLoads(17, 17, 17), List.of(), catalog, risks, areas));
	}

	@Test
	void picksArea1ABeforeArea1BAndChecksTermPrerequisites() {
		Map<Integer, TranscriptCourse> catalog = Map.of(10, geCourse(10, "CS", "10", "1A", "3"),
				11, geCourse(11, "CS", "11", "1B", "3"));
		assertEquals(List.of("7:10*", "9:11*"), geSchedule(List.of(), List.of(), List.of(group(11, 10)),
				catalog, Map.of(), List.of(openArea("1B"), openArea("1A"))));
		assertEquals(List.of("11:Needs CS 10 first."), geSchedule(List.of(), List.of(), List.of(group(11, 10)),
				catalog, Map.of(), List.of(openArea("1B"))));
	}

	@Test
	void placesRoadmapCourseAfterCorePick() {
		assertEquals(List.of("7:10*", "9:1"), geSchedule(List.of(required(1, 1)), List.of(),
				List.of(writingGroup()), Map.of(10, geCourse(10, "CS", "10", "1A", "3")),
				Map.of(), List.of(openArea("1A"))));
	}

	@Test
	void reservesScienceAndLabAreasForWaitingRoadmapCourse() {
		Map<Integer, TranscriptCourse> catalog = Map.of(1, geCourse(1, "CS", "1", "5A", "4"),
				10, geCourse(10, "CS", "10", "1A", "3"), 11, geCourse(11, "AA", "11", "5A", "3"),
				12, geCourse(12, "CS", "12", "5C", "1"));
		assertEquals(List.of("7:10*", "9:1"), geSchedule(List.of(unitCourse(1, 1, 4)), List.of(),
				List.of(writingGroup()), catalog, Map.of(),
				List.of(openArea("1A"), openArea("5A"), openArea("5C"))));
	}

	@Test
	void keepsAreaReservedWhenRoadmapCourseStillCannotBePlaced() {
		Map<Integer, TranscriptCourse> catalog = Map.of(1, geCourse(1, "CS", "1", "3A", "3"),
				10, geCourse(10, "CS", "10", "6", "3"), 11, geCourse(11, "CS", "11", "3A", "3"));
		GeneratedPlan plan = checkedPlan(List.of(required(1, 1)), sessions(), savedLoads(16),
				List.of(group(1, 99), group(11, 10)), Map.of(), catalog, Map.of(),
				List.of(openArea("3A"), openArea("6")));
		assertEquals(List.of("7:10*", "1:Needs CS 99 first."), describe(plan));
	}

	@Test
	void keepsMathAndScienceAreasReservedWithoutPlacement() {
		List<RoadmapCourse> roadmap = List.of(
				new RoadmapCourse(30, "MATH", "30", "", "3", 1, "Major", false, null),
				new RoadmapCourse(50, "PHYS", "50", "", "4", 1, "Major", false, null),
				new RoadmapCourse(60, "BIOL", "30", "", "4", 1, "Major", false, null));
		PrerequisiteGroup math = new PrerequisiteGroup(30, 30);
		math.addOption(19, "MATH 19");
		PrerequisiteGroup physics = new PrerequisiteGroup(50, 50);
		physics.addOption(30, "MATH 30");
		PrerequisiteGroup biology = new PrerequisiteGroup(60, 60);
		biology.addOption(30, "MATH 30");
		Map<Integer, TranscriptCourse> catalog = Map.of(
				19, geCourse(19, "MATH", "19", "2", "3"),
				30, geCourse(30, "MATH", "30", "2", "3"),
				50, geCourse(50, "PHYS", "50", "5A", "4"),
				60, geCourse(60, "BIOL", "30", "5B", "4"),
				70, geCourse(70, "ASTR", "10", "5A", "3"),
				71, geCourse(71, "ANTH", "12", "5B", "3"),
				72, geCourse(72, "ASTR", "11L", "5C", "1"));
		GeneratedPlan plan = PlanGenerator.mapCourses(roadmap, sessions(), List.of(), List.of(math, physics, biology),
				Map.of(30, List.of("M-I (PPA 70+)")), NO_UD_GE_RULE, catalog, Map.of(),
				List.of(openArea("2"), openArea("5A"), openArea("5B"), openArea("5C")));
		assertEquals(List.of("60:Needs MATH 30 first.", "30:Needs MATH 19 or placement M-I (PPA 70+) first.",
				"50:Needs MATH 30 first."), describe(plan));
	}

	@Test
	void retriesEarlierRoadmapCourseBeforePickingAgain() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				2, geCourse(2, "CS", "2", "3A", "3"),
				10, geCourse(10, "CS", "10", "1A", "3"),
				11, geCourse(11, "CS", "11", "3A", "3"),
				12, geCourse(12, "CS", "12", "4", "3"));
		GeneratedPlan plan = PlanGenerator.mapCourses(List.of(required(2, 1), required(5, 1)), sessions(),
				savedLoads(0, 0, 16), List.of(group(2, 5), group(5, 10), group(12, 5)),
				Map.of(5, List.of("W-I")), NO_UD_GE_RULE, catalog, Map.of(),
				List.of(openArea("1A"), openArea("3A"), openArea("4")));
		assertEquals(List.of("7:10*", "9:5", "11:2", "12:No room under 19 units by Fall 2027."),
				describe(plan));
	}

	@Test
	void retriesUpperDivisionCourseAfterCorePicks() {
		Map<Integer, TranscriptCourse> catalog = Map.of(10, geCourse(10, "CS", "10", "1A", "3"));
		UpperDivisionGeRule rule = new UpperDivisionGeRule(Map.of(10, "1A"), Map.of(10, 3.0, 20, 57.0),
				Set.of(20), Set.of(), Set.of("1A"), Set.of(1));
		List<RoadmapCourse> roadmap = List.of(required(1, 1));
		assertEquals(List.of("7:10*", "9:1"), describe(PlanGenerator.mapCourses(roadmap, sessions(), List.of(),
				List.of(), Map.of(), rule, catalog, Map.of(), List.of(openArea("1A")))));
		assertEquals(List.of("1:Needs upper division standing (60 units passed or planned before this term, "
				+ "57 so far), and core GE Area 1A first."), describe(PlanGenerator.mapCourses(roadmap, sessions(),
						List.of(), List.of(), Map.of(), rule, Map.of(), Map.of(), List.of(openArea("1A")))));
	}

	@Test
	void skipsOtherMajorCourseWhenPickingUpperDivisionGe() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				10, geCourse(10, "CS", "10", "UD3", "3"),
				11, geCourse(11, "CS", "11", "UD3", "3"));
		UpperDivisionGeRule rule = new UpperDivisionGeRule(Map.of(10, "UD3", 11, "UD3"),
				Map.of(20, 60.0), Set.of(20), Set.of(), Set.of(), Set.of());
		assertEquals(List.of("7:11*"), describe(PlanGenerator.mapCourses(List.of(), sessions(), List.of(),
				List.of(), Map.of(), rule, catalog, Map.of(), List.of(openArea("UD3")), Set.of(10))));
	}

	@Test
	void skipsOtherMajorCourseWhenPickingCoreGe() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				10, geCourse(10, "CS", "10", "1B", "3"),
				11, geCourse(11, "CS", "11", "1B", "3"));
		assertEquals(List.of("7:11*"), describe(PlanGenerator.mapCourses(List.of(), sessions(), List.of(),
				List.of(), Map.of(), NO_UD_GE_RULE, catalog, Map.of(), List.of(openArea("1B")), Set.of(10))));
	}

	// 37 = ENGL 1B and 66 = ENGL 2 close each other, like course_exclusions in seed
	private final CourseExclusions englPair = new CourseExclusions(
			Map.of(37, Set.of(66), 66, Set.of(37)), Map.of(37, "ENGL 1B", 66, "ENGL 2"));

	@Test
	void skipsGeOptionThatWaitingRoadmapCourseCloses() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				37, geCourse(37, "ENGL", "1B", "3B", "3"),
				66, geCourse(66, "ENGL", "2", "1B", "3"),
				24, geCourse(24, "PHIL", "57", "1B", "3"));
		// ENGL 2 sorts before PHIL 57, but roadmap's ENGL 1B closes it
		List<String> rows = describe(PlanGenerator.mapCourses(List.of(required(37, 1)), sessions(), List.of(),
				List.of(), Map.of(), NO_UD_GE_RULE, catalog, Map.of(), List.of(openArea("1B")), Set.of(), englPair));
		assertTrue(rows.contains("7:24*"), rows.toString());
		assertFalse(rows.toString().contains(":66"), rows.toString());
	}

	@Test
	void listsRoadmapCourseThatPassedCourseClosesAsUnplaced() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				37, geCourse(37, "ENGL", "1B", "3B", "3"),
				66, new TranscriptCourse(66, "ENGL", "2", "", "3", "1B", false, false, true));
		assertEquals(List.of("37:ENGL 1B is not open to students who completed ENGL 2."),
				describe(PlanGenerator.mapCourses(List.of(required(37, 1)), sessions(), List.of(), List.of(),
						Map.of(), NO_UD_GE_RULE, catalog, Map.of(), List.of(), Set.of(), englPair)));
	}

	// ENGR 100W (45) takes ENGL 1B or ENGL 2. Roadmap already has ENGL 1B in the same term, so suggesting
	// ENGL 2 earlier would let ENGR 100W move up, but ENGL 1B closes ENGL 2, so it must never be suggested.
	@Test
	void neverSuggestsPrerequisiteThatRoadmapCourseCloses() {
		PrerequisiteGroup engr100w = new PrerequisiteGroup(100, 45);
		engr100w.addOption(37, "ENGL 1B");
		engr100w.addOption(66, "ENGL 2");
		// ENGL 1B waits for ENGL 1A (22), so roadmap alone puts ENGL 1B in term 2 and ENGR 100W in term 3
		PrerequisiteGroup engl1b = new PrerequisiteGroup(101, 37);
		engl1b.addOption(22, "ENGL 1A");
		Map<Integer, TranscriptCourse> catalog = Map.of(
				22, geCourse(22, "ENGL", "1A", "1A", "3"),
				37, geCourse(37, "ENGL", "1B", "3B", "3"),
				45, geCourse(45, "ENGR", "100W", null, "3"),
				66, geCourse(66, "ENGL", "2", "1B", "3"));
		List<String> rows = describe(PlanGenerator.mapCourses(
				List.of(required(22, 1), required(37, 1), required(45, 1)), sessions(),
				List.of(), List.of(engr100w, engl1b), Map.of(), NO_UD_GE_RULE, catalog, Map.of(), List.of(), Set.of(),
				englPair));
		assertFalse(rows.toString().contains(":66"), rows.toString());
	}

	// saved ENGL 1B is closed once ENGL 2 is passed, so it gives Area 3B nothing and preview picks PHIL 10 instead
	@Test
	void closedSavedCourseGivesNoGeCredit() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				37, geCourse(37, "ENGL", "1B", "3B", "3"),
				32, geCourse(32, "PHIL", "10", "3B", "3"),
				66, new TranscriptCourse(66, "ENGL", "2", "", "3", "1B", false, false, true));
		PlannedCourse savedEngl1b = new PlannedCourse(1, 37, "ENGL 1B", "", 3, 9, "Spring 2027", "Spring", 20272, null);
		List<String> rows = describe(PlanGenerator.mapCourses(List.of(), sessions(), List.of(savedEngl1b), List.of(),
				Map.of(), NO_UD_GE_RULE, catalog, Map.of(), List.of(openArea("3B")), Set.of(), englPair));
		assertTrue(rows.toString().contains(":32*"), rows.toString());

		// without ENGL 2 passed, saved ENGL 1B still covers 3B and nothing is picked
		Map<Integer, TranscriptCourse> open = Map.of(
				37, geCourse(37, "ENGL", "1B", "3B", "3"),
				32, geCourse(32, "PHIL", "10", "3B", "3"));
		assertEquals(List.of(), describe(PlanGenerator.mapCourses(List.of(), sessions(), List.of(savedEngl1b),
				List.of(), Map.of(), NO_UD_GE_RULE, open, Map.of(), List.of(openArea("3B")), Set.of(), englPair)));
	}

	@Test
	void warnsAboutSavedCourseThatPassedCourseNowCloses() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				37, geCourse(37, "ENGL", "1B", "3B", "3"),
				66, new TranscriptCourse(66, "ENGL", "2", "", "3", "1B", false, false, true));
		PlannedCourse savedEngl1b = new PlannedCourse(1, 37, "ENGL 1B", "", 3, 9, "Spring 2027", "Spring", 20272, null);
		GeneratedPlan plan = PlanGenerator.mapCourses(List.of(), sessions(), List.of(savedEngl1b), List.of(),
				Map.of(), NO_UD_GE_RULE, catalog, Map.of(), List.of(), Set.of(), englPair);
		assertEquals(List.of("ENGL 1B is not open to students who completed ENGL 2."
				+ " Remove ENGL 1B from your plan for Spring 2027."), plan.getWarnings());
	}

	@Test
	void picksTwoCoursesForAreaThatNeedsTwo() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				10, geCourse(10, "CS", "10", "4", "3"),
				11, geCourse(11, "CS", "11", "4", "3"),
				12, geCourse(12, "CS", "12", "4", "3"));
		List<RoadmapGeStatus> areas = List.of(new RoadmapGeStatus("4", "", null, true, 2, List.of()));
		assertEquals(2, countPicks(PlanGenerator.mapCourses(List.of(), sessions(), List.of(), List.of(), Map.of(),
				NO_UD_GE_RULE, catalog, Map.of(), areas)));
	}

	@Test
	void picksOneMoreWhenAreaThatNeedsTwoHasOnePassed() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				10, new TranscriptCourse(10, "CS", "10", "", "3", "4", false, false, true),
				11, geCourse(11, "CS", "11", "4", "3"),
				12, geCourse(12, "CS", "12", "4", "3"));
		List<RoadmapGeStatus> areas = List.of(new RoadmapGeStatus("4", "", null, true, 2, List.of("CS 10")));
		assertEquals(1, countPicks(PlanGenerator.mapCourses(List.of(), sessions(), List.of(), List.of(), Map.of(),
				NO_UD_GE_RULE, catalog, Map.of(), areas)));
	}

	@Test
	void completedGeSequenceOnRoadmapCoversItsAreas() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				50, geCourse(50, "CMPE", "50", null, "2"),
				51, geCourse(51, "ENGR", "51", null, "1"),
				10, geCourse(10, "CS", "10", "UD3", "3"));
		List<RoadmapCourse> roadmap = List.of(required(50, 1), required(51, 1));
		List<GeSequence> sequence = List.of(new GeSequence(1, "Capstone", Set.of(50, 51), Set.of("UD3")));
		// whole sequence on roadmap covers UD3, so no UD3 course gets picked
		assertEquals(0, countPicks(PlanGenerator.mapCourses(roadmap, sessions(), List.of(), List.of(), Map.of(),
				NO_UD_GE_RULE, catalog, Map.of(), List.of(openArea("UD3")), Set.of(), sequence)));
		// half of sequence covers nothing, so UD3 still gets a pick
		assertEquals(1, countPicks(PlanGenerator.mapCourses(List.of(required(50, 1)), sessions(), List.of(),
				List.of(), Map.of(), NO_UD_GE_RULE, catalog, Map.of(), List.of(openArea("UD3")), Set.of(), sequence)));
	}

	// suggested GE picks in plan, describe() marks them with *
	private int countPicks(GeneratedPlan plan) {
		int picks = 0;
		for (String row : describe(plan)) {
			if (row.endsWith("*")) {
				picks++;
			}
		}
		return picks;
	}

	@Test
	void leavesAreaEmptyWhenItsOnlyCourseBelongsToAnotherMajor() {
		Map<Integer, TranscriptCourse> catalog = Map.of(10, geCourse(10, "CS", "10", "1B", "3"));
		assertEquals(List.of(), describe(PlanGenerator.mapCourses(List.of(), sessions(), List.of(),
				List.of(), Map.of(), NO_UD_GE_RULE, catalog, Map.of(), List.of(openArea("1B")), Set.of(10))));
	}

	@Test
	void requiredCourseTakesRoomFromLastCoreArea() {
		assertEquals(List.of("7:10*", "9:11*", "9:1", "11:12*"), coreGeSchedule(true));
	}

	@Test
	void replacesDisplacedGePickOnlyInLaterTerms() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				10, geCourse(10, "ENGL", "1A", "1A", "3"),
				11, geCourse(11, "COMM", "41", "1B", "3"),
				12, geCourse(12, "COMM", "42", "1B", "2"));
		GeneratedPlan plan = PlanGenerator.mapCourses(List.of(required(1, 1)), sessions(),
				savedLoads(16, 14, 17), List.of(group(1, 10)), Map.of(1, List.of("W-I")),
				NO_UD_GE_RULE, catalog, Map.of(), List.of(openArea("1A"), openArea("1B")));
		assertEquals(List.of("7:10*", "9:1", "11:12*"), describe(plan));
	}

	@Test
	void corePicksKeepTheirTermsWhenNoRequiredCourseWaits() {
		assertEquals(List.of("7:10*", "9:12*", "9:11*"), coreGeSchedule(false));
	}

	private List<String> coreGeSchedule(boolean waiting) {
		List<RoadmapCourse> courses = List.of();
		if (waiting) {
			courses = List.of(required(1, 1));
		}
		return describe(PlanGenerator.mapCourses(courses, sessions(), savedLoads(sessions(), 16, 13),
				List.of(group(1, 10)), Map.of(1, List.of("W-I")), NO_UD_GE_RULE,
				Map.of(10, geCourse(10, "ENGL", "1A", "1A", "3"),
						11, geCourse(11, "COMM", "41", "1B", "3"),
						12, geCourse(12, "COMM", "20", "1C", "3")),
				Map.of(), List.of(openArea("1A"), openArea("1B"), openArea("1C"))));
	}

	@Test
	void requiredCourseTakesRoomFromUpperDivisionPick() {
		assertEquals(List.of("7:10*", "9:1", "11:12*"), upperDivisionGeSchedule(0, false));
	}

	@Test
	void requiredCourseTakesRoomWhenTheUpperDivisionPickHasNoLaterTerm() {
		assertEquals(List.of("7:10*", "9:1", "12:No room under 19 units by Fall 2027."),
				upperDivisionGeSchedule(17, false));
	}

	@Test
	void upperDivisionPickStaysWhenAPlacedCourseNeedsIt() {
		assertEquals(List.of("7:10*", "9:12*", "11:2", "11:1"), upperDivisionGeSchedule(0, true));
	}

	private List<String> upperDivisionGeSchedule(int lastTermUnits, boolean dependent) {
		List<RoadmapCourse> courses = new ArrayList<>();
		List<PrerequisiteGroup> groups = List.of();
		Map<Integer, List<String>> placements = Map.of();
		if (dependent) {
			courses.add(new RoadmapCourse(2, "ART", "2", "", "3", 1, "Major", false, null));
			groups = List.of(group(2, 12));
			placements = Map.of(2, List.of("W-I"));
		}
		courses.add(required(1, 1));
		UpperDivisionGeRule rule = new UpperDivisionGeRule(Map.of(10, "1A", 12, "UD4"),
				Map.of(1, 3.0, 10, 3.0, 12, 3.0, 20, 57.0), Set.of(20), Set.of(), Set.of("1A"), Set.of(1));
		return describe(PlanGenerator.mapCourses(courses, sessions(), savedLoads(sessions(), 0, 14, lastTermUnits),
				groups, placements, rule, Map.of(10, geCourse(10, "ENGL", "1A", "1A", "3"),
						12, geCourse(12, "COMM", "174", "UD4", "3")),
				Map.of(), List.of(openArea("1A"), openArea("UD4"))));
	}

	@Test
	void picksUpperDivisionGeAfterCoreGeAndSixtyUnits() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				10, geCourse(10, "CS", "10", "1A", "3"),
				11, geCourse(11, "CS", "11", "UD3", "3"));
		UpperDivisionGeRule rule = new UpperDivisionGeRule(Map.of(10, "1A", 11, "UD3"),
				Map.of(10, 3.0, 20, 57.0), Set.of(20), Set.of(), Set.of("1A"), Set.of());
		assertEquals(List.of("7:10*", "9:11*"), describe(PlanGenerator.mapCourses(List.of(), sessions(), List.of(),
				List.of(), Map.of(), rule, catalog, Map.of(), List.of(openArea("UD3"), openArea("1A")))));
	}

	@Test
	void reservesUpperDivisionGeForWaitingRoadmapCourse() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				1, geCourse(1, "CS", "1", "UD3", "3"),
				11, geCourse(11, "CS", "11", "UD3", "3"),
				12, geCourse(12, "CS", "12", "UD4", "3"));
		UpperDivisionGeRule rule = new UpperDivisionGeRule(Map.of(1, "UD3", 11, "UD3", 12, "UD4"),
				Map.of(20, 60.0), Set.of(20), Set.of(), Set.of(), Set.of());
		assertEquals(List.of("7:12*", "1:Needs CS 99 first."), describe(PlanGenerator.mapCourses(
				List.of(required(1, 1)), sessions(), List.of(), List.of(group(1, 99)), Map.of(),
				rule, catalog, Map.of(), List.of(openArea("UD3"), openArea("UD4")))));
	}

	@Test
	void explainsUpperDivisionGeWithInsufficientUnits() {
		Map<Integer, TranscriptCourse> catalog = Map.of(
				10, geCourse(10, "CS", "10", "1A", "3"),
				11, geCourse(11, "CS", "11", "UD2/5", "3"),
				12, geCourse(12, "CS", "12", "UD2/5", "3"));
		UpperDivisionGeRule rule = new UpperDivisionGeRule(Map.of(10, "1A", 11, "UD2/5", 12, "UD2/5"),
				Map.of(10, 3.0, 20, 56.0), Set.of(20), Set.of(), Set.of("1A"), Set.of());
		assertEquals(List.of("7:10*", "11:Needs upper division standing "
				+ "(60 units passed or planned before this term, 59 so far) first."),
				describe(PlanGenerator.mapCourses(List.of(), sessions(), List.of(), List.of(), Map.of(),
						rule, catalog, Map.of(), List.of(openArea("1A"), openArea("UD2/5")))));
	}

	@Test
	void skipsEligibleUpperDivisionTermWhenPickWouldExceedUnitCap() {
		Map<Integer, TranscriptCourse> catalog = Map.of(11, geCourse(11, "CS", "11", "UD4", "3"));
		UpperDivisionGeRule rule = new UpperDivisionGeRule(Map.of(11, "UD4"),
				Map.of(20, 60.0), Set.of(20), Set.of(), Set.of(), Set.of());
		GeneratedPlan plan = checkedPlan(List.of(), sessions(), savedLoads(17), List.of(), Map.of(),
				catalog, Map.of(), List.of(openArea("UD4")), rule);
		assertEquals(List.of("9:11*"), describe(plan));
	}

	@Test
	void explainsUnplacedCourseWithFinalPrerequisites() {
		PrerequisiteGroup other = new PrerequisiteGroup(2, 1);
		other.addOption(99, "CS 99");
		assertEquals(List.of("7:10*", "1:Needs CS 99 first."),
				geSchedule(List.of(required(1, 1)), List.of(), List.of(writingGroup(), other),
						Map.of(10, geCourse(10, "CS", "10", "1A", "3")), Map.of(), List.of(openArea("1A"))));
	}

	@Test
	void generatesNoMoreRowsAfterSavingCorePicksAndRoadmapCourses() {
		List<RoadmapCourse> roadmap = List.of(required(1, 1));
		List<PrerequisiteGroup> groups = List.of(writingGroup());
		Map<Integer, TranscriptCourse> catalog = Map.of(10, geCourse(10, "CS", "10", "1A", "3"));
		List<RoadmapGeStatus> areas = List.of(openArea("1A"));
		GeneratedPlan first = PlanGenerator.mapCourses(roadmap, sessions(), List.of(), groups, Map.of(100, List.of("W-I")),
				NO_UD_GE_RULE, catalog, Map.of(), areas);
		List<PlannedCourse> saved = new ArrayList<>();
		List<RoadmapCourse> remaining = new ArrayList<>(roadmap);
		for (ProposedTerm term : first.getTerms()) {
			for (ProposedEntry entry : term.getEntries()) {
				saved.add(new PlannedCourse(0, entry.getCourseId(), entry.getCode(), entry.getTitle(),
						entry.getUnits(), term.getTermId(), term.getLabel(), null, term.getTermOrder(), null));
				if (entry.getCourseId() == 1) {
					remaining.clear();
				}
			}
		}
		assertEquals(List.of(), geSchedule(remaining, saved, groups, catalog, Map.of(), areas));
	}

	private PrerequisiteGroup writingGroup() {
		PrerequisiteGroup group = new PrerequisiteGroup(100, 1);
		group.addOption(10, "CS 10");
		return group;
	}

	private List<String> geSchedule(List<RoadmapCourse> courses, List<PlannedCourse> saved,
			List<PrerequisiteGroup> groups, Map<Integer, TranscriptCourse> catalog, Map<Integer, String> risks,
			List<RoadmapGeStatus> areas) {
		return describe(PlanGenerator.mapCourses(courses, sessions(), saved, groups, Map.of(100, List.of("W-I")),
				NO_UD_GE_RULE, catalog, risks, areas));
	}

	private RoadmapGeStatus openArea(String code) {
		return new RoadmapGeStatus(code, "", null, true);
	}

	private TranscriptCourse geCourse(int id, String subject, String number, String area, String units) {
		return new TranscriptCourse(id, subject, number, "", units, area, true, false, false);
	}

	@Test
	void mapsMissingRequiredCoursesFromEarliestPosition() {
		List<RoadmapCourse> courses = List.of(
				course(1, 1, "Major", true, null),
				course(2, 1, "Support", false, "Fall 2026"),
				course(3, 1, "Elective", false, null),
				course(4, 2, "Major", false, null),
				course(5, 2, "Support", false, null),
				course(6, 3, "Major", false, null));
		GeneratedPlan plan = checkedPlan(courses, sessions(), List.of(planned(2, 20264), planned(7, 20264)), List.of(), Map.of(), Map.of(), Map.of());
		assertEquals(2, plan.getTerms().size());
		assertEquals(7, plan.getTerms().get(0).getTermId());
		assertEquals(12, plan.getTerms().get(0).getUnits());
		assertEquals("full-time", plan.getTerms().get(0).getUnitStatus());
		assertEquals(19, plan.getTerms().get(0).getUnitCap());
		assertEquals(4, plan.getTerms().get(0).getEntries().get(0).getCourseId());
		assertEquals(9, plan.getTerms().get(0).getEntries().get(0).getSessionId());
		assertFalse(plan.getTerms().get(0).getEntries().get(0).isSuggested());
		assertEquals(9, plan.getTerms().get(1).getTermId());
		assertEquals(0, plan.getUnplaced().size());
	}

	@Test
	void leavesNoEmptyTermForPositionWithNoMissingCourse() {
		GeneratedPlan plan = checkedPlan(List.of(
				course(1, 2, "Major", false, null),
				course(2, 3, "Major", true, null),
				course(3, 4, "Major", false, null)), sessions(), List.of(), List.of(), Map.of(), Map.of(), Map.of());
		assertEquals(2, plan.getTerms().size());
		assertEquals(7, plan.getTerms().get(0).getTermId());
		assertEquals(9, plan.getTerms().get(1).getTermId());
	}

	@Test
	void startsNextRoadmapTermInFirstTermWhenEarlierCourseIsBlocked() {
		assertEquals(List.of("7:2", "9:3", "1:Needs CS 99 first."), schedule(
				List.of(required(1, 1), required(2, 2), required(3, 3)), List.of(group(1, 99), group(3, 2)),
				List.of(), Map.of()));
	}

	@Test
	void placesLaterRoadmapTermsInOrderWithNoEmptyTerm() {
		assertEquals(List.of("7:2", "7:5", "9:3", "11:4", "1:Needs CS 99 first."), schedule(
				List.of(required(1, 1), required(2, 2), required(5, 2), required(3, 4), required(4, 5)),
				List.of(group(1, 99), group(4, 3)), List.of(), Map.of()));
	}

	@Test
	void closesTwoEmptyTermsInRowAfterBlockedRoadmapTerms() {
		assertEquals(List.of("7:3", "9:4", "1:Needs CS 99 first.", "2:Needs CS 1 first."), schedule(
				List.of(required(1, 1), required(2, 2), required(3, 3), required(4, 4)),
				List.of(group(1, 99), group(2, 1), group(4, 3)), List.of(), Map.of(), Map.of(), Map.of(), sessions(4)));
	}

	@Test
	void placesLastRoadmapCourseWhenClosingEmptyTermLeavesOtherEmptyTerms() {
		List<RoadmapCourse> courses = List.of(required(1, 1), required(2, 2), required(3, 3), required(4, 4),
				required(5, 5), required(6, 6), required(7, 7));
		assertEquals(List.of("7:1", "9:3", "11:6", "12:7", "2:Needs CS 99 first.", "4:Needs CS 98 first.",
				"5:Needs CS 97 first."), schedule(courses, List.of(group(2, 99), group(4, 98), group(5, 97)),
						List.of(), Map.of(), Map.of(), Map.of(), sessions(5)));
	}

	@Test
	void keepsPlanWhenClosingGeOnlyTermWouldLeaveCourseUnplaced() {
		List<RoadmapCourse> courses = List.of(unitCourse(5, 1, 3), unitCourse(1, 2, 4), unitCourse(2, 2, 4),
				unitCourse(3, 2, 4), unitCourse(4, 2, 4), required(6, 3));
		UpperDivisionGeRule rule = new UpperDivisionGeRule(Map.of(10, "1A", 11, "1B"),
				Map.of(1, 4.0, 2, 4.0, 3, 4.0, 4, 4.0, 5, 3.0, 6, 3.0, 10, 3.0, 11, 3.0, 20, 54.0), Set.of(20),
				Set.of(), Set.of("1A", "1B"), Set.of(5));
		assertEquals(List.of("7:11*", "7:10*", "9:1", "9:2", "9:3", "9:4", "9:5", "11:6"), describe(
				PlanGenerator.mapCourses(courses, sessions(), List.of(), List.of(group(6, 5)), Map.of(), rule,
						Map.of(10, geCourse(10, "ENGL", "1A", "1A", "3"), 11, geCourse(11, "COMM", "41", "1B", "3")),
						Map.of(), List.of(openArea("1A"), openArea("1B")))));
	}

	@Test
	void movesEachHighRiskCourseInPrerequisiteChain() {
		assertEquals(List.of("7:2", "7:3", "9:6", "11:7"), schedule(
				List.of(required(3, 1), unitCourse(2, 2, 4), required(6, 3), required(7, 3)),
				List.of(group(6, 2), group(7, 6)), List.of(), Map.of(), Map.of(),
				Map.of(2, "High", 6, "High", 7, "High")));
	}

	@Test
	void listsCourseThatMapsPastLastTermAsUnplaced() {
		GeneratedPlan plan = checkedPlan(List.of(
				course(1, 1, "Major", false, null),
				course(2, 2, "Major", false, null),
				course(3, 3, "Major", false, null),
				course(4, 4, "Major", false, null)), sessions(), List.of(), List.of(), Map.of(), Map.of(), Map.of());
		assertEquals(3, plan.getTerms().size());
		assertEquals(1, plan.getUnplaced().size());
		assertEquals(4, plan.getUnplaced().get(0).getCourseId());
		assertEquals("CS 4 has no term available yet.", plan.getUnplaced().get(0).getReason());
	}

	@Test
	void leavesMissingPositionUnplacedAndMapsOtherTypesInOrder() {
		GeneratedPlan plan = checkedPlan(List.of(
				course(1, 0, "Major", false, null),
				course(3, 4, "New requirement", false, null),
				course(4, 3, "Major", false, null),
				course(2, 2, null, false, null),
				course(5, 0, "Elective", false, null)), sessions(), List.of(), List.of(), Map.of(), Map.of(), Map.of());
		assertEquals(3, plan.getTerms().size());
		assertEquals(7, plan.getTerms().get(0).getTermId());
		assertEquals(2, plan.getTerms().get(0).getEntries().get(0).getCourseId());
		assertEquals(9, plan.getTerms().get(1).getTermId());
		assertEquals(11, plan.getTerms().get(2).getTermId());
		assertEquals(3, plan.getTerms().get(2).getEntries().get(0).getCourseId());
		assertEquals(1, plan.getUnplaced().size());
		assertEquals(1, plan.getUnplaced().get(0).getCourseId());
		assertEquals("Roadmap gives CS 1 no term.", plan.getUnplaced().get(0).getReason());
	}

	@Test
	void movesDependentAfterPrerequisiteFromLaterRoadmapPosition() {
		assertEquals(List.of("7:2", "9:1"), schedule(List.of(required(1, 1), required(2, 2)),
				List.of(group(1, 2)), List.of(), Map.of()));
	}

	@Test
	void movesEachCourseInPrerequisiteChain() {
		assertEquals(List.of("7:3", "9:2", "11:1"), schedule(List.of(required(1, 1), required(2, 1), required(3, 1)),
				List.of(group(1, 2), group(2, 3)), List.of(), Map.of()));
	}

	@Test
	void placesCourseWhenOneOptionMeetsGroup() {
		assertEquals(List.of("7:2", "9:1", "11:3"), schedule(List.of(required(1, 1), required(2, 1), required(3, 1)),
				List.of(group(1, 2, 3), group(3, 1)), List.of(), Map.of()));
	}

	@Test
	void movesDependentAfterLaterSavedPrerequisite() {
		assertEquals(List.of("11:1"), schedule(List.of(required(1, 1)), List.of(group(1, 2)),
				List.of(planned(2, 20272)), Map.of()));
	}

	@Test
	void listsMissingCourseAndPlacementChoices() {
		assertEquals(List.of("1:Needs CS 4 or placement M-I first.", "2:Needs placement M-II first."),
				schedule(List.of(required(1, 1), required(2, 1)), List.of(group(1, 4), group(2)),
						List.of(), Map.of(1, List.of("M-I"), 2, List.of("M-II"))));
	}

	@Test
	void explainsWhenPrerequisitesFinishInLastTerm() {
		assertEquals(List.of("1:Prerequisites finish too late for the available terms."),
				schedule(List.of(required(1, 1)), List.of(group(1, 2)), List.of(planned(2, 20274)), Map.of()));
	}

	@Test
	void listsDependentOfUnplacedCourseWithItsOwnReason() {
		assertEquals(List.of("1:Needs CS 2 first.", "2:Needs CS 3 first."), schedule(List.of(required(1, 1),
				required(2, 1)), List.of(group(1, 2), group(2, 3)), List.of(), Map.of()));
	}

	@Test
	void listsCoursesInCycle() {
		assertEquals(List.of("1:Needs CS 2 first.", "2:Needs CS 1 first."), schedule(List.of(required(1, 1),
				required(2, 1)), List.of(group(1, 2), group(2, 1)), List.of(), Map.of()));
	}

	@Test
	void usesSavedOrOptionBeforePendingOption() {
		assertEquals(List.of("7:1", "9:3"), schedule(List.of(required(1, 1), required(3, 2)),
				List.of(group(1, 2, 3)), List.of(planned(2, 20262)), Map.of()));
	}

	@Test
	void sortsProposedRowsByCourseCodeWithinTerm() {
		assertEquals(List.of("7:2", "7:10", "9:3"), schedule(List.of(required(2, 1), required(10, 1),
				required(3, 2)), List.of(group(2, 3, 4)), List.of(planned(4, 20262)), Map.of()));
	}

	@Test
	void suggestsOneCourseBeforeDependent() {
		assertEquals(List.of("7:4", "9:2*", "11:1"), suggestions(List.of(required(1, 1), required(4, 1)),
				List.of(group(1, 2, 3), group(2, 4), group(3, 4)), List.of(), Map.of(), Map.of()));
	}

	@Test
	void leavesPlacementGroupUnplaced() {
		assertEquals(List.of("1:Needs CS 2 or placement M-I first."), suggestions(List.of(required(1, 1)),
				List.of(group(1, 2)), List.of(), Map.of(1, List.of("M-I")), Map.of()));
	}

	@Test
	void sharesSuggestionWhenRoadmapAlreadyMeetsPlacementGroup() {
		assertEquals(List.of("7:2", "7:10*", "9:1", "9:4"), suggestions(
				List.of(required(1, 2), required(2, 1), required(4, 1)),
				List.of(group(1, 2, 10), group(4, 10)), List.of(), Map.of(1, List.of("M-I")), Map.of()));
	}

	@Test
	void sharesSuggestionWhenSavedCourseAlreadyMeetsPlacementGroup() {
		assertEquals(List.of("7:10*", "9:1", "9:4"), suggestions(List.of(required(1, 2), required(4, 1)),
				List.of(group(1, 3, 10), group(4, 10)), List.of(planned(3, 20264)), Map.of(1, List.of("M-I")), Map.of()));
	}

	@Test
	void countsSuggestionFromCourseOnlyGroupTowardPlacementGroup() {
		assertEquals(List.of("7:10*", "9:1", "9:4"), suggestions(List.of(required(1, 2), required(4, 1)),
				List.of(group(1, 10), group(4, 10)), List.of(), Map.of(1, List.of("M-I")), Map.of()));
	}

	@Test
	void triesSuggestionWhenRoadmapOptionIsInLastTerm() {
		assertEquals(List.of("7:10*", "9:1", "9:5", "11:4"), suggestions(List.of(required(1, 1), required(5, 2),
				required(4, 3)),
				List.of(group(1, 4, 10)), List.of(), Map.of(), Map.of()));
	}

	@Test
	void suggestsCoursesForBothGroups() {
		PrerequisiteGroup second = new PrerequisiteGroup(5, 1);
		second.addOption(3, "CS 3");
		assertEquals(List.of("7:2*", "7:3*", "9:1"), suggestions(List.of(required(1, 1)),
				List.of(group(1, 2), second), List.of(), Map.of(), Map.of()));
	}

	@Test
	void sharesOneSuggestionBetweenDependents() {
		assertEquals(List.of("7:3*", "9:1", "9:2"), suggestions(List.of(required(1, 1), required(2, 1)),
				List.of(group(1, 3), group(2, 3)), List.of(), Map.of(), Map.of()));
	}

	@Test
	void skipsGroupsAlreadyMetByPassedSavedOrProposedCourses() {
		assertEquals(List.of("7:3", "7:10*", "9:1"), suggestions(
				List.of(required(1, 1), required(3, 1), course(8, 1, "Major", true, null)),
				List.of(group(1, 2), extraGroup(6, 3), extraGroup(7, 10)),
				List.of(planned(2, 20262)), Map.of(), Map.of()));
	}

	@Test
	void waitsForLaterRoadmapOptionThatNeedsSuggestion() {
		assertEquals(List.of("7:3*", "9:2", "11:1"), suggestions(List.of(required(1, 1), required(2, 2)),
				List.of(group(1, 2, 10), group(2, 3)), List.of(), Map.of(), Map.of()));
	}

	@Test
	void waitsForSamePositionRoadmapOptionThatNeedsSuggestion() {
		assertEquals(List.of("7:3*", "9:2", "11:1"), suggestions(List.of(required(1, 1), required(2, 1)),
				List.of(group(1, 2, 10), group(2, 3)), List.of(), Map.of(), Map.of()));
	}

	@Test
	void suggestsAnOptionToBreakRoadmapCycle() {
		assertEquals(List.of("7:10*", "9:1", "11:2"), suggestions(List.of(required(1, 1), required(2, 1)),
				List.of(group(1, 2, 10), group(2, 1)), List.of(), Map.of(), Map.of()));
	}

	@Test
	void leavesCourseUnplacedWhenAnotherGroupCannotBeMet() {
		assertEquals(List.of("1:Needs CS 2 and CS 3 first."), suggestions(List.of(required(1, 1)),
				List.of(group(1, 2), extraGroup(5, 3), group(3, 4)), List.of(), Map.of(), Map.of()));
	}

	@Test
	void keepsSavedOptionWhenSuggestingForAnotherGroup() {
		assertEquals(List.of("7:3*", "9:1"), suggestions(List.of(required(1, 1)),
				List.of(group(1, 2), extraGroup(5, 3)), List.of(planned(2, 20262)), Map.of(), Map.of()));
	}

	@Test
	void picksOptionsThatKeepTheWholeRoadmapWithinThreeTerms() {
		assertEquals(List.of("7:10*", "7:12*", "9:2", "9:3", "11:1"), suggestions(
				List.of(required(1, 1), required(2, 1), required(3, 2)),
				List.of(group(1, 2), group(2, 3, 10), group(3, 12)), List.of(), Map.of(), Map.of()));
	}

	@Test
	void picksOneOptionThatBreaksTheWholeCycle() {
		assertEquals(List.of("7:11*", "9:2", "11:1", "11:3"), schedule(
				List.of(required(1, 1), required(2, 1), required(3, 1)),
				List.of(group(1, 2, 10), group(2, 3, 11), group(3, 2, 12)), List.of(), Map.of(), catalog(), Map.of(), sessions(4)));
	}

	@Test
	void picksOneOptionThatCoversBothGroups() {
		assertEquals(List.of("7:10*", "9:1", "9:4"), suggestions(List.of(required(1, 1), required(4, 1)),
				List.of(group(1, 2, 10), group(4, 3, 10)), List.of(), Map.of(), Map.of()));
	}

	@Test
	void rejectsTrialWithUnplacedSuggestionEvenWhenItPlacesMoreRoadmapCourses() {
		List<RoadmapCourse> courses = List.of(required(1, 1));
		List<PrerequisiteGroup> groups = List.of(group(1, 2), group(3, 4));
		List<RoadmapCourse> chosen = List.of(required(2, 1), required(3, 1));
		PlanGenerator.Placement trial = new PlanGenerator.Placement(courses, PlanGenerator.roadmapSlots(courses),
				sessions(), List.of(),
				groups, Map.of(), NO_UD_GE_RULE, chosen);
		assertEquals(0, trial.remaining());
		assertFalse(PlanGenerator.isLegal(trial, chosen, 0, groups, Map.of()));
	}

	@Test
	void breaksEqualCountAndSizeTieByLowerCourseNumbers() {
		assertEquals(List.of("7:2*", "7:3*", "9:1", "9:4", "9:5", "9:7", "6:Needs CS 10 first."),
				suggestions(List.of(required(1, 1), required(4, 1), required(5, 1), required(6, 1), required(7, 1)),
						List.of(group(1, 2, 3), group(4, 2, 10), group(5, 3), group(6, 10), group(7, 2)),
						List.of(), Map.of(7, List.of("M-I")), Map.of()));
	}

	@Test
	void leavesOutOptionCoveredByOtherSuggestions() {
		assertEquals(List.of("7:3*", "7:10*", "9:1", "9:4", "9:5", "9:6"), suggestions(
				List.of(required(1, 1), required(4, 1), required(5, 1), required(6, 1)),
				List.of(group(1, 2, 3), group(4, 2, 10), group(5, 3), group(6, 10)),
				List.of(), Map.of(), Map.of()));
	}

	@Test
	void prefersLowerRiskSetWhenItPlacesTheSameCount() {
		PrerequisiteGroup second = extraGroup(5, 3);
		second.addOption(11, "CS 11");
		assertEquals(List.of("7:2*", "7:10*", "9:4", "11:11*", "12:1"), schedule(
				List.of(required(1, 1), required(4, 1)),
				List.of(group(1, 2), second, group(4, 10), group(11, 4)),
				List.of(), Map.of(), catalog(), Map.of(3, "High"), sessions(4)));
	}

	@Test
	void placesEachSuggestionAfterItsPrerequisites() {
		assertEquals(List.of("7:3", "9:11*", "11:2", "12:1"), schedule(
				List.of(required(1, 1), required(2, 1), required(3, 3)),
				List.of(group(1, 2, 10), group(2, 11), group(11, 1, 3)),
				List.of(), Map.of(), catalog(), Map.of(), sessions(5)));
	}

	@Test
	void choosesOptionsThatFitBeforeTheirDependent() {
		assertEquals(List.of("7:11*", "7:12*", "9:1", "9:5"), suggestions(
				List.of(required(1, 1), required(5, 2)),
				List.of(group(1, 11), extraGroup(7, 10, 12), group(10, 5)),
				List.of(), Map.of(), Map.of()));
	}

	@Test
	void placesSuggestionAndItsSuggestedPrerequisite() {
		assertEquals(List.of("7:11*", "9:10*", "11:1"), suggestions(List.of(required(1, 1)),
				List.of(group(1, 10), group(10, 11)), List.of(), Map.of(), Map.of()));
	}

	private PrerequisiteGroup extraGroup(int id, int... options) {
		PrerequisiteGroup group = new PrerequisiteGroup(id, 1);
		for (int option : options) {
			group.addOption(option, "CS " + option);
		}
		return group;
	}

	@Test
	void keepsSuggestionThatAnotherSuggestionNeeds() {
		assertEquals(List.of("7:3*", "9:2*", "11:1"), suggestions(List.of(required(1, 1)),
				List.of(group(1, 2), group(2, 3)), List.of(), Map.of(), Map.of()));
	}

	@Test
	void skipsOptionWhenNoLaterTermRemainsForDependent() {
		assertEquals(List.of("1:Needs CS 2 first."), suggestions(List.of(required(1, 1)),
				List.of(group(1, 2), group(2, 3)), List.of(planned(3, 20272)), Map.of(), Map.of()));
	}

	@Test
	void prefersLowerRiskBeforeCourseNumber() {
		assertEquals(List.of("7:10*", "9:1"), suggestions(List.of(required(1, 1)), List.of(group(1, 10, 3, 2)),
				List.of(), Map.of(), Map.of(2, "Medium", 10, "Low", 3, "High")));
	}

	@Test
	void keepsCourseOnlySuggestionWhenAnotherSuggestionMeetsPlacementGroup() {
		assertEquals(List.of("7:10*", "7:11*", "9:1", "9:4"), suggestions(List.of(required(1, 2), required(4, 1)),
				fixtureGroups(new int[][] {{1, 11}, {1, 10}, {4, 10}}), List.of(), Map.of(2, List.of("M-I")), Map.of()));
	}

	@Test
	void movesAlreadyPlacedPrerequisiteEarlierSoItsDependentFits() {
		assertEquals(List.of("7:10*", "9:2", "11:1"), suggestions(
				List.of(required(1, 1), required(2, 1)), List.of(group(1, 2), group(2, 3, 10)),
				List.of(planned(3, 20272)), Map.of(), Map.of()));
	}

	@Test
	void searchesCombinedChoicesForInterdependentRoadmapCourses() {
		assertEquals(List.of("7:100*", "7:103*", "7:104*", "8:2", "8:4", "8:5", "8:6", "9:1", "9:3"), fixture(
				new int[] {1, 2, 2, 2, 2, 2}, new int[][] {{1, 2}, {1, 4}, {2, 5, 104}, {3, 2, 5}, {4, 102, 1, 103},
						{6, 100, 1, 101}, {6, 103, 3, 102}, {102, 101}}, Map.of(8, List.of("P8")), 3,
				Map.of(100, "Medium", 103, "High")));
	}

	@Test
	void placesCourseAfterSuggestedChainAndPlacementOption() {
		assertEquals(List.of("7:1", "7:102*", "8:104*", "9:3", "9:4", "10:2"), fixture(new int[] {1, 3, 4, 4},
				new int[][] {{2, 3}, {2, 104, 103}, {3, 102}, {3, 104}, {4, 102}, {100, 1, 104, 101}, {104, 1}},
				Map.of(2, List.of("P2"), 3, List.of("P3")), 5, Map.of()));
	}

	@Test
	void leavesCourseUnplacedWhenAnOutsideCourseWouldOnlyMeetPlacement() {
		assertEquals(List.of("7:102*", "7:103*", "8:1", "8:3", "9:2", "9:5", "4:Needs CS 100 or placement P5 first."),
				fixture(new int[] {2, 3, 2, 1, 1}, new int[][] {{1, 102}, {2, 103}, {2, 5, 104, 102}, {4, 5, 102},
						{4, 100}, {5, 102, 103}, {5, 100, 1}, {100, 2, 3}, {101, 102}, {104, 100, 5, 103}},
						Map.of(1, List.of("P1"), 4, List.of("P4"), 5, List.of("P5")), 4, Map.of()));
	}

	@Test
	void leavesPlacementAndLastTermOnlySuggestionsOut() {
		assertEquals(List.of("7:2",
				"1:Needs CS 3 or CS 102 or placement P1 first.", "3:Needs CS 101, and CS 102 or CS 1 first.",
				"4:Needs CS 3 or CS 1 or CS 104, and CS 103 or CS 104 or placement P6 first."), fixture(new int[] {1, 2, 1, 1},
						new int[][] {{1, 3, 102}, {1, 4, 2}, {3, 101}, {3, 102, 1}, {4, 3, 1, 104},
								{4, 103, 104}, {101, 103, 3}, {102, 4, 101, 100}, {103, 101, 104, 1}, {104, 4}},
						Map.of(1, List.of("P1"), 2, List.of("P2"), 6, List.of("P6")), 5, Map.of()));
	}

	@Test
	void omitsOptionAlreadyMetByEarlierRoadmapCourse() {
		assertEquals(List.of("7:101*", "7:104*", "8:2", "8:3", "8:4", "8:5", "9:1"), fixture(new int[] {4, 3, 3, 1, 1},
				new int[][] {{1, 100, 4}, {1, 104}, {2, 103, 101, 4}, {4, 100, 101, 2}, {4, 102, 104}, {5, 102, 101}, {5, 101}},
				Map.of(3, List.of("P3"), 4, List.of("P4")), 5, Map.of()));
	}

	@Test
	void prefersOneSharedOptionOverTwoOptionsOrAChain() {
		assertEquals(List.of("7:12*", "9:1", "9:4"), suggestions(List.of(required(1, 1), required(4, 1)),
				List.of(group(1, 3, 10, 12), group(4, 2, 12), group(10, 11)), List.of(), Map.of(), Map.of(12, "High")));
	}

	@Test
	void searchesTwelveReachableOptions() {
		assertEquals(List.of("7:100*", "9:1"), planWithOptions(12));
	}

	@Test
	void leavesCourseUnplacedWithThirteenReachableOptions() {
		assertEquals(List.of("1:Needs CS 100 or CS 101 or CS 102 or CS 103 or CS 104 or CS 105 or CS 106 or CS 107 or "
				+ "CS 108 or CS 109 or CS 110 or CS 111 or CS 112 first."), planWithOptions(13));
	}

	@Test
	void prefersLowerRiskThenLowerNumberForEqualSizeSets() {
		List<RoadmapCourse> courses = List.of(required(1, 1));
		List<PrerequisiteGroup> groups = List.of(group(1, 11, 10));
		assertEquals(List.of("7:11*", "9:1"), suggestions(courses, groups, List.of(), Map.of(), Map.of(10, "High")));
		assertEquals(List.of("7:10*", "9:1"), suggestions(courses, groups, List.of(), Map.of(), Map.of()));
	}

	@Test
	void leavesSavedRoadmapCourseOptionsOutOfSearch() {
		assertEquals(List.of("7:112*", "8:1"), schedule(
				List.of(required(1, 1), course(2, 1, "Major", false, "Fall 2026")),
				List.of(group(1, 112), outsideOptions(2)), List.of(planned(2, 20264)),
				Map.of(), outsideCatalog(13), Map.of(), consecutiveTerms(3)));
	}

	@Test
	void leavesOptionsForRoadmapCoursesWithoutAvailableTermsOutOfSearch() {
		assertEquals(List.of("7:112*", "9:1", "2:Roadmap gives CS 2 no term."), schedule(
				List.of(required(1, 1), required(2, 0)), List.of(group(1, 112), outsideOptions(2)),
				List.of(), Map.of(), outsideCatalog(13), Map.of()));
		assertEquals(List.of("7:112*", "9:1", "9:3", "11:4", "2:CS 2 has no term available yet."), schedule(
				List.of(required(1, 1), required(3, 2), required(4, 3), required(2, 4)),
				List.of(group(1, 112), outsideOptions(2)),
				List.of(), Map.of(), outsideCatalog(13), Map.of()));
	}

	@Test
	void comparesCourseNumbersAcrossEqualSizeSets() {
		Map<Integer, TranscriptCourse> options = catalog();
		options.put(13, new TranscriptCourse(13, "CS", "13", "", "3", null, true, false, false));
		assertEquals(List.of("7:10*", "7:13*", "8:1"), schedule(List.of(required(1, 1)),
				List.of(group(1, 10, 11), extraGroup(5, 12, 13), group(12, 11)), List.of(),
				Map.of(), options, Map.of(), consecutiveTerms(3)));
	}

	@Test
	void excludesPlacementOnlyOptionsFromSearchLimit() {
		assertEquals(List.of("7:100*", "9:1"), schedule(List.of(required(1, 1)),
				List.of(outsideOptions(1), extraGroup(5, 100, 112)), List.of(),
				Map.of(5, List.of("M-I")), outsideCatalog(13), Map.of()));
	}

	private PrerequisiteGroup outsideOptions(int owner) {
		PrerequisiteGroup group = new PrerequisiteGroup(owner, owner);
		for (int id = 100; id < 112; id++) {
			group.addOption(id, "CS " + id);
		}
		return group;
	}

	private List<String> planWithOptions(int count) {
		PrerequisiteGroup group = new PrerequisiteGroup(1, 1);
		for (int id = 100; id < 100 + count; id++) {
			group.addOption(id, "CS " + id);
		}
		return schedule(List.of(required(1, 1)), List.of(group), List.of(), Map.of(), outsideCatalog(count), Map.of());
	}

	private List<String> fixture(int[] positions, int[][] options, Map<Integer, List<String>> placements,
			int terms, Map<Integer, String> risks) {
		List<RoadmapCourse> courses = new ArrayList<>();
		for (int i = 0; i < positions.length; i++) {
			courses.add(required(i + 1, positions[i]));
		}
		return schedule(courses, fixtureGroups(options), List.of(), placements, outsideCatalog(5), risks, consecutiveTerms(terms));
	}

	private List<SessionInfo> consecutiveTerms(int terms) {
		List<SessionInfo> open = new ArrayList<>();
		for (int i = 0; i < terms; i++) {
			open.add(new SessionInfo(100 + i, 7 + i, "Fall", "Fall", "Fall", 20264 + i));
		}
		return open;
	}

	private List<PrerequisiteGroup> fixtureGroups(int[][] rows) {
		List<PrerequisiteGroup> groups = new ArrayList<>();
		for (int i = 0; i < rows.length; i++) {
			PrerequisiteGroup group = new PrerequisiteGroup(i + 1, rows[i][0]);
			for (int j = 1; j < rows[i].length; j++) {
				int id = rows[i][j];
				group.addOption(id, "CS " + id);
			}
			groups.add(group);
		}
		return groups;
	}

	private Map<Integer, TranscriptCourse> outsideCatalog(int count) {
		Map<Integer, TranscriptCourse> catalog = new HashMap<>();
		for (int id = 100; id < 100 + count; id++) {
			catalog.put(id, new TranscriptCourse(id, "CS", String.valueOf(id), "", "3", null, true, false, false));
		}
		return catalog;
	}

	private List<String> suggestions(List<RoadmapCourse> courses, List<PrerequisiteGroup> groups,
			List<PlannedCourse> saved, Map<Integer, List<String>> placements, Map<Integer, String> risks) {
		return schedule(courses, groups, saved, placements, catalog(), risks);
	}

	private Map<Integer, TranscriptCourse> catalog() {
		Map<Integer, TranscriptCourse> catalog = new HashMap<>();
		for (int id : List.of(2, 3, 10, 11, 12)) {
			catalog.put(id, new TranscriptCourse(id, "CS", String.valueOf(id), "", "3", null, true, false, false));
		}
		return catalog;
	}

	private List<String> schedule(List<RoadmapCourse> courses, List<PrerequisiteGroup> groups,
			List<PlannedCourse> saved, Map<Integer, List<String>> placements) {
		return schedule(courses, groups, saved, placements, Map.of(), Map.of());
	}

	private List<String> schedule(List<RoadmapCourse> courses, List<PrerequisiteGroup> groups,
			List<PlannedCourse> saved, Map<Integer, List<String>> placements,
			Map<Integer, TranscriptCourse> catalog, Map<Integer, String> risks) {
		return schedule(courses, groups, saved, placements, catalog, risks, sessions());
	}

	private List<String> schedule(List<RoadmapCourse> courses, List<PrerequisiteGroup> groups, List<PlannedCourse> saved,
			Map<Integer, List<String>> placements, Map<Integer, TranscriptCourse> catalog, Map<Integer, String> risks,
			List<SessionInfo> sessions) {
		return describe(checkedPlan(courses, sessions, saved, groups, placements, catalog, risks));
	}

	private List<String> describe(GeneratedPlan plan) {
		List<String> results = new ArrayList<>();
		for (ProposedTerm term : plan.getTerms()) {
			for (ProposedEntry entry : term.getEntries()) {
				String row = term.getTermId() + ":" + entry.getCourseId();
				if (entry.isSuggested()) {
					row = row + "*";
				}
				results.add(row);
			}
		}
		for (UnplacedCourse course : plan.getUnplaced()) {
			results.add(course.getCourseId() + ":" + course.getReason());
		}
		return results;
	}

	private GeneratedPlan checkedPlan(List<RoadmapCourse> courses, List<SessionInfo> sessions, List<PlannedCourse> saved,
			List<PrerequisiteGroup> groups, Map<Integer, List<String>> placements, Map<Integer, TranscriptCourse> catalog,
			Map<Integer, String> risks) {
		return checkedPlan(courses, sessions, saved, groups, placements, catalog, risks, List.of());
	}

	private GeneratedPlan checkedPlan(List<RoadmapCourse> courses, List<SessionInfo> sessions, List<PlannedCourse> saved,
			List<PrerequisiteGroup> groups, Map<Integer, List<String>> placements, Map<Integer, TranscriptCourse> catalog,
			Map<Integer, String> risks, List<RoadmapGeStatus> areas) {
		return checkedPlan(courses, sessions, saved, groups, placements, catalog, risks, areas, NO_UD_GE_RULE);
	}

	private GeneratedPlan checkedPlan(List<RoadmapCourse> courses, List<SessionInfo> sessions, List<PlannedCourse> saved,
			List<PrerequisiteGroup> groups, Map<Integer, List<String>> placements, Map<Integer, TranscriptCourse> catalog,
			Map<Integer, String> risks, List<RoadmapGeStatus> areas, UpperDivisionGeRule udRule) {
		GeneratedPlan plan = PlanGenerator.mapCourses(courses, sessions, saved, groups, placements,
				udRule, catalog, risks, areas);
		Set<Integer> geOptions = new HashSet<>();
		for (RoadmapGeStatus area : areas) {
			for (TranscriptCourse course : catalog.values()) {
				if (area.getCode().equals(course.getGeAreaCode())) {
					geOptions.add(course.getCourseId());
				}
			}
		}
		assertEquals(List.of(), checkPlan(plan, courses, sessions, saved, groups, placements, geOptions));
		BestPlacement best = bestPlacement(courses, sessions, saved, groups, placements, catalog);
		int placed = 0;
		for (ProposedTerm term : plan.getTerms()) {
			for (ProposedEntry entry : term.getEntries()) {
				if (best.candidateCount() > 12) {
					assertFalse(entry.isSuggested());
				}
				if (!entry.isSuggested()) {
					placed++;
				}
			}
		}
		// reference search uses first roadmap mapping only, and closing empty term can place more
		if (best.candidateCount() <= 12) {
			assertTrue(placed >= best.roadmapCount());
		}
		return plan;
	}

	static List<String> checkPlan(GeneratedPlan plan, List<RoadmapCourse> courses, List<SessionInfo> sessions,
			List<PlannedCourse> saved, List<PrerequisiteGroup> groups, Map<Integer, List<String>> placements) {
		return checkPlan(plan, courses, sessions, saved, groups, placements, Set.of());
	}

	private static List<String> checkPlan(GeneratedPlan plan, List<RoadmapCourse> courses, List<SessionInfo> sessions,
			List<PlannedCourse> saved, List<PrerequisiteGroup> groups, Map<Integer, List<String>> placements,
			Set<Integer> geOptions) {
		List<String> problems = new ArrayList<>();
		List<PlannedCourse> proposed = new ArrayList<>();
		List<RoadmapCourse> suggestions = new ArrayList<>();
		for (ProposedTerm term : plan.getTerms()) {
			for (ProposedEntry entry : term.getEntries()) {
				proposed.add(new PlannedCourse(0, entry.getCourseId(), entry.getCode(), entry.getTitle(),
						entry.getUnits(), term.getTermId(), term.getLabel(), "", term.getTermOrder(), null));
				if (entry.isSuggested() && !geOptions.contains(entry.getCourseId())) {
					String[] code = entry.getCode().split(" ", 2);
					suggestions.add(new RoadmapCourse(entry.getCourseId(), code[0], code[1], entry.getTitle(),
							String.valueOf(entry.getUnits()), 1, "Suggested", false, null));
				}
			}
		}
		List<PlannedCourse> prior = priorCourses(courses, saved);
		List<RoadmapCourse> pending = new ArrayList<>();
		for (RoadmapCourse course : courses) {
			if (!course.isPassed() && !"Elective".equals(course.getRequirementType())
					&& course.getPlannedTermLabel() == null) {
				pending.add(course);
			}
		}
		checkTermLoads(plan, saved, problems);
		if (!validProposals(proposed, prior, groups, placements)) {
			problems.add("Invalid prerequisite order");
		}
		for (RoadmapCourse suggestion : suggestions) {
			if (!hasUse(suggestion.getCourseId(), proposed, prior, groups, placements)) {
				problems.add("No course-only use for " + suggestion.getCode());
			}
			List<RoadmapCourse> kept = new ArrayList<>(suggestions);
			kept.remove(suggestion);
			boolean changed;
			do {
				PlanGenerator.Placement run = new PlanGenerator.Placement(pending, PlanGenerator.roadmapSlots(pending),
						sessions, prior,
						groups, placements, NO_UD_GE_RULE, kept);
				List<PlannedCourse> replayed = replayedProposals(run, prior.size());
				changed = false;
				for (RoadmapCourse option : new ArrayList<>(kept)) {
					if (!hasUse(option.getCourseId(), replayed, prior, groups, placements)) {
						kept.remove(option);
						changed = true;
					}
				}
				if (!changed && validProposals(replayed, prior, groups, placements)
						&& replayed.size() - kept.size() >= proposed.size() - suggestions.size()) {
					problems.add("Removable " + suggestion.getCode());
				}
			} while (changed);
		}
		return problems;
	}

	private static void checkTermLoads(GeneratedPlan plan, List<PlannedCourse> saved, List<String> problems) {
		Map<Integer, Double> savedUnits = new HashMap<>();
		for (PlannedCourse course : saved) {
			int termId = course.getTermId();
			double units = savedUnits.getOrDefault(termId, 0.0);
			savedUnits.put(termId, units + course.getUnits());
		}
		for (ProposedTerm term : plan.getTerms()) {
			double units = savedUnits.getOrDefault(term.getTermId(), 0.0);
			for (ProposedEntry entry : term.getEntries()) {
				units += entry.getUnits();
			}
			if (!term.getEntries().isEmpty() && units > UnitRules.NORMAL_LIMIT) {
				problems.add(term.getLabel() + " exceeds the unit limit: " + units);
			}
		}
	}

	private static List<PlannedCourse> priorCourses(List<RoadmapCourse> courses, List<PlannedCourse> saved) {
		List<PlannedCourse> prior = new ArrayList<>(saved);
		for (RoadmapCourse course : courses) {
			if (course.isPassed()) {
				prior.add(new PlannedCourse(0, course.getCourseId(), course.getCode(), course.getTitle(),
						0, 0, "", "", Integer.MIN_VALUE, null));
			}
		}
		return prior;
	}

	private static boolean validProposals(List<PlannedCourse> proposed, List<PlannedCourse> prior,
			List<PrerequisiteGroup> groups, Map<Integer, List<String>> placements) {
		List<PlannedCourse> all = new ArrayList<>(prior);
		all.addAll(proposed);
		PrerequisiteCheck check = new PrerequisiteCheck();
		for (PlannedCourse course : proposed) {
			if (!check.findMissing(course.getCourseId(), course.getTermOrder(), groups, all, placements).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	private static boolean hasUse(int id, List<PlannedCourse> proposed, List<PlannedCourse> prior,
			List<PrerequisiteGroup> groups, Map<Integer, List<String>> placements) {
		List<PlannedCourse> others = new ArrayList<>(prior);
		int order = Integer.MAX_VALUE;
		for (PlannedCourse course : proposed) {
			if (course.getCourseId() == id) {
				order = course.getTermOrder();
			} else {
				others.add(course);
			}
		}
		PrerequisiteCheck check = new PrerequisiteCheck();
		for (PrerequisiteGroup group : groups) {
			if (!group.hasOption(id) || !placements.getOrDefault(group.getGroupId(), List.of()).isEmpty()) {
				continue;
			}
			for (PlannedCourse owner : proposed) {
				if (owner.getCourseId() == group.getCourseId() && order < owner.getTermOrder()
						&& !check.findMissing(owner.getCourseId(), owner.getTermOrder(), List.of(group), others,
								placements).isEmpty()) {
					return true;
				}
			}
		}
		return false;
	}

	private static List<PlannedCourse> replayedProposals(PlanGenerator.Placement run, int savedCount) {
		List<PlannedCourse> entries = run.plannedCourses();
		return entries.subList(savedCount, entries.size());
	}

	static BestPlacement bestPlacement(List<RoadmapCourse> courses, List<SessionInfo> sessions,
			List<PlannedCourse> saved, List<PrerequisiteGroup> groups, Map<Integer, List<String>> placements,
			Map<Integer, TranscriptCourse> catalog) {
		BestPlacement best = new BestPlacement(sessions, priorCourses(courses, saved), groups, placements);
		Set<Integer> reached = new HashSet<>();
		List<Integer> toVisit = new ArrayList<>();
		for (RoadmapCourse course : courses) {
			reached.add(course.getCourseId());
			if (!course.isPassed() && !"Elective".equals(course.getRequirementType())
					&& course.getPlannedTermLabel() == null) {
				best.pending.add(course);
			}
		}
		for (RoadmapCourse course : best.pending) {
			// roadmap terms before this one that still have missing course each take one term
			Set<Integer> earlier = new HashSet<>();
			for (RoadmapCourse other : best.pending) {
				if (other.getSuggestedTerm() > 0 && other.getSuggestedTerm() < course.getSuggestedTerm()) {
					earlier.add(other.getSuggestedTerm());
				}
			}
			if (course.getSuggestedTerm() > 0 && earlier.size() < sessions.size()) {
				toVisit.add(course.getCourseId());
			}
		}
		for (PlannedCourse course : saved) {
			reached.add(course.getCourseId());
		}
		for (int i = 0; i < toVisit.size(); i++) {
			int owner = toVisit.get(i);
			for (PrerequisiteGroup group : groups) {
				if (group.getCourseId() != owner || !placements.getOrDefault(group.getGroupId(), List.of()).isEmpty()) {
					continue;
				}
				for (int id : group.getOptionCourseIds()) {
					TranscriptCourse option = catalog.get(id);
					if (reached.contains(id) || option == null || option.isPassed()) {
						continue;
					}
					reached.add(id);
					toVisit.add(id);
					String[] code = option.getCode().split(" ", 2);
					best.candidates.add(new RoadmapCourse(id, code[0], code[1], option.getTitle(), option.getUnits(),
							1, "Suggested", false, null));
				}
			}
		}
		if (best.candidateCount() <= 16) {
			best.trySubsets(0, new ArrayList<>());
		}
		return best;
	}

	static final class BestPlacement {
		private final List<SessionInfo> sessions;
		private final List<PlannedCourse> saved;
		private final List<PrerequisiteGroup> groups;
		private final Map<Integer, List<String>> placements;
		private final List<RoadmapCourse> pending = new ArrayList<>();
		private final List<RoadmapCourse> candidates = new ArrayList<>();
		private int roadmapCount = -1;

		BestPlacement(List<SessionInfo> sessions, List<PlannedCourse> saved, List<PrerequisiteGroup> groups,
				Map<Integer, List<String>> placements) {
			this.sessions = sessions;
			this.saved = saved;
			this.groups = groups;
			this.placements = placements;
		}

		int candidateCount() {
			return candidates.size();
		}

		int roadmapCount() {
			return roadmapCount;
		}

		private void trySubsets(int next, List<RoadmapCourse> chosen) {
			if (next < candidates.size()) {
				trySubsets(next + 1, chosen);
				List<RoadmapCourse> included = new ArrayList<>(chosen);
				included.add(candidates.get(next));
				trySubsets(next + 1, included);
				return;
			}
			PlanGenerator.Placement run = new PlanGenerator.Placement(pending, PlanGenerator.roadmapSlots(pending),
					sessions, saved,
					groups, placements, NO_UD_GE_RULE, chosen);
			List<PlannedCourse> proposed = replayedProposals(run, saved.size());
			if (!validProposals(proposed, saved, groups, placements)) {
				return;
			}
			for (RoadmapCourse option : chosen) {
				if (!hasUse(option.getCourseId(), proposed, saved, groups, placements)) {
					return;
				}
			}
			roadmapCount = Math.max(roadmapCount, proposed.size() - chosen.size());
		}
	}

	@Test
	void movesHighRiskCourseOneTermEarlier() {
		GeneratedPlan plan = checkedPlan(List.of(required(1, 1), required(2, 2)), sessions(), List.of(), List.of(),
				Map.of(), Map.of(), Map.of(2, "High"));
		assertEquals(1, plan.getTerms().size());
		assertEquals(2, plan.getTerms().get(0).getEntries().size());
	}

	@Test
	void keepsHighRiskCourseInFirstTermOrAfterItsPrerequisite() {
		assertEquals(List.of("7:1"), schedule(List.of(required(1, 1)), List.of(), List.of(), Map.of(), Map.of(),
				Map.of(1, "High")));
		assertEquals(List.of("7:1", "9:2"), schedule(List.of(required(1, 1), required(2, 2)), List.of(group(2, 1)),
				List.of(), Map.of(), Map.of(), Map.of(2, "High")));
	}

	@Test
	void movesHighRiskCourseOnlyOneTerm() {
		assertEquals(List.of("7:1", "9:2", "9:3"), schedule(List.of(required(1, 1), required(3, 2), required(2, 3)),
				List.of(), List.of(), Map.of(), Map.of(), Map.of(2, "High")));
	}

	@Test
	void keepsHighRiskCourseWhenSavedCoursesFillTheTermBefore() {
		assertEquals(List.of("9:1"), schedule(List.of(required(1, 1)), List.of(), savedLoads(17), Map.of(), Map.of(),
				Map.of(1, "High")));
	}

	@Test
	void movesHighRiskCourseIntoTermAnotherHighRiskCourseLeaves() {
		List<RoadmapCourse> courses = List.of(unitCourse(1, 1, 10), unitCourse(2, 2, 9), unitCourse(3, 2, 10),
				unitCourse(4, 3, 9));
		assertEquals(List.of("7:1", "7:2", "9:3", "9:4"), schedule(courses, List.of(), List.of(), Map.of(), Map.of(),
				Map.of(2, "High", 4, "High")));
	}

	@Test
	void givesLastUnitsOfTermBeforeToFirstHighRiskCourseByCourseCode() {
		List<RoadmapCourse> courses = List.of(unitCourse(1, 1, 10), unitCourse(2, 2, 5), unitCourse(3, 2, 5));
		assertEquals(List.of("7:1", "7:2", "9:3"), schedule(courses, List.of(), List.of(), Map.of(), Map.of(),
				Map.of(2, "High", 3, "High")));
	}

	@Test
	void movesHighRiskSuggestionAfterItsPrerequisiteMoves() {
		assertEquals(List.of("7:1", "7:2", "9:10*", "12:3"), schedule(
				List.of(required(1, 1), required(2, 2), required(3, 4)), List.of(group(3, 10), group(10, 2)),
				List.of(), Map.of(), catalog(), Map.of(2, "High", 10, "High"), sessions(4)));
	}

	@Test
	void keepsMediumLowAndUnscoredCoursesInTheirTerms() {
		assertEquals(List.of("7:1", "9:2", "9:3", "9:4"), schedule(
				List.of(required(1, 1), required(2, 2), required(3, 2), required(4, 2)), List.of(), List.of(),
				Map.of(), Map.of(), Map.of(2, "Medium", 3, "Low")));
	}

	@Test
	void keepsSavedHighRiskCourseThatFillsTheTermBeforeTheNewHighRiskCourse() {
		SessionInfo second = sessions().get(1);
		List<PlannedCourse> saved = List.of(new PlannedCourse(0, 5, "CS 5", "", 18, second.getTermId(),
				second.getTermLabel(), second.getSeason(), second.getTermOrder(), null));
		assertEquals(List.of("7:1", "11:2"), schedule(List.of(unitCourse(1, 1, 1), required(2, 3)), List.of(), saved,
				Map.of(), Map.of(), Map.of(5, "High", 2, "High")));
	}

	@Test
	void retriesRoadmapAndUpdatesReasonsAfterHighRiskMove() {
		PrerequisiteGroup outside = new PrerequisiteGroup(4, 3);
		outside.addOption(50, "CS 50");
		List<RoadmapCourse> courses = List.of(required(1, 1), required(4, 2), required(2, 3), required(3, 3));
		assertEquals(List.of("7:1", "9:2", "9:4", "11:3"), schedule(courses, List.of(group(3, 2)), List.of(),
				Map.of(), Map.of(), Map.of(2, "High")));
		assertEquals(List.of("7:1", "9:2", "9:4", "3:Needs CS 50 first."), schedule(courses,
				List.of(group(3, 2), outside), List.of(), Map.of(), Map.of(), Map.of(2, "High")));
	}

	@Test
	void keepsHighRiskCourseWhenMovingItWouldLeaveSuggestionWithoutUse() {
		// CS 1 would become a second earlier option of CS 2's group, so Suggested CS 10 would have no use.
		assertEquals(List.of("7:3", "7:10*", "9:4", "11:1", "11:2"), schedule(
				List.of(required(1, 3), required(2, 3), required(3, 1), required(4, 2)), List.of(group(2, 1, 10)),
				List.of(),
				Map.of(), catalog(), Map.of(1, "High")));
	}

	@Test
	void movesHighRiskCourseOnASecondPassWhenItsNeighbourMovesFirst() {
		// CS 1 stays while it would be a second earlier option for CS 2; CS 2 moves, then CS 1 follows.
		assertEquals(List.of("7:3", "7:10*", "9:1", "9:2", "9:4"), schedule(
				List.of(required(1, 3), required(2, 3), required(3, 1), required(4, 2)), List.of(group(2, 1, 10)),
				List.of(),
				Map.of(), catalog(), Map.of(1, "High", 2, "High")));
	}

	@Test
	void keepsDependentOfMovedCourseInItsTerm() {
		assertEquals(List.of("7:1", "7:2", "11:3"), schedule(
				List.of(required(1, 1), required(2, 2), required(3, 3)), List.of(group(3, 2)), List.of(), Map.of(),
				Map.of(), Map.of(2, "High")));
	}

	private RoadmapCourse unitCourse(int id, int position, int units) {
		return new RoadmapCourse(id, "CS", String.valueOf(id), "Course " + id, String.valueOf(units),
				position, "Major", false, null);
	}

	@Test
	void movesCourseWhenSavedCoursesLeaveTooFewUnits() {
		assertEquals(List.of("9:1"), capSchedule(List.of(withUnits(1, 4)), savedLoads(16), List.of()));
	}

	@Test
	void leavesTermOverLimitWithOnlyItsSavedCourses() {
		assertEquals(List.of("9:1"), capSchedule(List.of(withUnits(1, 1)), savedLoads(20), List.of()));
	}

	@Test
	void placesFirstCourseAtLimitAndMovesNextCourse() {
		assertEquals(List.of("7:1", "9:2"), capSchedule(List.of(withUnits(2, 1), withUnits(1, 3)),
				savedLoads(16), List.of()));
	}

	@Test
	void placesDependentAfterPrerequisiteMoves() {
		assertEquals(List.of("9:1", "11:2"), capSchedule(List.of(withUnits(1, 4), required(2, 1)),
				savedLoads(16), List.of(group(2, 1))));
	}

	@Test
	void movesSuggestionAndCountsItsUnits() {
		assertEquals(List.of("7:1", "9:10*", "11:4"), suggestions(List.of(required(1, 1), required(4, 1)),
				List.of(group(4, 10)), savedLoads(16), Map.of(), Map.of()));
	}

	@Test
	void reportsNoRoomAndLeavesDependentWithPrerequisiteReason() {
		assertEquals(List.of("1:No room under 19 units by Fall 2027.", "2:Needs CS 1 first."),
				capSchedule(List.of(withUnits(1, 4), required(2, 1)), savedLoads(16, 16, 16), List.of(group(2, 1))));
	}

	@Test
	void reportsNoRoomForCourseOverLimitOnItsOwn() {
		assertEquals(List.of("1:No room under 19 units by Fall 2027."),
				capSchedule(List.of(withUnits(1, 20)), List.of(), List.of()));
	}

	@Test
	void choosesSuggestionThatLetsBothRoadmapCoursesFit() {
		Map<Integer, TranscriptCourse> options = catalog();
		options.put(11, new TranscriptCourse(11, "CS", "11", "", "2", null, true, false, false));
		assertEquals(List.of("7:11*", "9:1", "11:2"), schedule(List.of(required(1, 1), required(2, 1)),
				List.of(group(1, 10, 11), group(2, 1)), savedLoads(17), Map.of(), options, Map.of()));
	}

	private List<String> capSchedule(List<RoadmapCourse> courses, List<PlannedCourse> saved,
			List<PrerequisiteGroup> groups) {
		return schedule(courses, groups, saved, Map.of());
	}

	private RoadmapCourse withUnits(int id, int units) {
		return new RoadmapCourse(id, "CS", String.valueOf(id), "Course " + id, String.valueOf(units),
				1, "Major", false, null);
	}

	private List<PlannedCourse> savedLoads(int... totals) {
		return savedLoads(sessions(), totals);
	}

	private List<PlannedCourse> savedLoads(List<SessionInfo> terms, int... totals) {
		List<PlannedCourse> saved = new ArrayList<>();
		int id = 200;
		for (int i = 0; i < totals.length; i++) {
			SessionInfo term = terms.get(i);
			int unitsLeft = totals[i];
			while (unitsLeft > 0) {
				int units = Math.min(5, unitsLeft);
				saved.add(new PlannedCourse(0, id, "CS " + id, "", units, term.getTermId(), term.getTermLabel(),
						term.getSeason(), term.getTermOrder(), null));
				unitsLeft -= units;
				id++;
			}
		}
		return saved;
	}

	@Test
	void findsBestLegalPlanAcrossRoadmapRowsAndSearchSizes() {
		Random random = new Random(20261118);
		for (int index = 0; index < 2000; index++) {
			checkRoadmapCase(randomRoadmap(random), index);
		}
		for (int index = 0; index < 20; index++) {
			checkRoadmapCase(wideRoadmap(random, 9 + index % 5), 2000 + index);
		}
		Random capRandom = new Random(20261123);
		for (int index = 0; index < 300; index++) {
			checkRoadmapCase(capRoadmap(capRandom), 2020 + index);
		}
	}

	private SweepRoadmap randomRoadmap(Random random) {
		int termCount = 3 + random.nextInt(3);
		int courseCount = 3 + random.nextInt(4);
		SweepRoadmap input = new SweepRoadmap(consecutiveTerms(termCount), outsideCatalog(5));
		List<Integer> options = new ArrayList<>();
		Set<Integer> passed = new HashSet<>();
		for (int id = 1; id <= courseCount; id++) {
			int position = 1 + random.nextInt(termCount - 1);
			int kind = random.nextInt(8);
			String type = "Major";
			String savedTerm = null;
			if (kind == 0) {
				input.saved.add(savedCourse(id, input.sessions.get(random.nextInt(termCount))));
				savedTerm = "Fall";
			} else if (kind == 1) {
				type = "Elective";
			} else if (kind == 2) {
				passed.add(id);
			} else if (kind == 3) {
				position = 0;
			} else if (kind == 4) {
				position = termCount + 2;
			}
			input.courses.add(course(id, position, type, passed.contains(id), savedTerm));
			options.add(id);
			if (random.nextInt(3) == 0) {
				input.risks.put(id, "High");
			}
		}
		for (int id = 100; id < 105; id++) {
			options.add(id);
		}
		for (int owner : options) {
			int groupCount = random.nextInt(3);
			if (owner >= 100) {
				groupCount = random.nextInt(2);
			}
			for (int index = 0; index < groupCount; index++) {
				int groupId = input.groups.size() + 1;
				PrerequisiteGroup group = new PrerequisiteGroup(groupId, owner);
				int optionCount = 1 + random.nextInt(3);
				Set<Integer> chosen = new HashSet<>();
				for (int i = 0; i < optionCount; i++) {
					int option = options.get(random.nextInt(options.size()));
					if (option != owner && !chosen.contains(option)) {
						chosen.add(option);
						group.addOption(option, "CS " + option);
					}
				}
				if (!Collections.disjoint(passed, group.getOptionCourseIds())) {
					continue;
				}
				input.groups.add(group);
				if (random.nextInt(8) == 0) {
					input.placements.put(groupId, List.of("M-I"));
				}
			}
		}
		if (random.nextBoolean()) {
			input.saved.add(savedCourse(104, input.sessions.get(termCount - 1)));
			input.risks.put(101, "High");
		}
		return input;
	}

	private SweepRoadmap wideRoadmap(Random random, int candidates) {
		int termCount = 3 + random.nextInt(3);
		SweepRoadmap input = new SweepRoadmap(consecutiveTerms(termCount), outsideCatalog(candidates + 7));
		input.courses.add(required(1, 1));
		input.courses.add(course(2, 2, "Major", false, "Fall"));
		input.courses.add(course(3, 2, "Elective", false, null));
		input.courses.add(required(4, 0));
		input.courses.add(required(5, termCount + 1));
		input.courses.add(course(6, 1, "Major", true, null));
		SessionInfo last = input.sessions.get(termCount - 1);
		input.saved.add(savedCourse(2, last));
		int savedOption = 100 + candidates;
		input.saved.add(savedCourse(savedOption, last));
		PrerequisiteGroup options = new PrerequisiteGroup(1, 1);
		for (int id = 100; id < savedOption - 1; id++) {
			options.addOption(id, "CS " + id);
		}
		options.addOption(savedOption, "CS " + savedOption);
		input.groups.add(options);
		input.groups.add(group(100, savedOption - 1));
		for (int owner = 2; owner <= 6; owner++) {
			input.groups.add(group(owner, savedOption + owner - 1));
		}
		input.groups.add(extraGroup(7, 101, savedOption + 6));
		input.placements.put(7, List.of("M-I"));
		input.risks.put(101, "High");
		return input;
	}

	private SweepRoadmap capRoadmap(Random random) {
		int terms = 3 + random.nextInt(3);
		SweepRoadmap input = new SweepRoadmap(consecutiveTerms(terms), Map.of());
		int courses = 3 + random.nextInt(4);
		for (int id = 1; id <= courses; id++) {
			input.courses.add(withUnits(id, 1 + random.nextInt(5)));
			if (random.nextBoolean()) {
				input.risks.put(id, "High");
			}
		}
		int[] loads = new int[terms];
		for (int i = 0; i < terms; i++) {
			loads[i] = 13 + random.nextInt(7);
		}
		input.saved.addAll(savedLoads(input.sessions, loads));
		return input;
	}

	private PlannedCourse savedCourse(int id, SessionInfo term) {
		return new PlannedCourse(0, id, "CS " + id, "", 3, term.getTermId(), term.getTermLabel(),
				term.getSeason(), term.getTermOrder(), null);
	}

	private void checkRoadmapCase(SweepRoadmap input, int index) {
		try {
			checkedPlan(input.courses, input.sessions, input.saved, input.groups, input.placements,
					input.catalog, input.risks);
		} catch (AssertionError | RuntimeException failure) {
			throw new AssertionError("Roadmap " + index + ": " + input.describe(), failure);
		}
	}

	private static final class SweepRoadmap {
		private final List<RoadmapCourse> courses = new ArrayList<>();
		private final List<PlannedCourse> saved = new ArrayList<>();
		private final List<PrerequisiteGroup> groups = new ArrayList<>();
		private final Map<Integer, List<String>> placements = new HashMap<>();
		private final Map<Integer, String> risks = new HashMap<>();
		private final List<SessionInfo> sessions;
		private final Map<Integer, TranscriptCourse> catalog;

		SweepRoadmap(List<SessionInfo> sessions, Map<Integer, TranscriptCourse> catalog) {
			this.sessions = sessions;
			this.catalog = catalog;
		}

		String describe() {
			List<String> rows = new ArrayList<>();
			for (RoadmapCourse course : courses) {
				rows.add(course.getCode() + "@" + course.getSuggestedTerm() + " " + course.getRequirementType()
						+ " passed=" + course.isPassed() + " saved=" + course.getPlannedTermLabel());
			}
			List<String> needs = new ArrayList<>();
			for (PrerequisiteGroup group : groups) {
				needs.add(group.getCourseId() + " needs " + group.getOptionCodes()
						+ " placement=" + placements.get(group.getGroupId()));
			}
			List<String> savedRows = new ArrayList<>();
			for (PlannedCourse course : saved) {
				savedRows.add(course.getCode() + "@" + course.getTermId());
			}
			return rows + ", " + sessions.size() + " terms, groups=" + needs + ", outside=" + catalog.keySet()
					+ ", saved=" + savedRows + ", risks=" + risks;
		}
	}

	private RoadmapCourse required(int id, int position) {
		return course(id, position, "Major", false, null);
	}

	private PlannedCourse planned(int id, int order) {
		return new PlannedCourse(0, id, "CS " + id, "", 3, 7, "", "", order, null);
	}

	private PrerequisiteGroup group(int id, int... options) {
		PrerequisiteGroup group = new PrerequisiteGroup(id, id);
		for (int option : options) {
			group.addOption(option, "CS " + option);
		}
		return group;
	}

	private RoadmapCourse course(int id, int position, String type, boolean passed, String planned) {
		return new RoadmapCourse(id, "CS", String.valueOf(id), "Course " + id, "3",
				position, type, passed, planned);
	}

	private List<SessionInfo> sessions() {
		return List.of(
				new SessionInfo(9, 7, "Fall", "Fall 2026", "Fall 2026", 20264),
				new SessionInfo(11, 9, "Spring", "Spring 2027", "Spring 2027", 20272),
				new SessionInfo(12, 11, "Fall", "Fall 2027", "Fall 2027", 20274));
	}
	private List<SessionInfo> sessions(int count) {
		List<SessionInfo> terms = new ArrayList<>(sessions());
		terms.add(new SessionInfo(13, 12, "Spring", "Spring 2028", "Spring 2028", 20282));
		terms.add(new SessionInfo(15, 13, "Fall", "Fall 2028", "Fall 2028", 20284));
		return terms.subList(0, count);
	}
}

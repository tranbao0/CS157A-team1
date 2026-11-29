package com.coursecraft.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.coursecraft.model.PlannedCourse;

/*
 * SJSU rule for every upper division (UD) GE course: completion of core GE and upper division standing.
 * Core GE = lower division GE areas student's roadmap requires (every lower division area when roadmap lists none).
 * Upper division standing = 60 units, counting passed courses and courses planned in earlier terms.
 * Area is met when GeAreaCredit counts enough passed or earlier planned courses for it (Area 4 needs 2),
 * or by placement (W-I -> 1A, M-I -> 2). Same counting as RoadmapDao GE audit and PlanGenerator.
 * prerequisite_groups cannot hold this rule, so PrerequisiteCheck and PlanAvailability ask this class too.
 * Some courses with no UD GE area have same catalog rule, OTHER_COURSES lists them,
 * and GeRuleDao also adds courses of GE sequences (CMPE/ENGR 195A/B), which have no area of their own.
 */
public class UpperDivisionGeRule {

	public static final double STANDING_UNITS = 60.0;

	// non UD GE courses whose catalog prerequisite also says completion of core GE and upper division standing
	public static final Set<String> OTHER_COURSES = Set.of("CS 100W");

	private final GeAreaCredit credit;
	private final Set<Integer> passedIds;
	private final Set<String> placementAreas;
	// TreeSet sorts area codes, so message lists 1A, 1B ... 6 in order
	private final Set<String> coreAreas;
	// IDs of courses rule covers besides UD GE courses
	private final Set<Integer> otherCourseIds;

	public UpperDivisionGeRule(GeAreaCredit credit, Set<Integer> passedIds, Set<String> placementAreas,
			Set<String> coreAreas, Set<Integer> otherCourseIds) {
		this.credit = credit;
		this.passedIds = passedIds;
		this.placementAreas = placementAreas;
		this.coreAreas = new TreeSet<>(coreAreas);
		this.otherCourseIds = otherCourseIds;
	}

	// short form for tests: every area needs one course, no GE sequences
	public UpperDivisionGeRule(Map<Integer, String> courseAreas, Map<Integer, Double> courseUnits,
			Set<Integer> passedIds, Set<String> placementAreas, Set<String> coreAreas, Set<Integer> otherCourseIds) {
		this(new GeAreaCredit(courseAreas, courseUnits, Map.of(), List.of()), passedIds, placementAreas, coreAreas,
				otherCourseIds);
	}

	// tells if rule covers course: UD GE course (area code starts with UD) or one of other courses
	public boolean appliesTo(int courseId) {
		if (otherCourseIds.contains(courseId)) {
			return true;
		}
		String area = credit.areaOf(courseId);
		return area != null && area.startsWith("UD");
	}

	/*
	 * Lists what student still misses before course can go in target term, empty when met or rule does not apply.
	 * skipCourseId is left out of plan, plan remove passes course being removed. Pass 0 to skip nothing.
	 */
	public List<String> findMissing(int courseId, int targetTermOrder, List<PlannedCourse> planned,
			int skipCourseId) {
		List<String> missing = new ArrayList<>();
		if (!appliesTo(courseId)) {
			return missing;
		}

		// passed courses, then earlier planned ones, a course in both counts once
		Set<Integer> counted = new HashSet<>(passedIds);
		for (PlannedCourse course : planned) {
			if (course.getCourseId() != skipCourseId && course.getTermOrder() < targetTermOrder) {
				counted.add(course.getCourseId());
			}
		}
		double units = 0;
		for (int id : counted) {
			units = units + credit.unitsOf(id);
		}

		if (units < STANDING_UNITS) {
			missing.add("upper division standing (60 units passed or planned before this term, "
					+ formatUnits(units) + " so far)");
		}

		Map<String, Integer> counts = credit.countAreas(counted);
		List<String> openAreas = new ArrayList<>();
		for (String area : coreAreas) {
			if (!placementAreas.contains(area) && credit.remaining(area, counts) > 0) {
				int needed = credit.coursesNeeded(area);
				if (needed > 1) {
					openAreas.add(area + " (" + needed + " courses)");
				} else {
					openAreas.add(area);
				}
			}
		}
		if (openAreas.size() == 1) {
			missing.add("core GE Area " + openAreas.get(0));
		} else if (openAreas.size() > 1) {
			missing.add("core GE Areas " + String.join(", ", openAreas));
		}
		return missing;
	}

	/*
	 * Tells if removing planned course breaks UD GE course planned in later term.
	 * Only counts when later course meets rule now and stops meeting it without removed course.
	 */
	public boolean isBrokenByRemoving(int laterCourseId, int laterTermOrder, List<PlannedCourse> planned,
			int removedCourseId) {
		return findMissing(laterCourseId, laterTermOrder, planned, 0).isEmpty()
				&& !findMissing(laterCourseId, laterTermOrder, planned, removedCourseId).isEmpty();
	}

	// 45.0 shows as "45", 45.5 stays "45.5"
	private static String formatUnits(double units) {
		if (units == Math.floor(units)) {
			return String.valueOf((long) units);
		}
		return String.valueOf(units);
	}
}

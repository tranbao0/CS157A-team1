package com.coursecraft.service;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.coursecraft.model.GeSequence;

/*
   Counts how many courses a set of courses gives each GE area, the one rule GE audit,
   UpperDivisionGeRule and PlanGenerator share:
   - course counts once for its ge_area_code,
   - 4-unit 5A or 5B course also counts for 5C (lab built in),
   - GE sequence counts once for each of its areas, only when every course in it is in the set.
   Area is met when its count reaches courses_needed (Area 4 needs 2). Placements are checked by callers.
   Sequences given here already fit student's major, GeRuleDao leaves out the rest.
 */
public class GeAreaCredit {

	// course ID -> GE area code, only courses that have one
	private final Map<Integer, String> courseAreas;
	// course ID -> units, every course
	private final Map<Integer, Double> courseUnits;
	// area code -> courses needed, area missing here needs 1
	private final Map<String, Integer> coursesNeeded;
	private final List<GeSequence> sequences;

	public GeAreaCredit(Map<Integer, String> courseAreas, Map<Integer, Double> courseUnits,
			Map<String, Integer> coursesNeeded, List<GeSequence> sequences) {
		this.courseAreas = courseAreas;
		this.courseUnits = courseUnits;
		this.coursesNeeded = coursesNeeded;
		this.sequences = sequences;
	}

	public String areaOf(int courseId) {
		return courseAreas.get(courseId);
	}

	public double unitsOf(int courseId) {
		Double units = courseUnits.get(courseId);
		if (units == null) {
			return 0;
		}
		return units;
	}

	public int coursesNeeded(String area) {
		Integer needed = coursesNeeded.get(area);
		if (needed == null) {
			return 1;
		}
		return needed;
	}

	public List<GeSequence> getSequences() {
		return sequences;
	}

	// tells if course is 4-unit 5A or 5B course, which also meets 5C
	public boolean isLabCourse(int courseId) {
		String area = courseAreas.get(courseId);
		return ("5A".equals(area) || "5B".equals(area)) && unitsOf(courseId) >= 4.0;
	}

	// area code -> courses counted for it, areas with none are left out
	public Map<String, Integer> countAreas(Collection<Integer> courseIds) {
		Set<Integer> ids = new HashSet<>(courseIds);
		Map<String, Integer> counts = new HashMap<>();
		for (int courseId : ids) {
			String area = courseAreas.get(courseId);
			if (area != null) {
				addOne(counts, area);
			}
			if (isLabCourse(courseId)) {
				addOne(counts, "5C");
			}
		}
		for (GeSequence sequence : sequences) {
			if (ids.containsAll(sequence.getCourseIds())) {
				for (String area : sequence.getAreas()) {
					addOne(counts, area);
				}
			}
		}
		return counts;
	}

	// tells if course gives area credit: its own area, 5C as 4-unit lab course, or as part of sequence for area
	public boolean givesCredit(int courseId, String area) {
		if (area.equals(courseAreas.get(courseId)) || ("5C".equals(area) && isLabCourse(courseId))) {
			return true;
		}
		for (GeSequence sequence : sequences) {
			if (sequence.getAreas().contains(area) && sequence.getCourseIds().contains(courseId)) {
				return true;
			}
		}
		return false;
	}

	// courses still needed for area after counts, 0 when met
	public int remaining(String area, Map<String, Integer> counts) {
		int done = 0;
		if (counts.containsKey(area)) {
			done = counts.get(area);
		}
		return Math.max(0, coursesNeeded(area) - done);
	}

	// sequence in courseIds that meets area, null when none
	public GeSequence findCompletedSequence(String area, Collection<Integer> courseIds) {
		Set<Integer> ids = new HashSet<>(courseIds);
		for (GeSequence sequence : sequences) {
			if (sequence.getAreas().contains(area) && ids.containsAll(sequence.getCourseIds())) {
				return sequence;
			}
		}
		return null;
	}

	private static void addOne(Map<String, Integer> counts, String area) {
		if (counts.containsKey(area)) {
			counts.put(area, counts.get(area) + 1);
		} else {
			counts.put(area, 1);
		}
	}
}

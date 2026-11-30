package com.coursecraft.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.coursecraft.model.PlannedCourse;

/*
   Catalog rule "not open to students who completed" from course_exclusions,
   e.g. ENGL 2 is not open to students who completed ENGL 1B, and ENGL 1B not to those who completed ENGL 2.
   Passed course closes course for good. Planned course closes it too, in any term:
   planned earlier the other course gets completed first, planned later this one would have to be dropped.
   Plan add, + Plan reason and plan generation all ask this class.
 */
public class CourseExclusions {

	public static final CourseExclusions NONE = new CourseExclusions(Map.of(), Map.of());

	// course ID -> courses whose completion closes it
	private final Map<Integer, Set<Integer>> closedBy;
	// course ID -> code like "ENGL 1B", for every course in closedBy
	private final Map<Integer, String> codes;

	public CourseExclusions(Map<Integer, Set<Integer>> closedBy, Map<Integer, String> codes) {
		this.closedBy = closedBy;
		this.codes = codes;
	}

	// courses whose completion closes course, empty when none
	public Set<Integer> closersOf(int courseId) {
		Set<Integer> closers = closedBy.get(courseId);
		if (closers == null) {
			return Set.of();
		}
		return closers;
	}

	// tells if some course in takenIds (passed, planned or about to be planned) closes course
	public boolean isClosed(int courseId, Collection<Integer> takenIds) {
		Set<Integer> taken = new HashSet<>(takenIds);
		for (int closer : closersOf(courseId)) {
			if (taken.contains(closer)) {
				return true;
			}
		}
		return false;
	}

	/*
	   Why student cannot take course, null when nothing closes it.
	   Passed: "ENGL 2 is not open to students who completed ENGL 1B."
	   Planned: "ENGL 2 is not open to students who complete ENGL 1B, which is in your plan for Spring 2027."
	 */
	public String findConflict(int courseId, Set<Integer> passedIds, List<PlannedCourse> planned) {
		// TreeSet tries closers in ID order, so message is the same every time
		for (int closer : new TreeSet<>(closersOf(courseId))) {
			if (passedIds.contains(closer)) {
				return codeOf(courseId) + " is not open to students who completed " + codeOf(closer) + ".";
			}
			for (PlannedCourse row : planned) {
				if (row.getCourseId() == closer) {
					return codeOf(courseId) + " is not open to students who complete " + codeOf(closer)
							+ ", which is in your plan for " + row.getTermLabel() + ".";
				}
			}
		}
		return null;
	}

	/*
	   Plan rows that can still count toward prerequisites: rows a passed course closes are left out,
	   so a saved ENGL 1B no longer gives Area 3B after ENGL 2 was passed.
	   keepCourseId stays even when closed, plan remove passes course being removed so its dependents are found.
	   Pass 0 to keep nothing extra.
	 */
	public List<PlannedCourse> withoutClosed(List<PlannedCourse> planned, Set<Integer> passedIds, int keepCourseId) {
		List<PlannedCourse> open = new ArrayList<>();
		for (PlannedCourse row : planned) {
			if (row.getCourseId() == keepCourseId || !isClosed(row.getCourseId(), passedIds)) {
				open.add(row);
			}
		}
		return open;
	}

	private String codeOf(int courseId) {
		String code = codes.get(courseId);
		if (code == null) {
			return "This course";
		}
		return code;
	}
}

package com.coursecraft.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.coursecraft.dao.CompletedDao;
import com.coursecraft.dao.CourseExclusionDao;
import com.coursecraft.dao.GeRuleDao;
import com.coursecraft.dao.PlanEntryDao;
import com.coursecraft.dao.PrerequisiteDao;
import com.coursecraft.model.PlannedCourse;
import com.coursecraft.model.PrerequisiteGroup;

/*
   Checks prerequisites against student's plan, where term of each planned course matters.
   PrerequisiteDao gives open groups (no completed course or placement meets them yet),
   PlanEntryDao gives planned courses with term order, this class checks them against each other.
   Planned course meets group only when its term comes before other course's term, same term does not count.
 */
public class PrerequisiteCheck {

	/*
	   Lists groups student still misses for course in target term, one string per group.
	   Each string lists choices like "MATH 19 or placement M-I (PPA 70+), M-II (PPA 70+)".
	   Empty list means all met, plan add then goes on to unit cap check.
	 */
	public List<String> findMissing(Connection connection, int studentId, int courseId, int targetTermOrder,
			int catalogYear) throws SQLException {
		PrerequisiteDao prerequisiteDao = new PrerequisiteDao();
		// closed saved row (ENGL 1B after passing ENGL 2) gives no credit
		List<PlannedCourse> planned = countablePlan(connection, studentId, 0);
		List<String> missing = findMissing(courseId, targetTermOrder,
				prerequisiteDao.findOpenGroupsForCourse(connection, studentId, courseId, catalogYear),
				planned, prerequisiteDao.findPlacementOptions(connection));
		// UD GE courses also need core GE and upper division standing, which groups cannot hold
		UpperDivisionGeRule udRule = new GeRuleDao().load(connection, studentId);
		missing.addAll(udRule.findMissing(courseId, targetTermOrder, planned, 0));
		return missing;
	}

	// The read model and write validation use the same group and term evaluation.
	public List<String> findMissing(int courseId, int targetTermOrder, List<PrerequisiteGroup> groups,
			List<PlannedCourse> planned, Map<Integer, List<String>> placementOptions) {

		List<String> missing = new ArrayList<>();
		for (PrerequisiteGroup group : groups) {
			if (group.getCourseId() == courseId && !isMetByPlan(group, planned, targetTermOrder, 0)) {
				String choices = String.join(" or ", group.getOptionCodes());
				List<String> placements = placementOptions.getOrDefault(group.getGroupId(), List.of());
				if (!placements.isEmpty()) {
					String placementText = "placement " + String.join(", ", placements);
					// placement-only group has no course options, so "or" goes in only when both exist
					if (choices.isEmpty()) {
						choices = placementText;
					} else {
						choices = choices + " or " + placementText;
					}
				}
				if (choices.isEmpty()) {
					choices = "a prerequisite with no listed options";
				}
				missing.add(choices);
			}
		}
		return missing;
	}

	// student's plan without rows a passed course closes, keeping keepCourseId (0 keeps nothing extra)
	private static List<PlannedCourse> countablePlan(Connection connection, int studentId, int keepCourseId)
			throws SQLException {
		return new CourseExclusionDao().load(connection).withoutClosed(
				new PlanEntryDao().findForStudent(connection, studentId),
				new CompletedDao().findPassedIds(connection, studentId), keepCourseId);
	}

	// A comma separates groups when either of two groups lists alternatives.
	public static String joinMissing(List<String> missing) {
		int count = missing.size();
		if (count < 2) {
			return String.join("", missing);
		}
		String last = missing.get(count - 1);
		String first = missing.get(0);
		if (count == 2 && !first.contains(" or ") && !last.contains(" or ")) {
			return first + " and " + last;
		}
		return String.join(", ", missing.subList(0, count - 1)) + ", and " + last;
	}

	/*
	   Lists later planned courses that would lose prerequisite if removed course left plan, in course number order.
	   Later course counts only when removed course sits in earlier term (so it really meets group)
	   and no other option of that group is planned before later course's term.
	   UD GE rule (core GE, upper division standing) is not a named prerequisite, findUdLosses checks it.
	 */
	public List<String> findDependents(Connection connection, int studentId, int removedCourseId, int catalogYear)
			throws SQLException {
		List<PrerequisiteGroup> groups = new PrerequisiteDao().findOpenGroups(connection, studentId, catalogYear);
		List<PlannedCourse> planned = countablePlan(connection, studentId, removedCourseId);
		Set<Integer> passedIds = new CompletedDao().findPassedIds(connection, studentId);

		// TreeSet keeps each code once in course number order
		Set<String> codes = new TreeSet<>(new CourseCodeOrder());
		for (PrerequisiteGroup group : groups) {
			if (group.hasOption(removedCourseId)) {
				for (PlannedCourse later : planned) {
					// later course already passed needs nothing more
					if (later.getCourseId() == group.getCourseId() && !passedIds.contains(later.getCourseId())
							&& isPlannedBefore(planned, removedCourseId, later.getTermOrder())
							&& !isMetByPlan(group, planned, later.getTermOrder(), removedCourseId)) {
						codes.add(later.getCode());
					}
				}
			}
		}

		return new ArrayList<>(codes);
	}

	/*
	   Later planned UD GE courses that would lose upper division standing or core GE area if removed course
	   left plan, course code -> what it loses, in course number order. Plan remove names these apart from
	   findDependents, since removed course is not their prerequisite, only units or GE credit they count on.
	 */
	public Map<String, UpperDivisionGeRule.Loss> findUdLosses(Connection connection, int studentId,
			int removedCourseId) throws SQLException {
		List<PlannedCourse> planned = countablePlan(connection, studentId, removedCourseId);
		Set<Integer> passedIds = new CompletedDao().findPassedIds(connection, studentId);
		UpperDivisionGeRule udRule = new GeRuleDao().load(connection, studentId);

		Map<String, UpperDivisionGeRule.Loss> losses = new TreeMap<>(new CourseCodeOrder());
		for (PlannedCourse later : planned) {
			// later course already passed needs nothing more
			if (!passedIds.contains(later.getCourseId())
					&& isPlannedBefore(planned, removedCourseId, later.getTermOrder())) {
				UpperDivisionGeRule.Loss loss = udRule.findLoss(later.getCourseId(), later.getTermOrder(), planned,
						Set.of(removedCourseId));
				if (loss != null) {
					losses.put(later.getCode(), loss);
				}
			}
		}
		return losses;
	}

	/*
	   Marks planned courses whose prerequisites run through petition term,
	   so plan card can say what breaks if petition is denied.
	   Petition term is Fall or Spring term with more than normal limit (19) units planned.
	   Walk starts with every course in petition term, then keeps adding later planned courses
	   that need walked course through open group, until no new course joins.
	   That way chains like CS 46A -> CS 46B -> CS 47 are found.
	   UD GE courses are checked against all reached courses removed together, so two interchangeable
	   5C labs in petition term, or units spread over its courses, still mark later UD GE course.
	 */
	public void markPetitionDependents(Connection connection, int studentId, int catalogYear,
			List<PlannedCourse> planned) throws SQLException {
		List<PrerequisiteGroup> groups = new PrerequisiteDao().findOpenGroups(connection, studentId, catalogYear);
		UpperDivisionGeRule udRule = new GeRuleDao().load(connection, studentId);
		Map<Integer, String> codeById = new HashMap<>();
		for (PlannedCourse course : planned) {
			codeById.put(course.getCourseId(), course.getCode());
		}

		// course ID -> petition terms it depends on, LinkedHashSet keeps them in term order
		Map<Integer, Set<String>> petitionLabels = new HashMap<>();
		// course ID -> earlier courses that link it to petition term, TreeSet sorts them in course number order
		Map<Integer, Set<String>> throughCodes = new HashMap<>();

		for (int petitionTermId : findPetitionTermIds(planned)) {
			String petitionLabel = null;
			// toWalk holds courses whose later dependents are not checked yet
			List<PlannedCourse> toWalk = new ArrayList<>();
			Set<Integer> reached = new HashSet<>();
			for (PlannedCourse course : planned) {
				if (course.getTermId() == petitionTermId) {
					toWalk.add(course);
					reached.add(course.getCourseId());
					petitionLabel = course.getTermLabel();
				}
			}

			boolean grew = true;
			while (grew) {
				while (!toWalk.isEmpty()) {
					PlannedCourse earlier = toWalk.remove(0);
					for (PlannedCourse later : planned) {
						if (later.getTermOrder() > earlier.getTermOrder()
								&& needs(groups, later, earlier.getCourseId())) {
							mark(petitionLabels, throughCodes, later.getCourseId(), petitionLabel, earlier.getCode());

							// each course gets walked once, even when several earlier courses lead to it
							if (!reached.contains(later.getCourseId())) {
								reached.add(later.getCourseId());
								toWalk.add(later);
							}
						}
					}
				}

				// every reached course could go if petition is denied, so UD GE rule checks them together
				grew = false;
				for (PlannedCourse later : planned) {
					int laterId = later.getCourseId();
					if (reached.contains(laterId)) {
						continue;
					}
					UpperDivisionGeRule.Loss loss = udRule.findLoss(laterId, later.getTermOrder(), planned, reached);
					if (loss != null) {
						for (int throughId : loss.getThroughIds()) {
							mark(petitionLabels, throughCodes, laterId, petitionLabel, codeById.get(throughId));
						}
						reached.add(laterId);
						toWalk.add(later);
						grew = true;
					}
				}
			}
		}

		for (PlannedCourse course : planned) {
			int courseId = course.getCourseId();
			if (petitionLabels.containsKey(courseId)) {
				course.setPetitionDependency(String.join(" and ", petitionLabels.get(courseId)),
						String.join(", ", throughCodes.get(courseId)));
			}
		}
	}

	// adds up units of each Fall and Spring term, keeps terms over normal limit, oldest first
	private List<Integer> findPetitionTermIds(List<PlannedCourse> planned) {
		// LinkedHashMap keeps terms in same order as planned list, which is oldest first
		Map<Integer, Double> unitsByTerm = new LinkedHashMap<>();
		for (PlannedCourse course : planned) {
			if ("Fall".equals(course.getSeason()) || "Spring".equals(course.getSeason())) {
				double units = course.getUnits();
				if (unitsByTerm.containsKey(course.getTermId())) {
					units = units + unitsByTerm.get(course.getTermId());
				}
				unitsByTerm.put(course.getTermId(), units);
			}
		}

		List<Integer> termIds = new ArrayList<>();
		for (int termId : unitsByTerm.keySet()) {
			if (unitsByTerm.get(termId) > UnitRules.NORMAL_LIMIT) {
				termIds.add(termId);
			}
		}
		return termIds;
	}

	/*
	   Tells if some option of group is planned in term before beforeTermOrder.
	   skipCourseId is left out of check, plan remove passes course being removed.
	   Pass 0 to skip nothing, no course has ID 0.
	 */
	private boolean isMetByPlan(PrerequisiteGroup group, List<PlannedCourse> planned, int beforeTermOrder,
			int skipCourseId) {
		for (PlannedCourse course : planned) {
			if (course.getCourseId() != skipCourseId && group.hasOption(course.getCourseId())
					&& course.getTermOrder() < beforeTermOrder) {
				return true;
			}
		}
		return false;
	}

	// tells if course is planned in term before beforeTermOrder
	private boolean isPlannedBefore(List<PlannedCourse> planned, int courseId, int beforeTermOrder) {
		for (PlannedCourse course : planned) {
			if (course.getCourseId() == courseId && course.getTermOrder() < beforeTermOrder) {
				return true;
			}
		}
		return false;
	}

	// tells if later course has open group earlier course counts towards
	private boolean needs(List<PrerequisiteGroup> groups, PlannedCourse later, int earlierCourseId) {
		for (PrerequisiteGroup group : groups) {
			if (group.getCourseId() == later.getCourseId() && group.hasOption(earlierCourseId)) {
				return true;
			}
		}
		return false;
	}

	// records that course depends on petition term through earlier course
	private void mark(Map<Integer, Set<String>> petitionLabels, Map<Integer, Set<String>> throughCodes, int courseId,
			String petitionLabel, String throughCode) {
		if (!petitionLabels.containsKey(courseId)) {
			petitionLabels.put(courseId, new LinkedHashSet<>());
			throughCodes.put(courseId, new TreeSet<>(new CourseCodeOrder()));
		}
		petitionLabels.get(courseId).add(petitionLabel);
		throughCodes.get(courseId).add(throughCode);
	}
}

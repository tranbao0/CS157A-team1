package com.coursecraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import com.coursecraft.dao.BottleneckScoreDao;
import com.coursecraft.dao.CourseDao;
import com.coursecraft.dao.GePickDao;
import com.coursecraft.dao.GeRuleDao;
import com.coursecraft.dao.PlanEntryDao;
import com.coursecraft.dao.PrerequisiteDao;
import com.coursecraft.dao.RoadmapDao;
import com.coursecraft.dao.SessionDao;
import com.coursecraft.dao.StudentDao;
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
import com.coursecraft.util.Db;

class PlanGeneratorPrerequisitesTest {

	@Test
	void generatedPlanCoversGeAndMeetsPrerequisites() throws SQLException {
		List<String> failures = new ArrayList<>();
		try (Connection connection = Db.getConnection()) {
			List<Integer> students = new ArrayList<>();
			try (PreparedStatement statement = connection.prepareStatement(
					"SELECT student_id FROM students ORDER BY student_id");
					ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					students.add(rows.getInt("student_id"));
				}
			}
			for (int studentId : students) {
				checkProposals(connection, studentId, failures);
			}
		}
		assertEquals(List.of(), failures, String.join("\n", failures));
	}

	@Test
	void requiredCourseKeepsFallTermWithExtraSavedCourses() throws SQLException {
		try (Connection connection = Db.getConnection()) {
			connection.setAutoCommit(false);
			try {
				PlanEntryDao entries = new PlanEntryDao();
				entries.addGenerated(connection, 1, 39, 15, false);
				entries.addGenerated(connection, 1, 40, 15, false);
				assertPhil134InFall2028(connection);
				// Add MATH 142 to fill Fall 2028.
				try (PreparedStatement statement = connection.prepareStatement(
						"INSERT INTO requires_course (roadmap_id, course_id, suggested_term_position, requirement_type) "
								+ "VALUES (2, 36, 6, 'Support')")) {
					statement.executeUpdate();
				}
				List<String> failures = new ArrayList<>();
				checkProposals(connection, 1, failures);
				assertEquals(List.of(), failures, String.join("\n", failures));
				assertPhil134InFall2028(connection);
			} finally {
				connection.rollback();
			}
		}
	}

	private void assertPhil134InFall2028(Connection connection) throws SQLException {
		List<String> terms = new ArrayList<>();
		for (ProposedTerm term : new PlanGenerator().preview(connection, 1).getTerms()) {
			for (ProposedEntry entry : term.getEntries()) {
				if ("PHIL 134".equals(entry.getCode()) && !entry.isSuggested()) {
					terms.add(term.getLabel());
				}
			}
		}
		assertEquals(List.of("Fall 2028"), terms);
	}

	private void checkProposals(Connection connection, int studentId, List<String> failures) throws SQLException {
		GeneratedPlan plan = new PlanGenerator().preview(connection, studentId);
		List<PlannedCourse> planned = new PlanEntryDao().findForStudent(connection, studentId);
		int firstProposal = planned.size();
		Set<Integer> suggestedIds = new HashSet<>();
		for (ProposedTerm term : plan.getTerms()) {
			if (term.getUnits() > UnitRules.NORMAL_LIMIT) {
				failures.add("Student " + studentId + ", " + term.getLabel() + ": " + term.getUnits() + " units");
			}
			for (ProposedEntry entry : term.getEntries()) {
				if (entry.isSuggested()) {
					suggestedIds.add(entry.getCourseId());
				}
				planned.add(new PlannedCourse(0, entry.getCourseId(), entry.getCode(), entry.getTitle(),
						entry.getUnits(), term.getTermId(), term.getLabel(), null, term.getTermOrder(), null));
			}
		}

		int year = PrerequisiteDao.yearOrNewest(new StudentDao().findCatalogYear(connection, studentId));
		PrerequisiteDao prerequisites = new PrerequisiteDao();
		List<PrerequisiteGroup> groups = prerequisites.findOpenGroups(connection, studentId, year);
		Map<Integer, List<String>> placements = prerequisites.findPlacementOptions(connection);
		checkGeCoverage(connection, studentId, plan, planned, suggestedIds, groups, placements, failures);

		PrerequisiteCheck check = new PrerequisiteCheck();
		UpperDivisionGeRule udRule = new GeRuleDao().load(connection, studentId);
		for (int i = firstProposal; i < planned.size(); i++) {
			PlannedCourse course = planned.get(i);
			List<String> missing = check.findMissing(course.getCourseId(), course.getTermOrder(), groups, planned,
					placements);
			missing.addAll(udRule.findMissing(course.getCourseId(), course.getTermOrder(), planned, 0));
			if (!missing.isEmpty()) {
				failures.add("Student " + studentId + ", " + course.getCode() + ", " + course.getTermLabel()
						+ ": " + String.join("; ", missing));
			}
		}
		checkRequiredPriority(connection, studentId, planned, firstProposal, suggestedIds, groups, placements,
				udRule, failures);
	}

	private void checkRequiredPriority(Connection connection, int studentId, List<PlannedCourse> planned,
			int firstProposal, Set<Integer> suggestedIds, List<PrerequisiteGroup> groups,
			Map<Integer, List<String>> placements, UpperDivisionGeRule udRule, List<String> failures)
			throws SQLException {
		List<RoadmapCourse> waiting = new ArrayList<>();
		int earliest = Integer.MAX_VALUE;
		RoadmapDao roadmap = new RoadmapDao();
		for (RoadmapCourse course : roadmap.findCoursesForStudent(connection, studentId)) {
			if (!"Elective".equals(course.getRequirementType()) && !course.isPassed()
					&& course.getPlannedTermLabel() == null && course.getSuggestedTerm() > 0) {
				waiting.add(course);
				earliest = Math.min(earliest, course.getSuggestedTerm());
			}
		}
		Set<String> openAreas = new HashSet<>();
		for (RoadmapGeStatus area : roadmap.findGeAreasForStudent(connection, studentId)) {
			if (!area.isFulfilled()) {
				openAreas.add(area.getCode());
			}
		}
		Map<Integer, String> geAreas = new TreeMap<>();
		for (TranscriptCourse course : new CourseDao().findForTranscript(connection, studentId)) {
			if (suggestedIds.contains(course.getCourseId()) && openAreas.contains(course.getGeAreaCode())) {
				geAreas.put(course.getCourseId(), course.getGeAreaCode());
			}
		}
		List<SessionInfo> terms = new SessionDao().findUnstartedRegularTerms(connection);
		List<PlannedCourse> proposals = planned.subList(firstProposal, planned.size());
		for (RoadmapCourse course : waiting) {
			int actualOrder = Integer.MAX_VALUE;
			for (PlannedCourse proposal : proposals) {
				if (proposal.getCourseId() == course.getCourseId()) {
					actualOrder = proposal.getTermOrder();
				}
			}
			for (int i = course.getSuggestedTerm() - earliest; i < terms.size(); i++) {
				SessionInfo term = terms.get(i);
				if (term.getTermOrder() >= actualOrder) {
					break;
				}
				if (!rulesMet(course.getCourseId(), term.getTermOrder(), planned, groups, placements, udRule)) {
					continue;
				}
				double load = Double.parseDouble(course.getUnits());
				Map<String, PlannedCourse> picks = new TreeMap<>(Collections.reverseOrder());
				for (PlannedCourse row : planned) {
					if (row.getTermId() == term.getTermId()) {
						load += row.getUnits();
						String area = geAreas.get(row.getCourseId());
						if (area != null && proposals.contains(row)) {
							picks.put(area, row);
						}
					}
				}
				List<PlannedCourse> trial = new ArrayList<>(planned);
				List<String> removed = new ArrayList<>();
				for (PlannedCourse pick : picks.values()) {
					if (load <= UnitRules.NORMAL_LIMIT) {
						break;
					}
					trial.remove(pick);
					boolean legal = true;
					for (PlannedCourse proposal : proposals) {
						if (trial.contains(proposal) && !rulesMet(proposal.getCourseId(), proposal.getTermOrder(),
								trial, groups, placements, udRule)) {
							legal = false;
							break;
						}
					}
					if (legal) {
						load -= pick.getUnits();
						removed.add(pick.getCode());
					} else {
						trial.add(pick);
					}
				}
				if (!removed.isEmpty() && load <= UnitRules.NORMAL_LIMIT) {
					failures.add("Student " + studentId + ", " + course.getCode() + " can take room from "
							+ removed + " in " + term.getTermLabel());
				}
			}
		}
	}

	private boolean rulesMet(int courseId, int order, List<PlannedCourse> planned, List<PrerequisiteGroup> groups,
			Map<Integer, List<String>> placements, UpperDivisionGeRule udRule) {
		return new PrerequisiteCheck().findMissing(courseId, order, groups, planned, placements).isEmpty()
				&& udRule.findMissing(courseId, order, planned, 0).isEmpty();

	}

	private Set<Integer> otherMajorCourseIds(Connection connection, int studentId) throws SQLException {
		String sql = "SELECT rc.course_id, rc.requirement_type, rc.roadmap_id = s.roadmap_id AS own_roadmap "
				+ "FROM requires_course rc CROSS JOIN students s WHERE s.student_id = ?";
		Set<Integer> otherMajorIds = new HashSet<>();
		Set<Integer> ownIds = new HashSet<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, studentId);
			try (ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					int courseId = rows.getInt("course_id");
					if (rows.getBoolean("own_roadmap")) {
						ownIds.add(courseId);
					} else if ("Major".equals(rows.getString("requirement_type"))) {
						otherMajorIds.add(courseId);
					}
				}
			}
		}
		otherMajorIds.removeAll(ownIds);
		return otherMajorIds;
	}

	private void checkGeCoverage(Connection connection, int studentId, GeneratedPlan plan, List<PlannedCourse> planned,
			Set<Integer> suggestedIds, List<PrerequisiteGroup> groups, Map<Integer, List<String>> placements,
			List<String> failures) throws SQLException {
		Set<Integer> excludedIds = otherMajorCourseIds(connection, studentId);
		assertEquals(excludedIds, new GePickDao().findOtherMajorCourseIds(connection, studentId),
				"Other major courses for student " + studentId);
		Set<Integer> plannedIds = new HashSet<>();
		for (PlannedCourse row : planned) {
			plannedIds.add(row.getCourseId());
		}
		Set<Integer> unplacedIds = new HashSet<>();
		for (UnplacedCourse row : plan.getUnplaced()) {
			if (!unplacedIds.add(row.getCourseId()) || plannedIds.contains(row.getCourseId())) {
				failures.add("Student " + studentId + ", " + row.getCode() + ": conflicting plan rows");
			}
		}
		List<TranscriptCourse> catalog = new CourseDao().findForTranscript(connection, studentId);
		Set<Integer> requiredIds = new HashSet<>();
		RoadmapDao roadmap = new RoadmapDao();
		for (RoadmapCourse course : roadmap.findCoursesForStudent(connection, studentId)) {
			if (!"Elective".equals(course.getRequirementType())) {
				requiredIds.add(course.getCourseId());
			}
		}
		// GE counting is GeAreaCredit's (own unit tests): Area 4 needs 2 courses, GE sequence counts only when complete
		GeAreaCredit credit = new GeRuleDao().loadCredit(connection, studentId);
		Set<Integer> takenIds = new HashSet<>(plannedIds);
		Set<Integer> reservedIds = new HashSet<>();
		for (TranscriptCourse course : catalog) {
			if (course.isPassed()) {
				takenIds.add(course.getCourseId());
			}
			if (requiredIds.contains(course.getCourseId()) && unplacedIds.contains(course.getCourseId())) {
				reservedIds.add(course.getCourseId());
			}
		}
		Map<Integer, String> risks = new BottleneckScoreDao().findNewestRisks(connection);
		for (TranscriptCourse course : catalog) {
			if (!course.isPassed() && !plannedIds.contains(course.getCourseId())) {
				continue;
			}
			if (suggestedIds.contains(course.getCourseId())) {
				if (course.getGeAreaCode() != null && excludedIds.contains(course.getCourseId())) {
					failures.add("Student " + studentId + ", area " + course.getGeAreaCode() + ": "
							+ course.getCode() + " belongs to another major");
				}
				// pick is extra when its area is met by passed, planned and unplaced roadmap courses without it
				Set<Integer> without = new HashSet<>(takenIds);
				without.addAll(reservedIds);
				without.remove(course.getCourseId());
				Map<String, Integer> counts = credit.countAreas(without);
				for (String area : coveredAreas(course)) {
					if (credit.remaining(area, counts) == 0) {
						failures.add("Student " + studentId + ", area " + area + ": "
								+ course.getCode() + " is extra, area is met without it");
					}
				}
				checkPlacementOnlyPick(studentId, course, catalog, requiredIds, groups, placements, failures);
			}
			Pattern code = Pattern.compile("\\b" + Pattern.quote(course.getCode()) + "\\b");
			for (UnplacedCourse row : plan.getUnplaced()) {
				if (code.matcher(row.getReason()).find()) {
					failures.add("Student " + studentId + ", " + row.getCode()
							+ ": reason names " + course.getCode() + ": " + row.getReason());
				}
			}
		}
		CourseCodeOrder order = new CourseCodeOrder();
		Set<Integer> allIds = new HashSet<>(takenIds);
		allIds.addAll(reservedIds);
		Map<String, Integer> allCounts = credit.countAreas(allIds);
		for (RoadmapGeStatus area : roadmap.findGeAreasForStudent(connection, studentId)) {
			String code = area.getCode();
			if (area.isFulfilled() || credit.remaining(code, allCounts) == 0) {
				continue;
			}
			// still open area must get its best option not taken yet, or name it as unplaced
			TranscriptCourse top = null;
			for (TranscriptCourse course : catalog) {
				if (!code.equals(course.getGeAreaCode()) || course.isPassed()
						|| plannedIds.contains(course.getCourseId())
						|| excludedIds.contains(course.getCourseId())) {
					continue;
				}
				int risk = riskRank(risks.get(course.getCourseId()));
				if (top == null || risk < riskRank(risks.get(top.getCourseId()))
						|| (risk == riskRank(risks.get(top.getCourseId()))
								&& order.compare(course.getCode(), top.getCode()) < 0)) {
					top = course;
				}
			}
			if (top != null && !unplacedIds.contains(top.getCourseId())) {
				failures.add("Student " + studentId + ", area " + code + ": missing " + top.getCode());
			}
		}
	}

	private void checkPlacementOnlyPick(int studentId, TranscriptCourse pick, List<TranscriptCourse> catalog,
			Set<Integer> requiredIds, List<PrerequisiteGroup> groups, Map<Integer, List<String>> placements,
			List<String> failures) {
		String area = pick.getGeAreaCode();
		if (area == null) {
			return;
		}
		for (PrerequisiteGroup group : groups) {
			if (!group.hasOption(pick.getCourseId()) || !requiredIds.contains(group.getCourseId())
					|| placements.getOrDefault(group.getGroupId(), List.of()).isEmpty()) {
				continue;
			}
			for (TranscriptCourse course : catalog) {
				if (course.getCourseId() == group.getCourseId() && coveredAreas(course).contains(area)) {
					failures.add("Student " + studentId + ": " + pick.getCode()
							+ " meets a placement-accepting group for " + course.getCode()
							+ ", which already covers area " + area);
				}
			}
		}
	}

	private Set<String> coveredAreas(TranscriptCourse course) {
		String area = course.getGeAreaCode();
		if (area == null) {
			return Set.of();
		}
		if (Set.of("5A", "5B").contains(area) && Double.parseDouble(course.getUnits()) >= 4) {
			return Set.of(area, "5C");
		}
		return Set.of(area);
	}

	private int riskRank(String risk) {
		if ("High".equals(risk)) {
			return 2;
		}
		if ("Medium".equals(risk)) {
			return 1;
		}
		return 0;
	}
}

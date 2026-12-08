package com.coursecraft.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.coursecraft.dao.BottleneckScoreDao;
import com.coursecraft.dao.CompletedDao;
import com.coursecraft.dao.CourseDao;
import com.coursecraft.dao.CourseExclusionDao;
import com.coursecraft.dao.GeRuleDao;
import com.coursecraft.dao.PlanEntryDao;
import com.coursecraft.dao.PrerequisiteDao;
import com.coursecraft.dao.SectionDao;
import com.coursecraft.dao.SessionDao;
import com.coursecraft.dao.StudentDao;
import com.coursecraft.model.Course;
import com.coursecraft.model.PlanAddResult;
import com.coursecraft.model.PlanEntry;
import com.coursecraft.model.PlanRemoveResult;
import com.coursecraft.model.PlanTerm;
import com.coursecraft.model.PlanWarning;
import com.coursecraft.model.PlannedCourse;
import com.coursecraft.model.PrerequisiteGroup;
import com.coursecraft.model.SessionInfo;
import com.coursecraft.util.Db;

// plan rules live here, servlet only reads request and writes answer
public class PlanService {

	/*
	 * Runs write path from requirements doc in one transaction.
	 * Checks run in this order: course exists, session is available, not completed, not planned yet,
	 * prerequisites met (422), unit cap (409). Only then INSERT happens.
	 * Commit only when row was added, every other answer rolls back so nothing half-done stays.
	 */
	public PlanAddResult add(int studentId, int courseId, int sessionId) throws SQLException {
		try (Connection connection = Db.getConnection()) {
			// autocommit off means nothing is saved until commit() below
			connection.setAutoCommit(false);
			try {
				PlanAddResult result = checkAndAdd(connection, studentId, courseId, sessionId);
				if (result.getStatus() == 200) {
					connection.commit();
				} else {
					connection.rollback();
				}
				return result;
			} catch (SQLException e) {
				connection.rollback();
				throw e;
			} finally {
				// pool hands this connection to next request, so put setting back
				connection.setAutoCommit(true);
			}
		}
	}

	private PlanAddResult checkAndAdd(Connection connection, int studentId, int courseId, int sessionId)
			throws SQLException {
		// lock comes first, so every read below sees rows other requests committed before us
		int catalogYear = PrerequisiteDao.yearOrNewest(new StudentDao().findCatalogYearForUpdate(connection, studentId));

		Course course = new CourseDao().find(connection, courseId);
		if (course == null) {
			return new PlanAddResult(400, "That course does not exist.");
		}

		SessionDao sessionDao = new SessionDao();
		SessionInfo session = sessionDao.find(connection, sessionId);
		if (session == null) {
			return new PlanAddResult(400, "That term does not exist.");
		}
		if (!sessionDao.isOpenForPlanning(connection, sessionId)) {
			return new PlanAddResult(409,
					session.getLabel() + " is not available for planning. Pick a current or future session.");
		}

		if (new CompletedDao().hasPassed(connection, studentId, courseId)) {
			return new PlanAddResult(409,
					course.getCode() + " is already on your completed list, so it does not need to be planned.");
		}

		// one course shows up once in plan, no matter which term it is in
		PlanEntryDao planEntryDao = new PlanEntryDao();
		Integer plannedSessionId = planEntryDao.findPlannedSessionId(connection, studentId, courseId);
		if (plannedSessionId != null) {
			SessionInfo planned = sessionDao.find(connection, plannedSessionId);
			return new PlanAddResult(409,
					course.getCode() + " is already in your plan for " + planned.getLabel() + ".");
		}

		// catalog "not open to students who completed", like ENGL 2 after ENGL 1B
		String conflict = new CourseExclusionDao().load(connection).findConflict(courseId,
				new CompletedDao().findPassedIds(connection, studentId), planEntryDao.findForStudent(connection, studentId));
		if (conflict != null) {
			return new PlanAddResult(409, conflict);
		}

		List<String> missing = new PrerequisiteCheck().findMissing(connection, studentId, courseId,
				session.getTermOrder(), catalogYear);
		if (!missing.isEmpty()) {
			String message = course.getCode() + " needs " + PrerequisiteCheck.joinMissing(missing) + " first.";

			// hint fits what can meet missing groups: course options, placement options, or both
			boolean courseOption = false;
			boolean placementOption = false;
			for (String group : missing) {
				if (!group.startsWith("placement ")) {
					courseOption = true;
				}
				if (group.contains("placement ")) {
					placementOption = true;
				}
			}
			if (courseOption) {
				message = message + " Plan missing courses in an earlier term, or add them to your completed list.";
			}
			if (placementOption) {
				message = message + " If you have an SJSU placement, add it on your Profile page.";
			}
			return new PlanAddResult(422, message);
		}

		double newTotal = planEntryDao.sumUnitsInTerm(connection, studentId, session.getTermId())
				+ course.getUnits();
		if (newTotal > UnitRules.capFor(session.getSeason())) {
			return new PlanAddResult(409, UnitRules.capMessage(course.getCode(), session.getTermLabel(),
					session.getSeason(), newTotal));
		}

		planEntryDao.add(connection, studentId, courseId, sessionId);

		// reads badge info from requirements doc after insert, still inside same transaction
		String riskLevel = new BottleneckScoreDao().findRiskLevel(connection, courseId, session.getTermId());
		Integer openSeats = new SectionDao().sumOpenSeats(connection, courseId, sessionId);

		String message = course.getCode() + " added to " + session.getLabel() + ". "
				+ UnitRules.describe(session.getTermLabel(), session.getSeason(), newTotal);
		return new PlanAddResult(200, message, session.getTermLabel(), newTotal,
				UnitRules.statusFor(session.getSeason(), newTotal), riskLevel, openSeats);
	}

	/*
	 * Removes one course from student's plan in one transaction, same lock as add.
	 * Refuses (409) when later planned course needs this one, so plan always passes add rules.
	 * Commit only when row was deleted, every other answer rolls back.
	 */
	public PlanRemoveResult remove(int studentId, int planEntryId) throws SQLException {
		try (Connection connection = Db.getConnection()) {
			// autocommit off means nothing is saved until commit() below
			connection.setAutoCommit(false);
			try {
				PlanRemoveResult result = checkAndRemove(connection, studentId, planEntryId);
				if (result.getStatus() == 200) {
					connection.commit();
				} else {
					connection.rollback();
				}
				return result;
			} catch (SQLException e) {
				connection.rollback();
				throw e;
			} finally {
				// pool hands this connection to next request, so put setting back
				connection.setAutoCommit(true);
			}
		}
	}

	private PlanRemoveResult checkAndRemove(Connection connection, int studentId, int planEntryId)
			throws SQLException {
		// lock comes first, so add and remove from same student never run at same time
		int catalogYear = PrerequisiteDao.yearOrNewest(new StudentDao().findCatalogYearForUpdate(connection, studentId));

		// findEntry only returns row when it belongs to this student
		PlanEntryDao planEntryDao = new PlanEntryDao();
		PlanEntry entry = planEntryDao.findEntry(connection, studentId, planEntryId);
		if (entry == null) {
			return new PlanRemoveResult(404, "That course is not in your plan anymore.");
		}

		Course course = new CourseDao().find(connection, entry.getCourseId());
		SessionInfo session = new SessionDao().find(connection, entry.getSessionId());

		PrerequisiteCheck check = new PrerequisiteCheck();
		List<String> dependents = check.findDependents(connection, studentId, entry.getCourseId(), catalogYear);
		// UD GE courses that count on removed course for units or GE credit, it is not their named prerequisite
		Map<String, UpperDivisionGeRule.Loss> udLosses = check.findUdLosses(connection, studentId,
				entry.getCourseId());

		// closed course (ENGL 1B after passing ENGL 2) can never be taken, so later courses cannot really count on it.
		// Refusing would trap it in plan, so it goes, and message names later courses that need a replacement.
		Set<Integer> passedIds = new CompletedDao().findPassedIds(connection, studentId);
		String conflict = new CourseExclusionDao().load(connection).findConflict(entry.getCourseId(), passedIds,
				List.of());
		if (conflict != null) {
			planEntryDao.delete(connection, studentId, planEntryId);
			String message = course.getCode() + " removed from " + session.getLabel() + ".";
			// TreeSet names each course once in course number order, prerequisite and UD GE dependents together
			Set<String> counted = new TreeSet<>(new CourseCodeOrder());
			counted.addAll(dependents);
			counted.addAll(udLosses.keySet());
			if (!counted.isEmpty()) {
				message = message + " " + String.join(", ", counted) + " counted on it, so plan a replacement"
						+ " before them.";
			}
			return new PlanRemoveResult(200, message);
		}

		if (!dependents.isEmpty() || !udLosses.isEmpty()) {
			return new PlanRemoveResult(409, removeRefusal(course.getCode(), dependents, udLosses));
		}

		planEntryDao.delete(connection, studentId, planEntryId);
		return new PlanRemoveResult(200, course.getCode() + " removed from " + session.getLabel() + ".");
	}

	/*
	   Refusal for plan remove, like "CS 160 needs CS 151. Without METR 10, METR 112 would fall below the
	   60 units of upper division standing it needs. Remove those courses first."
	   Named prerequisites say "needs", UD GE losses say what falls short, so units never read like a prerequisite.
	 */
	static String removeRefusal(String removedCode, List<String> dependents,
			Map<String, UpperDivisionGeRule.Loss> udLosses) {
		List<String> sentences = new ArrayList<>();
		// TreeSet keeps each course once in course number order, a course can be in both lists
		Set<String> affected = new TreeSet<>(new CourseCodeOrder());
		if (!dependents.isEmpty()) {
			// one course "needs", several courses "need"
			String list = String.join(", ", dependents);
			if (dependents.size() == 1) {
				sentences.add(list + " needs " + removedCode + ".");
			} else {
				sentences.add(list + " need " + removedCode + ".");
			}
			affected.addAll(dependents);
		}
		for (Map.Entry<String, UpperDivisionGeRule.Loss> loss : udLosses.entrySet()) {
			sentences.add("Without " + removedCode + ", " + loss.getKey() + " " + loss.getValue().describe() + ".");
			affected.add(loss.getKey());
		}
		if (affected.size() == 1) {
			sentences.add("Remove " + affected.iterator().next() + " first.");
		} else {
			sentences.add("Remove those courses first.");
		}
		return String.join(" ", sentences);
	}

	/*
	 * Builds plan card data: student's terms in time order, each with courses, unit total and warnings.
	 * Method only reads, so it needs no transaction.
	 */
	public List<PlanTerm> summarize(int studentId) throws SQLException {
		try (Connection connection = Db.getConnection()) {
			int catalogYear = PrerequisiteDao.yearOrNewest(new StudentDao().findCatalogYear(connection, studentId));
			List<PlannedCourse> courses = new PlanEntryDao().findForStudent(connection, studentId);
			new PrerequisiteCheck().markPetitionDependents(connection, studentId, catalogYear, courses);

			List<PlanTerm> terms = new ArrayList<>();
			PlanTerm current = null;
			for (PlannedCourse course : courses) {
				// rows come sorted by term, so new term starts when term_id changes
				if (current == null || current.getTermId() != course.getTermId()) {
					current = new PlanTerm(course.getTermId(), course.getTermLabel(), course.getSeason(),
							course.getTermOrder());
					terms.add(current);
				}
				current.addCourse(course);
			}

			// saved course a later Completed tick closed (ENGL 1B after passing ENGL 2) gets a warning in its term
			CourseExclusions exclusions = new CourseExclusionDao().load(connection);
			Set<Integer> passedIds = new CompletedDao().findPassedIds(connection, studentId);
			Set<Integer> passedEntryIds = new PlanEntryDao().findUpcomingPassedIds(connection, studentId);

			// saved course whose prerequisites or UD GE rule no longer hold, like CMPE 195A after removing
			// student's only Area 3B course, gets same check plan add runs
			PrerequisiteDao prerequisiteDao = new PrerequisiteDao();
			List<PrerequisiteGroup> groups = prerequisiteDao.findOpenGroups(connection, studentId, catalogYear);
			Map<Integer, List<String>> placements = prerequisiteDao.findPlacementOptions(connection);
			UpperDivisionGeRule udRule = new GeRuleDao().load(connection, studentId);

			// star belongs on graduation term from Profile, not just last planned term
			Integer gradTermId = new StudentDao().findProfile(connection, studentId).getGradTermId();
			for (PlanTerm term : terms) {
				addWarnings(studentId, term, courses);
				addCompletedWarning(studentId, term, passedEntryIds);
				addClosedWarning(studentId, term, exclusions, passedIds);
				// closed saved row (ENGL 1B after passing ENGL 2) gives later courses no credit, so they show as missing
				addMissingWarning(studentId, term, exclusions.withoutClosed(courses, passedIds, 0), groups, placements,
						udRule, exclusions, passedIds);
				if (gradTermId != null && gradTermId == term.getTermId()) {
					term.markGradTerm();
				}
			}
			return terms;
		}
	}

	/*
	   Warns about saved courses in term that student already passed, like COMM 20 saved for Winter 2027 and then
	   marked by a transcript upload. passedEntryIds has only upcoming sessions. Rows stay until student removes them.
	 */
	private void addCompletedWarning(int studentId, PlanTerm term, Set<Integer> passedEntryIds) {
		List<String> sentences = new ArrayList<>();
		for (PlannedCourse course : term.getCourses()) {
			if (passedEntryIds.contains(course.getPlanEntryId())) {
				sentences.add(course.getCode() + " is already on your completed list. Remove " + course.getCode()
						+ " from your plan.");
			}
		}
		if (!sentences.isEmpty()) {
			// kind "closed" gives same look as "Not open to you"
			term.addWarning(new PlanWarning(studentId + "-" + term.getTermId() + "-completed", "closed",
					"Already completed", String.join(" ", sentences)));
		}
	}

	/*
	   Warns about saved courses in term that a passed course closes, like ENGL 1B after ENGL 2 was marked Completed.
	   Plan add refuses these, but a course saved earlier stays until student removes it.
	 */
	private void addClosedWarning(int studentId, PlanTerm term, CourseExclusions exclusions, Set<Integer> passedIds) {
		List<String> sentences = new ArrayList<>();
		for (PlannedCourse course : term.getCourses()) {
			// addCompletedWarning already covers passed courses
			if (passedIds.contains(course.getCourseId())) {
				continue;
			}
			// planned list left empty, add rules keep two closing courses out of one plan
			String conflict = exclusions.findConflict(course.getCourseId(), passedIds, List.of());
			if (conflict != null) {
				sentences.add(conflict + " Remove " + course.getCode() + " from your plan.");
			}
		}
		if (!sentences.isEmpty()) {
			term.addWarning(new PlanWarning(studentId + "-" + term.getTermId() + "-closed", "closed",
					"Not open to you", String.join(" ", sentences)));
		}
	}

	/*
	   Warns about saved courses in term that no longer meet plan add rules: open prerequisite group or UD GE rule
	   (core GE, 60 units), counting passed courses and courses planned in earlier terms.
	   Happens when student removes a closed course others counted on, or unticks a Completed course.
	   Closed course itself is skipped, addClosedWarning already names it.
	 */
	private void addMissingWarning(int studentId, PlanTerm term, List<PlannedCourse> allCourses,
			List<PrerequisiteGroup> groups, Map<Integer, List<String>> placements, UpperDivisionGeRule udRule,
			CourseExclusions exclusions, Set<Integer> passedIds) {
		PrerequisiteCheck check = new PrerequisiteCheck();
		List<String> sentences = new ArrayList<>();
		for (PlannedCourse course : term.getCourses()) {
			// passed course (Completed ticked while still in plan) needs nothing more, closed one has its own warning
			if (passedIds.contains(course.getCourseId())
					|| exclusions.findConflict(course.getCourseId(), passedIds, List.of()) != null) {
				continue;
			}
			List<String> missing = check.findMissing(course.getCourseId(), course.getTermOrder(), groups, allCourses,
					placements);
			missing.addAll(udRule.findMissing(course.getCourseId(), course.getTermOrder(), allCourses, 0));
			if (!missing.isEmpty()) {
				sentences.add(course.getCode() + " needs " + PrerequisiteCheck.joinMissing(missing) + " first.");
			}
		}
		if (!sentences.isEmpty()) {
			term.addWarning(new PlanWarning(studentId + "-" + term.getTermId() + "-missing", "closed",
					"Missing prerequisites", String.join(" ", sentences)
							+ " Plan what they need in an earlier term, or move these courses later."));
		}
	}

	public static String unitWarningKey(int studentId, int termId, String status) {
		return studentId + "-" + termId + "-" + status;
	}

	/*
	 * Adds unit warning (petition or part-time) and petition dependency warning to one term.
	 * Key has student, term and status, so minimized warning opens again when its meaning changes.
	 */
	private void addWarnings(int studentId, PlanTerm term, List<PlannedCourse> allCourses) {
		String status = term.getStatus();
		String title = UnitRules.warningTitle(status);
		if (title != null) {
			// counts later courses anywhere in plan that need this term's petition
			int dependentCount = 0;
			for (PlannedCourse course : allCourses) {
				String needs = course.getPetitionTermLabel();
				if (needs != null && needs.contains(term.getLabel())) {
					dependentCount = dependentCount + 1;
				}
			}
			String kind = "part-time";
			if ("petition".equals(status)) {
				kind = "petition";
			}
			term.addWarning(new PlanWarning(unitWarningKey(studentId, term.getTermId(), status), kind, title,
					UnitRules.warningText(status, term.getUnits(), dependentCount)));
		}

		// collects this term's courses that depend on earlier petition term
		List<String> dependentCodes = new ArrayList<>();
		String petitionTerms = null;
		for (PlannedCourse course : term.getCourses()) {
			if (course.getPetitionTermLabel() != null) {
				dependentCodes.add(course.getCode());
				petitionTerms = course.getPetitionTermLabel();
			}
		}
		if (!dependentCodes.isEmpty()) {
			String text = String.join(", ", dependentCodes) + " need courses from your " + petitionTerms
					+ " plan, which needs a petition. If the petition is denied, you may have to move them to a later term.";
			term.addWarning(new PlanWarning(studentId + "-" + term.getTermId() + "-depends", "depends",
					"Depends on petition", text));
		}
	}
}

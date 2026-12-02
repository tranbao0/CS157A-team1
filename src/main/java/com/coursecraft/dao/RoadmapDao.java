package com.coursecraft.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.coursecraft.model.GeSequence;
import com.coursecraft.model.Major;
import com.coursecraft.model.Roadmap;
import com.coursecraft.model.RoadmapCourse;
import com.coursecraft.model.RoadmapGeStatus;
import com.coursecraft.service.GeAreaCredit;

// SQL for roadmaps, majors, requires_course, requires_ge_area, and elective tables lives here
public class RoadmapDao {

	// Completeness condition expects roadmaps alias r.
	public static final String COMPLETE_ROADMAP =
			"EXISTS (SELECT 1 FROM requires_course c WHERE c.roadmap_id = r.roadmap_id) "
			+ "AND EXISTS (SELECT 1 FROM requires_ge_area g WHERE g.roadmap_id = r.roadmap_id)";

	public static class ElectiveGroupRow {
		public final int groupId;
		public final String name;
		public final Double minUnits;
		public final Integer minCourses;

		public ElectiveGroupRow(int groupId, String name, Double minUnits, Integer minCourses) {
			this.groupId = groupId;
			this.name = name;
			this.minUnits = minUnits;
			this.minCourses = minCourses;
		}
	}

	public static class ElectiveSlotRow {
		public final int slotId;
		public final int groupId;
		public final String groupName;
		public final int suggestedTerm;
		public final double units;

		public ElectiveSlotRow(int slotId, int groupId, String groupName, int suggestedTerm, double units) {
			this.slotId = slotId;
			this.groupId = groupId;
			this.groupName = groupName;
			this.suggestedTerm = suggestedTerm;
			this.units = units;
		}
	}

	public static class GroupTakenCourse {
		public final int groupId;
		public final RoadmapCourse course;

		public GroupTakenCourse(int groupId, RoadmapCourse course) {
			this.groupId = groupId;
			this.course = course;
		}
	}

	// Lists complete roadmaps and student's saved roadmap, majors A to Z and newest catalog year first.
	public List<Roadmap> findForProfile(Connection connection, Integer savedRoadmapId) throws SQLException {
		String sql = "SELECT r.roadmap_id, m.name AS major_name, r.catalog_year "
				+ "FROM roadmaps r JOIN majors m ON m.major_id = r.major_id "
				+ "WHERE (" + COMPLETE_ROADMAP + ") OR r.roadmap_id = ? "
				+ "ORDER BY m.name, r.catalog_year DESC";

		List<Roadmap> roadmaps = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setObject(1, savedRoadmapId, Types.INTEGER);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					roadmaps.add(new Roadmap(rs.getInt("roadmap_id"), rs.getString("major_name"),
							rs.getInt("catalog_year")));
				}
			}
		}
		return roadmaps;
	}

	public boolean isComplete(Connection connection, int roadmapId) throws SQLException {
		String sql = "SELECT 1 FROM roadmaps r WHERE r.roadmap_id = ? AND (" + COMPLETE_ROADMAP + ")";
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, roadmapId);
			try (ResultSet rs = statement.executeQuery()) {
				return rs.next();
			}
		}
	}

	// majors transcript upload can match, those with at least one complete roadmap (same rule as Profile list)
	public List<Major> findMajorsWithCompleteRoadmap(Connection connection) throws SQLException {
		String sql = "SELECT DISTINCT m.major_id, m.name FROM majors m JOIN roadmaps r ON r.major_id = m.major_id "
				+ "WHERE " + COMPLETE_ROADMAP;

		List<Major> majors = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql);
				ResultSet rs = statement.executeQuery()) {
			while (rs.next()) {
				majors.add(new Major(rs.getInt("major_id"), rs.getString("name")));
			}
		}
		return majors;
	}

	/*
	 * Complete roadmap of one major for a catalog year, null when major has none.
	 * Picks that year when it is complete, else newest complete year before it, else closest complete year after it.
	 * catalogYear null (student had no major yet) picks newest complete year.
	 * First ORDER BY part puts years at or before catalogYear first, second sorts them newest first
	 * and later years oldest first.
	 */
	public Integer findForMajor(Connection connection, int majorId, Integer catalogYear) throws SQLException {
		String sql = "SELECT r.roadmap_id FROM roadmaps r WHERE r.major_id = ? AND (" + COMPLETE_ROADMAP + ") "
				+ "ORDER BY r.catalog_year <= ? DESC, "
				+ "         CASE WHEN r.catalog_year <= ? THEN -r.catalog_year ELSE r.catalog_year END "
				+ "LIMIT 1";

		int year = Integer.MAX_VALUE;
		if (catalogYear != null) {
			year = catalogYear;
		}
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, majorId);
			statement.setInt(2, year);
			statement.setInt(3, year);

			try (ResultSet rs = statement.executeQuery()) {
				if (!rs.next()) {
					return null;
				}
				return rs.getInt("roadmap_id");
			}
		}
	}

	// student's active roadmap (major name + catalog year), null until student picks one on Profile
	public Roadmap findForStudent(Connection connection, int studentId) throws SQLException {
		String sql = "SELECT r.roadmap_id, m.name AS major_name, r.catalog_year "
				+ "FROM students s "
				+ "JOIN roadmaps r ON r.roadmap_id = s.roadmap_id "
				+ "JOIN majors m ON m.major_id = r.major_id "
				+ "WHERE s.student_id = ?";

		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, studentId);

			try (ResultSet rs = statement.executeQuery()) {
				if (!rs.next()) {
					return null;
				}
				return new Roadmap(rs.getInt("roadmap_id"), rs.getString("major_name"),
						rs.getInt("catalog_year"));
			}
		}
	}

	// required courses for student's roadmap in suggested term order, with passed flag and earliest planned term
	public List<RoadmapCourse> findCoursesForStudent(Connection connection, int studentId) throws SQLException {
		String sql = "SELECT c.course_id, c.subject, c.course_number, c.title, c.units, "
				+ "       rc.suggested_term_position, rc.requirement_type, "
				+ "       EXISTS (SELECT 1 FROM completed cp "
				+ "               WHERE cp.student_id = s.student_id AND cp.course_id = c.course_id "
				+ "                 AND cp.taken_and_passed = 1) AS passed, "
				+ "       (SELECT CONCAT(t.season, ' ', t.year) "
				+ "        FROM plan_entries pe "
				+ "        JOIN sessions se ON se.session_id = pe.session_id "
				+ "        JOIN terms t ON t.term_id = se.term_id "
				+ "        WHERE pe.student_id = s.student_id AND pe.course_id = c.course_id "
				+ "        ORDER BY t.year, FIELD(t.season, 'Winter', 'Spring', 'Summer', 'Fall') "
				+ "        LIMIT 1) AS planned_term "
				+ "FROM students s "
				+ "JOIN requires_course rc ON rc.roadmap_id = s.roadmap_id "
				+ "JOIN courses c ON c.course_id = rc.course_id "
				+ "WHERE s.student_id = ? "
				+ "ORDER BY rc.suggested_term_position, FIELD(rc.requirement_type, 'Major', 'Support', 'Elective'), "
				+ "         c.subject, CAST(c.course_number AS UNSIGNED), c.course_number";

		List<RoadmapCourse> courses = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, studentId);

			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					courses.add(new RoadmapCourse(
							rs.getInt("course_id"),
							rs.getString("subject"),
							rs.getString("course_number"),
							rs.getString("title"),
							rs.getString("units"),
							rs.getInt("suggested_term_position"),
							rs.getString("requirement_type"),
							rs.getBoolean("passed"),
							rs.getString("planned_term")));
				}
			}
		}
		return courses;
	}

	// elective group rules for student's roadmap
	public List<ElectiveGroupRow> findElectiveGroupsForStudent(Connection connection, int studentId)
			throws SQLException {
		String sql = "SELECT eg.group_id, eg.name, eg.min_units, eg.min_courses "
				+ "FROM students s "
				+ "JOIN elective_groups eg ON eg.roadmap_id = s.roadmap_id "
				+ "WHERE s.student_id = ? "
				+ "ORDER BY eg.group_id";

		List<ElectiveGroupRow> groups = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, studentId);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					double u = rs.getDouble("min_units");
					Double minUnits = u;
					if (rs.wasNull()) {
						minUnits = null;
					}
					int c = rs.getInt("min_courses");
					Integer minCourses = c;
					if (rs.wasNull()) {
						minCourses = null;
					}
					groups.add(new ElectiveGroupRow(
							rs.getInt("group_id"), rs.getString("name"), minUnits, minCourses));
				}
			}
		}
		return groups;
	}

	// elective placeholder slots in suggested term order
	public List<ElectiveSlotRow> findElectiveSlotsForStudent(Connection connection, int studentId)
			throws SQLException {
		String sql = "SELECT es.slot_id, es.group_id, eg.name AS group_name, "
				+ "       es.suggested_term_position, es.units "
				+ "FROM students s "
				+ "JOIN elective_groups eg ON eg.roadmap_id = s.roadmap_id "
				+ "JOIN elective_slots es ON es.group_id = eg.group_id "
				+ "WHERE s.student_id = ? "
				+ "ORDER BY es.suggested_term_position, es.slot_id";

		List<ElectiveSlotRow> slots = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, studentId);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					slots.add(new ElectiveSlotRow(
							rs.getInt("slot_id"),
							rs.getInt("group_id"),
							rs.getString("group_name"),
							rs.getInt("suggested_term_position"),
							rs.getDouble("units")));
				}
			}
		}
		return slots;
	}

	// passed or planned courses per elective group: taken courses first, then planned by earliest term
	public List<GroupTakenCourse> findTakenElectivesForStudent(Connection connection, int studentId)
			throws SQLException {
		String sql = "SELECT eg.group_id, c.course_id, c.subject, c.course_number, c.title, c.units, "
				+ "       EXISTS (SELECT 1 FROM completed cp "
				+ "               WHERE cp.student_id = s.student_id AND cp.course_id = c.course_id "
				+ "                 AND cp.taken_and_passed = 1) AS passed, "
				+ "       (SELECT CONCAT(t.season, ' ', t.year) "
				+ "        FROM plan_entries pe "
				+ "        JOIN sessions se ON se.session_id = pe.session_id "
				+ "        JOIN terms t ON t.term_id = se.term_id "
				+ "        WHERE pe.student_id = s.student_id AND pe.course_id = c.course_id "
				+ "        ORDER BY t.year, FIELD(t.season, 'Winter', 'Spring', 'Summer', 'Fall') "
				+ "        LIMIT 1) AS planned_term, "
				+ "       CASE WHEN EXISTS (SELECT 1 FROM completed cp "
				+ "                         WHERE cp.student_id = s.student_id AND cp.course_id = c.course_id "
				+ "                           AND cp.taken_and_passed = 1) "
				+ "            THEN 0 "
				+ "            ELSE COALESCE((SELECT t.year * 10 + FIELD(t.season, 'Winter', 'Spring', 'Summer', 'Fall') "
				+ "                           FROM plan_entries pe "
				+ "                           JOIN sessions se ON se.session_id = pe.session_id "
				+ "                           JOIN terms t ON t.term_id = se.term_id "
				+ "                           WHERE pe.student_id = s.student_id AND pe.course_id = c.course_id "
				+ "                           ORDER BY t.year, FIELD(t.season, 'Winter', 'Spring', 'Summer', 'Fall') "
				+ "                           LIMIT 1), 999999) END AS term_order "
				+ "FROM students s "
				+ "JOIN elective_groups eg ON eg.roadmap_id = s.roadmap_id "
				+ "JOIN elective_group_courses egc ON egc.group_id = eg.group_id "
				+ "JOIN courses c ON c.course_id = egc.course_id "
				+ "WHERE s.student_id = ? "
				+ "  AND (EXISTS (SELECT 1 FROM completed cp "
				+ "               WHERE cp.student_id = s.student_id AND cp.course_id = c.course_id "
				+ "                 AND cp.taken_and_passed = 1) "
				+ "    OR EXISTS (SELECT 1 FROM plan_entries pe "
				+ "               WHERE pe.student_id = s.student_id AND pe.course_id = c.course_id)) "
				+ "ORDER BY eg.group_id, passed DESC, term_order, "
				+ "         c.subject, CAST(c.course_number AS UNSIGNED), c.course_number, c.course_id";

		List<GroupTakenCourse> list = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, studentId);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					RoadmapCourse rc = new RoadmapCourse(
							rs.getInt("course_id"),
							rs.getString("subject"),
							rs.getString("course_number"),
							rs.getString("title"),
							rs.getString("units"),
							0,
							"Elective",
							rs.getBoolean("passed"),
							rs.getString("planned_term"));
					list.add(new GroupTakenCourse(rs.getInt("group_id"), rc));
				}
			}
		}
		return list;
	}

	/*
	 * Required GE areas for student's roadmap and how each is met, counted by GeAreaCredit like UD GE rule and plan
	 * generation. In order: enough passed courses of area (Area 4 needs 2), placement (W-I -> 1A, M-I -> 2),
	 * 4-unit 5A or 5B lab course for 5C, then completed GE sequence of student's major (CMPE/ENGR 195A/B for UD3, UD4).
	 */
	public List<RoadmapGeStatus> findGeAreasForStudent(Connection connection, int studentId) throws SQLException {
		String areasSql = "SELECT ga.code, ga.name, ga.courses_needed, "
				+ "       EXISTS (SELECT 1 FROM courses c WHERE c.ge_area_code = ga.code) AS has_courses "
				+ "FROM students s "
				+ "JOIN requires_ge_area rga ON rga.roadmap_id = s.roadmap_id "
				+ "JOIN ge_areas ga ON ga.code = rga.ge_area_code "
				+ "WHERE s.student_id = ? "
				+ "ORDER BY ga.code";
		// passed course ID -> code, in course code order so "Met by" names lowest code first
		String passedSql = "SELECT c.course_id, CONCAT(c.subject, ' ', c.course_number) AS code "
				+ "FROM completed cp JOIN courses c ON c.course_id = cp.course_id "
				+ "WHERE cp.student_id = ? AND cp.taken_and_passed = 1 "
				+ "ORDER BY c.subject, CAST(c.course_number AS UNSIGNED), c.course_number";
		Map<Integer, String> passed = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement(passedSql)) {
			statement.setInt(1, studentId);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					passed.put(rs.getInt("course_id"), rs.getString("code"));
				}
			}
		}
		GeAreaCredit credit = new GeRuleDao().loadCredit(connection, studentId);
		Map<String, String> placements = new PlacementDao().findGeAreasMet(connection, studentId);

		List<RoadmapGeStatus> areas = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(areasSql)) {
			statement.setInt(1, studentId);

			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					String code = rs.getString("code");
					int needed = rs.getInt("courses_needed");
					List<String> direct = new ArrayList<>();
					String lab = null;
					for (Map.Entry<Integer, String> course : passed.entrySet()) {
						if (code.equals(credit.areaOf(course.getKey()))) {
							direct.add(course.getValue());
						}
						if (lab == null && code.equals("5C") && credit.isLabCourse(course.getKey())) {
							lab = course.getValue() + " (Lab)";
						}
					}

					String fulfilledBy = null;
					List<String> partial = List.of();
					GeSequence sequence = credit.findCompletedSequence(code, passed.keySet());
					if (direct.size() >= needed) {
						fulfilledBy = String.join(", ", direct.subList(0, needed));
					} else if (placements.containsKey(code)) {
						fulfilledBy = "Placement (" + placements.get(code) + ")";
					} else if (lab != null) {
						fulfilledBy = lab;
					} else if (sequence != null) {
						fulfilledBy = sequence.getName();
					} else {
						partial = direct;
					}
					areas.add(new RoadmapGeStatus(code, rs.getString("name"), fulfilledBy,
							rs.getBoolean("has_courses"), needed, partial));
				}
			}
		}
		return areas;
	}
}
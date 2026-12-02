package com.coursecraft.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.coursecraft.model.CourseLink;
import com.coursecraft.model.CoursePrerequisiteGroup;
import com.coursecraft.model.PrerequisiteGroup;

// SQL for prerequisite_groups, counts_towards and group_accepts_category tables lives here
public class PrerequisiteDao {

	// student with no roadmap yet and visitor (null) get newest catalog year, since MAX in prerequisite SQL then picks newest
	public static int yearOrNewest(Integer catalogYear) {
		if (catalogYear == null) {
			return Integer.MAX_VALUE;
		}
		return catalogYear;
	}

	// checks if passed courses cover every use of placement on student's roadmap
	public boolean isPlacementCovered(Connection connection, int studentId) throws SQLException {
		// read student's roadmap and catalog year
		String roadmapSql = "SELECT r.roadmap_id, r.catalog_year "
				+ "FROM students s JOIN roadmaps r ON r.roadmap_id = s.roadmap_id "
				+ "WHERE s.student_id = ?";
		int roadmapId;
		int catalogYear;
		try (PreparedStatement statement = connection.prepareStatement(roadmapSql)) {
			statement.setInt(1, studentId);
			try (ResultSet rs = statement.executeQuery()) {
				if (!rs.next()) {
					return false;
				}
				roadmapId = rs.getInt("roadmap_id");
				catalogYear = rs.getInt("catalog_year");
			}
		}

		// both GE areas that accept placement need passed courses
		String geSql = "SELECT COUNT(DISTINCT c.ge_area_code) AS area_count "
				+ "FROM completed cm JOIN courses c ON c.course_id = cm.course_id "
				+ "WHERE cm.student_id = ? AND cm.taken_and_passed = 1 "
				+ "AND c.ge_area_code IN ('1A', '2')";
		try (PreparedStatement statement = connection.prepareStatement(geSql)) {
			statement.setInt(1, studentId);
			try (ResultSet rs = statement.executeQuery()) {
				rs.next();
				if (rs.getInt("area_count") != 2) {
					return false;
				}
			}
		}

		// start with required and elective courses student has not passed
		String coursesSql = "SELECT rc.course_id FROM requires_course rc WHERE rc.roadmap_id = ? "
				+ "AND NOT EXISTS (SELECT 1 FROM completed cm WHERE cm.student_id = ? "
				+ "AND cm.taken_and_passed = 1 AND cm.course_id = rc.course_id) "
				+ "UNION "
				+ "SELECT ec.course_id FROM elective_groups eg "
				+ "JOIN elective_group_courses ec ON ec.group_id = eg.group_id WHERE eg.roadmap_id = ? "
				+ "AND NOT EXISTS (SELECT 1 FROM completed cm WHERE cm.student_id = ? "
				+ "AND cm.taken_and_passed = 1 AND cm.course_id = ec.course_id)";
		List<Integer> coursesToVisit = new ArrayList<>();
		Set<Integer> visited = new HashSet<>();
		try (PreparedStatement statement = connection.prepareStatement(coursesSql)) {
			statement.setInt(1, roadmapId);
			statement.setInt(2, studentId);
			statement.setInt(3, roadmapId);
			statement.setInt(4, studentId);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					int courseId = rs.getInt("course_id");
					coursesToVisit.add(courseId);
					visited.add(courseId);
				}
			}
		}
		if (coursesToVisit.isEmpty()) {
			return true;
		}

		// read unmet groups for unpassed courses, keep groups with no course option
		String groupsSql = "SELECT pg.course_id, ct.course_id AS option_id, "
				+ "EXISTS (SELECT 1 FROM group_accepts_category ga WHERE ga.group_id = pg.group_id) AS accepts_placement "
				+ "FROM prerequisite_groups pg "
				+ "LEFT JOIN counts_towards ct ON ct.group_id = pg.group_id "
				+ "WHERE pg.catalog_year = (SELECT MAX(pg2.catalog_year) FROM prerequisite_groups pg2 "
				+ "                         WHERE pg2.course_id = pg.course_id AND pg2.catalog_year <= ?) "
				+ "AND NOT EXISTS (SELECT 1 FROM completed cm WHERE cm.student_id = ? "
				+ "AND cm.taken_and_passed = 1 AND cm.course_id = pg.course_id) "
				+ "AND NOT EXISTS (SELECT 1 FROM counts_towards met JOIN completed cm ON cm.course_id = met.course_id "
				+ "WHERE met.group_id = pg.group_id AND cm.student_id = ? AND cm.taken_and_passed = 1)";
		Set<Integer> placementGated = new HashSet<>();
		Map<Integer, List<Integer>> prerequisiteOptions = new HashMap<>();
		try (PreparedStatement statement = connection.prepareStatement(groupsSql)) {
			statement.setInt(1, catalogYear);
			statement.setInt(2, studentId);
			statement.setInt(3, studentId);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					int courseId = rs.getInt("course_id");
					if (rs.getBoolean("accepts_placement")) {
						placementGated.add(courseId);
					} else {
						int optionId = rs.getInt("option_id");
						if (!rs.wasNull()) {
							if (!prerequisiteOptions.containsKey(courseId)) {
								prerequisiteOptions.put(courseId, new ArrayList<>());
							}
							prerequisiteOptions.get(courseId).add(optionId);
						}
					}
				}
			}
		}
		// follow each course once, stop when an unmet group accepts placement
		int i = 0;
		while (i < coursesToVisit.size()) {
			int courseId = coursesToVisit.get(i);
			i++;
			if (placementGated.contains(courseId)) {
				return false;
			}
			List<Integer> options = prerequisiteOptions.get(courseId);
			if (options != null) {
				for (int optionId : options) {
					if (!visited.contains(optionId)) {
						visited.add(optionId);
						coursesToVisit.add(optionId);
					}
				}
			}
		}
		return true;
	}

	// lists every open group of every course, plan card and plan remove walk through these
	public List<PrerequisiteGroup> findOpenGroups(Connection connection, int studentId, int catalogYear)
			throws SQLException {
		return readOpenGroups(connection, studentId, catalogYear, null);
	}

	// lists open groups of one course only, plan add checks these before INSERT
	public List<PrerequisiteGroup> findOpenGroupsForCourse(Connection connection, int studentId, int courseId,
			int catalogYear) throws SQLException {
		return readOpenGroups(connection, studentId, catalogYear, courseId);
	}

	/*
	 * Runs open group query for both methods above, one row per group option.
	 * Open means no completed course (taken_and_passed = 1) and no placement of student meets group yet.
	 * PrerequisiteCheck then compares student's planned courses and their terms with these groups.
	 * Groups come from newest catalog year that is not after student's catalog year.
	 * LEFT JOIN keeps placement-only group too, its option columns come back NULL.
	 */
	private List<PrerequisiteGroup> readOpenGroups(Connection connection, int studentId, int catalogYear,
			Integer courseId) throws SQLException {
		String sql = "SELECT pg.group_id, pg.course_id, ct.course_id AS option_id, "
				+ "       CONCAT(c.subject, ' ', c.course_number) AS option_code "
				+ "FROM prerequisite_groups pg "
				+ "LEFT JOIN counts_towards ct ON ct.group_id = pg.group_id "
				+ "LEFT JOIN courses c ON c.course_id = ct.course_id "
				+ "WHERE pg.catalog_year = (SELECT MAX(pg2.catalog_year) FROM prerequisite_groups pg2 "
				+ "                         WHERE pg2.course_id = pg.course_id AND pg2.catalog_year <= ?) "
				+ "  AND NOT EXISTS (SELECT 1 FROM counts_towards met "
				+ "                  JOIN completed cm ON cm.course_id = met.course_id "
				+ "                  WHERE met.group_id = pg.group_id AND cm.student_id = ? "
				+ "                    AND cm.taken_and_passed = 1) "
				+ "  AND NOT EXISTS (SELECT 1 FROM group_accepts_category ga "
				+ "                  JOIN student_placements sp ON sp.category_code = ga.category_code "
				+ "                  JOIN students st ON st.student_id = sp.student_id "
				+ "                  WHERE ga.group_id = pg.group_id AND sp.student_id = ? "
				+ "                    AND (ga.min_ppa_score IS NULL OR st.ppa_score >= ga.min_ppa_score)) ";
		if (courseId != null) {
			sql = sql + "  AND pg.course_id = ? ";
		}
		sql = sql + "ORDER BY pg.group_id, c.subject, CAST(c.course_number AS UNSIGNED), c.course_number";

		List<PrerequisiteGroup> groups = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, catalogYear);
			statement.setInt(2, studentId);
			statement.setInt(3, studentId);
			if (courseId != null) {
				statement.setInt(4, courseId);
			}

			try (ResultSet rs = statement.executeQuery()) {
				PrerequisiteGroup current = null;
				while (rs.next()) {
					// rows come sorted by group, so new group starts when group_id changes
					int groupId = rs.getInt("group_id");
					if (current == null || current.getGroupId() != groupId) {
						current = new PrerequisiteGroup(groupId, rs.getInt("course_id"));
						groups.add(current);
					}
					int optionId = rs.getInt("option_id");
					// getInt gives 0 for SQL NULL, wasNull tells placement-only group apart from real option
					if (!rs.wasNull()) {
						current.addOption(optionId, rs.getString("option_code"));
					}
				}
			}
		}
		return groups;
	}

	// Reads placement labels once for a batch of prerequisite results.
	public Map<Integer, List<String>> findPlacementOptions(Connection connection) throws SQLException {
		Map<Integer, List<String>> options = new HashMap<>();
		String sql = "SELECT group_id, category_code, min_ppa_score FROM group_accepts_category ORDER BY group_id, category_code";
		try (PreparedStatement statement = connection.prepareStatement(sql);
				ResultSet rs = statement.executeQuery()) {
			while (rs.next()) {
				int groupId = rs.getInt("group_id");
				String option = rs.getString("category_code");
				int score = rs.getInt("min_ppa_score");
				if (!rs.wasNull()) {
					option = option + " (PPA " + score + "+)";
				}
				if (!options.containsKey(groupId)) {
					options.put(groupId, new ArrayList<>());
				}
				options.get(groupId).add(option);
			}
		}
		return options;
	}

	// lists placement options of one group like "M-I (PPA 70+)" or "W-II", plan add message shows them
	public List<String> findPlacementOptions(Connection connection, int groupId) throws SQLException {
		String sql = "SELECT category_code, min_ppa_score FROM group_accepts_category "
				+ "WHERE group_id = ? ORDER BY category_code";

		List<String> options = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, groupId);

			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					String option = rs.getString("category_code");
					int minScore = rs.getInt("min_ppa_score");
					// NULL score means any PPA score works, so nothing gets added
					if (!rs.wasNull()) {
						option = option + " (PPA " + minScore + "+)";
					}
					options.add(option);
				}
			}
		}
		return options;
	}

	/*
	 * Prerequisite groups of one course for the course page, with each group's course and placement options.
	 * Uses newest year at or before catalogYear. Left joins keep groups that have only placement options.
	 */
	public List<CoursePrerequisiteGroup> findGroupsForCoursePage(Connection connection, int courseId, int catalogYear)
			throws SQLException {
		String sql = "SELECT pg.group_id, c.course_id, c.subject, c.course_number "
				+ "FROM prerequisite_groups pg "
				+ "LEFT JOIN counts_towards ct ON ct.group_id = pg.group_id "
				+ "LEFT JOIN courses c ON c.course_id = ct.course_id "
				+ "WHERE pg.course_id = ? "
				+ "AND pg.catalog_year = (SELECT MAX(pg2.catalog_year) FROM prerequisite_groups pg2 "
				+ "                       WHERE pg2.course_id = pg.course_id AND pg2.catalog_year <= ?) "
				+ "ORDER BY pg.group_id, c.subject, CAST(c.course_number AS UNSIGNED), c.course_number";

		// group ID -> its course options, in the order the query gives them
		Map<Integer, List<CourseLink>> byGroup = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, courseId);
			statement.setInt(2, catalogYear);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					List<CourseLink> courses = byGroup.computeIfAbsent(rs.getInt("group_id"), id -> new ArrayList<>());
					int optionId = rs.getInt("course_id");
					// NULL course means the group has only placement options
					if (!rs.wasNull()) {
						courses.add(new CourseLink(optionId, rs.getString("subject"), rs.getString("course_number")));
					}
				}
			}
		}

		List<CoursePrerequisiteGroup> groups = new ArrayList<>();
		for (Map.Entry<Integer, List<CourseLink>> group : byGroup.entrySet()) {
			groups.add(new CoursePrerequisiteGroup(group.getValue(), findPlacementOptions(connection, group.getKey())));
		}
		return groups;
	}

	// courses that list this course as a prerequisite option, using each one's newest year at or before catalogYear
	public List<CourseLink> findDependents(Connection connection, int courseId, int catalogYear) throws SQLException {
		String sql = "SELECT DISTINCT c.course_id, c.subject, c.course_number "
				+ "FROM counts_towards ct "
				+ "JOIN prerequisite_groups pg ON pg.group_id = ct.group_id "
				+ "JOIN courses c ON c.course_id = pg.course_id "
				+ "WHERE ct.course_id = ? "
				+ "AND pg.catalog_year = (SELECT MAX(pg2.catalog_year) FROM prerequisite_groups pg2 "
				+ "                       WHERE pg2.course_id = pg.course_id AND pg2.catalog_year <= ?) "
				+ "ORDER BY c.subject, CAST(c.course_number AS UNSIGNED), c.course_number";

		List<CourseLink> dependents = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, courseId);
			statement.setInt(2, catalogYear);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					dependents.add(new CourseLink(rs.getInt("course_id"), rs.getString("subject"),
							rs.getString("course_number")));
				}
			}
		}
		return dependents;
	}
}

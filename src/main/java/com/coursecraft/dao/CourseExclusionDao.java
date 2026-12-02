package com.coursecraft.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.coursecraft.model.CourseLink;
import com.coursecraft.service.CourseExclusions;

// SQL for course_exclusions table lives here
public class CourseExclusionDao {

	// every exclusion with both course codes, one row per direction
	public CourseExclusions load(Connection connection) throws SQLException {
		String sql = "SELECT ce.course_id, CONCAT(c.subject, ' ', c.course_number) AS code, "
				+ "       ce.excluded_course_id, CONCAT(x.subject, ' ', x.course_number) AS excluded_code "
				+ "FROM course_exclusions ce "
				+ "JOIN courses c ON c.course_id = ce.course_id "
				+ "JOIN courses x ON x.course_id = ce.excluded_course_id";

		Map<Integer, Set<Integer>> closedBy = new HashMap<>();
		Map<Integer, String> codes = new HashMap<>();
		try (PreparedStatement statement = connection.prepareStatement(sql);
				ResultSet rs = statement.executeQuery()) {
			while (rs.next()) {
				int courseId = rs.getInt("course_id");
				int excludedId = rs.getInt("excluded_course_id");
				if (!closedBy.containsKey(courseId)) {
					closedBy.put(courseId, new HashSet<>());
				}
				closedBy.get(courseId).add(excludedId);
				codes.put(courseId, rs.getString("code"));
				codes.put(excludedId, rs.getString("excluded_code"));
			}
		}
		return new CourseExclusions(closedBy, codes);
	}

	// courses whose completion closes this one, e.g. ENGL 1B for ENGL 2, for the course page
	public List<CourseLink> findClosedBy(Connection connection, int courseId) throws SQLException {
		String sql = "SELECT c.course_id, c.subject, c.course_number "
				+ "FROM course_exclusions ce JOIN courses c ON c.course_id = ce.excluded_course_id "
				+ "WHERE ce.course_id = ? "
				+ "ORDER BY c.subject, CAST(c.course_number AS UNSIGNED), c.course_number";

		List<CourseLink> closedBy = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, courseId);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					closedBy.add(new CourseLink(rs.getInt("course_id"), rs.getString("subject"),
							rs.getString("course_number")));
				}
			}
		}
		return closedBy;
	}
}

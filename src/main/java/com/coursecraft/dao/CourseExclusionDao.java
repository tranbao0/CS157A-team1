package com.coursecraft.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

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
}

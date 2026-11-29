package com.coursecraft.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;

public class GePickDao {

	public Set<Integer> findOtherMajorCourseIds(Connection connection, int studentId) throws SQLException {
		String sql = "SELECT DISTINCT rc.course_id "
				+ "FROM students s JOIN requires_course rc ON rc.requirement_type = 'Major' "
				+ "WHERE s.student_id = ? "
				+ "AND (s.roadmap_id IS NULL OR rc.roadmap_id <> s.roadmap_id) "
				+ "AND NOT EXISTS (SELECT 1 FROM requires_course own "
				+ "WHERE own.roadmap_id = s.roadmap_id AND own.course_id = rc.course_id)";

		Set<Integer> courseIds = new HashSet<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, studentId);

			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					courseIds.add(rs.getInt("course_id"));
				}
			}
		}
		return courseIds;
	}
}

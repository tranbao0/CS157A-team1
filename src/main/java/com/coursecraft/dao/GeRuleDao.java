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
import java.util.TreeSet;

import com.coursecraft.model.GeSequence;
import com.coursecraft.service.GeAreaCredit;
import com.coursecraft.service.UpperDivisionGeRule;

/*
 * Reads GE rules for one student: GeAreaCredit (course areas and units, courses needed per area,
 * GE sequences for student's major), and what UpperDivisionGeRule adds on top (passed courses, placements, core areas).
 */
public class GeRuleDao {

	public UpperDivisionGeRule load(Connection connection, int studentId) throws SQLException {
		Set<Integer> otherCourseIds = new HashSet<>();
		String otherSql = "SELECT course_id, CONCAT(subject, ' ', course_number) AS code FROM courses";
		try (PreparedStatement statement = connection.prepareStatement(otherSql);
				ResultSet rs = statement.executeQuery()) {
			while (rs.next()) {
				if (UpperDivisionGeRule.OTHER_COURSES.contains(rs.getString("code"))) {
					otherCourseIds.add(rs.getInt("course_id"));
				}
			}
		}
		// sequence courses (CMPE/ENGR 195A/B) have no GE area but are UD GE courses in catalog
		String sequenceSql = "SELECT DISTINCT course_id FROM ge_sequence_courses";
		try (PreparedStatement statement = connection.prepareStatement(sequenceSql);
				ResultSet rs = statement.executeQuery()) {
			while (rs.next()) {
				otherCourseIds.add(rs.getInt("course_id"));
			}
		}

		Set<Integer> passedIds = new CompletedDao().findPassedIds(connection, studentId);
		Set<String> placementAreas = new HashSet<>(new PlacementDao().findGeAreasMet(connection, studentId).keySet());

		return new UpperDivisionGeRule(loadCredit(connection, studentId), passedIds, placementAreas,
				findCoreAreas(connection, studentId), otherCourseIds);
	}

	// course areas and units, courses needed per area, and GE sequences that count for student's major
	public GeAreaCredit loadCredit(Connection connection, int studentId) throws SQLException {
		Map<Integer, String> courseAreas = new HashMap<>();
		Map<Integer, Double> courseUnits = new HashMap<>();
		String coursesSql = "SELECT course_id, ge_area_code, units FROM courses";
		try (PreparedStatement statement = connection.prepareStatement(coursesSql);
				ResultSet rs = statement.executeQuery()) {
			while (rs.next()) {
				int courseId = rs.getInt("course_id");
				courseUnits.put(courseId, rs.getDouble("units"));
				String area = rs.getString("ge_area_code");
				if (area != null) {
					courseAreas.put(courseId, area);
				}
			}
		}

		Map<String, Integer> coursesNeeded = new HashMap<>();
		String areasSql = "SELECT code, courses_needed FROM ge_areas";
		try (PreparedStatement statement = connection.prepareStatement(areasSql);
				ResultSet rs = statement.executeQuery()) {
			while (rs.next()) {
				coursesNeeded.put(rs.getString("code"), rs.getInt("courses_needed"));
			}
		}

		return new GeAreaCredit(courseAreas, courseUnits, coursesNeeded, findSequencesForStudent(connection, studentId));
	}

	/*
	 * GE sequences whose majors include major of student's roadmap, one row per sequence course and area.
	 * Student with no roadmap gets none.
	 */
	public List<GeSequence> findSequencesForStudent(Connection connection, int studentId) throws SQLException {
		String sql = "SELECT gs.sequence_id, gs.name, gsc.course_id, gsa.ge_area_code "
				+ "FROM students s "
				+ "JOIN roadmaps r ON r.roadmap_id = s.roadmap_id "
				+ "JOIN ge_sequence_majors gsm ON gsm.major_id = r.major_id "
				+ "JOIN ge_sequences gs ON gs.sequence_id = gsm.sequence_id "
				+ "JOIN ge_sequence_courses gsc ON gsc.sequence_id = gs.sequence_id "
				+ "JOIN ge_sequence_areas gsa ON gsa.sequence_id = gs.sequence_id "
				+ "WHERE s.student_id = ? "
				+ "ORDER BY gs.sequence_id";

		// LinkedHashMap keeps sequences in ID order
		Map<Integer, String> names = new LinkedHashMap<>();
		Map<Integer, Set<Integer>> courses = new HashMap<>();
		Map<Integer, Set<String>> areas = new HashMap<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, studentId);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					int id = rs.getInt("sequence_id");
					if (!names.containsKey(id)) {
						names.put(id, rs.getString("name"));
						courses.put(id, new HashSet<>());
						areas.put(id, new TreeSet<>());
					}
					courses.get(id).add(rs.getInt("course_id"));
					areas.get(id).add(rs.getString("ge_area_code"));
				}
			}
		}

		List<GeSequence> sequences = new ArrayList<>();
		for (Map.Entry<Integer, String> entry : names.entrySet()) {
			int id = entry.getKey();
			sequences.add(new GeSequence(id, entry.getValue(), courses.get(id), areas.get(id)));
		}
		return sequences;
	}

	/*
	 * Lower division GE areas student's roadmap requires, so major that skips an area (SE skips 1B) does not need it.
	 * Student with no roadmap, or roadmap with no lower division areas listed, needs every lower division area.
	 */
	private Set<String> findCoreAreas(Connection connection, int studentId) throws SQLException {
		String roadmapSql = "SELECT rga.ge_area_code FROM requires_ge_area rga "
				+ "JOIN students s ON s.roadmap_id = rga.roadmap_id "
				+ "WHERE s.student_id = ? AND rga.ge_area_code NOT LIKE 'UD%'";
		Set<String> areas = new HashSet<>();
		try (PreparedStatement statement = connection.prepareStatement(roadmapSql)) {
			statement.setInt(1, studentId);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					areas.add(rs.getString("ge_area_code"));
				}
			}
		}
		if (!areas.isEmpty()) {
			return areas;
		}

		String allSql = "SELECT code FROM ge_areas WHERE code NOT LIKE 'UD%'";
		try (PreparedStatement statement = connection.prepareStatement(allSql);
				ResultSet rs = statement.executeQuery()) {
			while (rs.next()) {
				areas.add(rs.getString("code"));
			}
		}
		return areas;
	}
}

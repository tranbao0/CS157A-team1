package com.coursecraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.Statement;

import org.junit.jupiter.api.Test;

import com.coursecraft.model.GeneratedPlan;
import com.coursecraft.util.Db;
import com.coursecraft.web.PlanGenerateServlet;

class PlanGeneratorEmptyReasonTest {

	@Test
	void noSavedRoadmap() throws Exception {
		checkPreview(3, "noMajor");
	}

	@Test
	void allCoursesPassedOnPartialRoadmap() throws Exception {
		checkPreview(3, "partialRoadmap",
				"INSERT INTO requires_course (roadmap_id, course_id, suggested_term_position, requirement_type) "
						+ "VALUES (5, 1, 1, 'Major'), (5, 2, 2, 'Major'), (5, 6, 4, 'Major')",
				"UPDATE students SET roadmap_id = 5 WHERE student_id = 3",
				"DELETE FROM completed WHERE student_id = 3 AND course_id = 1",
				"INSERT INTO completed (student_id, course_id, taken_and_passed) "
						+ "VALUES (3, 1, 1), (3, 2, 1), (3, 6, 1)");
	}

	@Test
	void completeRoadmapWithPassedAndSavedCourses() throws Exception {
		checkPreview(3, "nothingLeft",
				"INSERT INTO requires_course (roadmap_id, course_id, suggested_term_position, requirement_type) "
						+ "VALUES (5, 1, 1, 'Major'), (5, 2, 2, 'Major'), (5, 6, 4, 'Major')",
				"UPDATE students SET roadmap_id = 5 WHERE student_id = 3",
				"DELETE FROM completed WHERE student_id = 3 AND course_id = 1",
				"INSERT INTO completed (student_id, course_id, taken_and_passed) "
						+ "VALUES (3, 1, 1), (3, 2, 1), (3, 6, 1)",
				"INSERT INTO requires_ge_area (roadmap_id, ge_area_code) VALUES (5, '1A')",
				"INSERT INTO plan_entries (student_id, course_id, session_id, added_at) VALUES (3, 22, 8, NOW())");
	}

	@Test
	void previewWithProposedCourses() throws Exception {
		checkPreview(1, null);
	}

	@Test
	void partialRoadmapWithUnplacedCourses() throws Exception {
		checkPreview(3, null,
				"INSERT INTO requires_course (roadmap_id, course_id, suggested_term_position, requirement_type) "
						+ "VALUES (5, 1, 1, 'Major'), (5, 2, 2, 'Major'), (5, 6, 4, 'Major')",
				"UPDATE students SET roadmap_id = 5 WHERE student_id = 3",
				"UPDATE sessions SET start_date = CURDATE() WHERE start_date > CURDATE()");
	}

	private void checkPreview(int studentId, String reason, String... setup) throws Exception {
		try (Connection connection = Db.getConnection()) {
			connection.setAutoCommit(false);
			try {
				try (Statement statement = connection.createStatement()) {
					for (String sql : setup) {
						statement.executeUpdate(sql);
					}
				}
				GeneratedPlan plan = new PlanGenerator().preview(connection, studentId);
				boolean empty = plan.getTerms().isEmpty() && plan.getUnplaced().isEmpty();
				assertEquals(reason != null, empty);
				assertEquals(reason, plan.getEmptyReason());
				if (studentId == 3 && reason == null) {
					assertTrue(plan.getTerms().isEmpty());
					assertFalse(plan.getUnplaced().isEmpty());
				}
				String value = "null";
				if (reason != null) {
					value = "\"" + reason + "\"";
				}
				String json = previewJson(plan, studentId);
				assertTrue(json.endsWith(", \"emptyReason\": " + value + "}"), "Preview JSON is missing emptyReason " + value);
			} finally {
				connection.rollback();
			}
		}
	}

	private String previewJson(GeneratedPlan plan, int studentId) throws Exception {
		Method toJson = PlanGenerateServlet.class.getDeclaredMethod("toJson", GeneratedPlan.class, int.class);
		toJson.setAccessible(true);
		return (String) toJson.invoke(null, plan, studentId);
	}
}

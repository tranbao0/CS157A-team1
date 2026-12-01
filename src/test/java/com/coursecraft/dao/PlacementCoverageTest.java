package com.coursecraft.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import org.junit.jupiter.api.Test;

import com.coursecraft.util.Db;

class PlacementCoverageTest {
	private final PrerequisiteDao dao = new PrerequisiteDao();

	@Test
	void onlyPassedCoursesCoverEveryGroupAndArea() throws SQLException {
		try (Connection connection = Db.getConnection(); Statement sql = connection.createStatement()) {
			connection.setAutoCommit(false);
			try {
				sql.executeUpdate("INSERT INTO students (student_id, email, password_hash, roadmap_id) "
						+ "VALUES (901, 'placement-dao@example.test', 'unused', 2)");
				assertFalse(dao.isPlacementCovered(connection, 901), "CS 2025 without passed courses");
				sql.executeUpdate("INSERT INTO completed VALUES (901, 1, 1), (901, 14, 1), (901, 22, 1)");
				assertTrue(dao.isPlacementCovered(connection, 901), "CS 2025 with passed courses for all groups and both GE areas");

				sql.executeUpdate("INSERT INTO completed VALUES (901, 20, 1), (901, 35, 1)");
				sql.executeUpdate("UPDATE completed SET taken_and_passed = 0 WHERE student_id = 901 AND course_id = 22");
				sql.executeUpdate("INSERT INTO student_placements VALUES (901, 'W-I')");
				assertFalse(dao.isPlacementCovered(connection, 901), "W-I cannot replace a passed GE 1A course");
				sql.executeUpdate("UPDATE completed SET taken_and_passed = 1 WHERE student_id = 901 AND course_id = 22");

				assertTrue(dao.isPlacementCovered(connection, 901), "CS 2025 before removing CS 46A");
				sql.executeUpdate("DELETE FROM completed WHERE student_id = 901 AND course_id = 1");
				assertFalse(dao.isPlacementCovered(connection, 901), "CS 46A has no passed course or course option");
				sql.executeUpdate("INSERT INTO completed VALUES (901, 1, 1)");

				sql.executeUpdate("UPDATE students SET roadmap_id = NULL WHERE student_id = 901");
				assertFalse(dao.isPlacementCovered(connection, 901), "No roadmap despite passed courses");
			} finally {
				connection.rollback();
			}
		}
	}

	@Test
	void dataScienceNeedsPlacementForPrerequisites() throws SQLException {
		checkPrerequisiteCoverage(6, false, false, false);
	}

	@Test
	void passedPrerequisitesCoverDataSciencePlacement() throws SQLException {
		checkPrerequisiteCoverage(6, true, true, true);
	}

	@Test
	void computerScience2026NeedsPlacementForPrerequisites() throws SQLException {
		checkPrerequisiteCoverage(3, false, false, false);
	}

	@Test
	void computerScience2026StillNeedsPlacementAfterPassingDataStructures() throws SQLException {
		checkPrerequisiteCoverage(3, true, false, false);
	}

	private void checkPrerequisiteCoverage(int roadmapId, boolean passedDataStructures,
			boolean passedDiscreteMath, boolean covered)
			throws SQLException {
		try (Connection connection = Db.getConnection(); Statement sql = connection.createStatement()) {
			connection.setAutoCommit(false);
			try {
				sql.executeUpdate("INSERT INTO students (student_id, email, password_hash, roadmap_id) "
						+ "VALUES (901, 'placement-dao@example.test', 'unused', " + roadmapId + ")");
				sql.executeUpdate("INSERT INTO completed VALUES (901, 1, 1), (901, 15, 1), (901, 22, 1)");
				if (passedDataStructures) {
					sql.executeUpdate("INSERT INTO completed VALUES (901, 2, 1)");
				}
				if (passedDiscreteMath) {
					sql.executeUpdate("INSERT INTO completed VALUES (901, 19, 1)");
				}
				assertEquals(covered, dao.isPlacementCovered(connection, 901));
			} finally {
				connection.rollback();
			}
		}
	}
}

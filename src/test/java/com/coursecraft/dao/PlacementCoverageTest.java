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
	void dataScienceNeedsPlacementWithoutPassedMath() throws SQLException {
		checkMathCoverage(6, false);
	}

	// MATH 30 meets MATH 19 groups of CS 46B and MATH 42, so MATH 19 or placement is not needed
	@Test
	void passedCalculusCoversDataSciencePlacement() throws SQLException {
		checkMathCoverage(6, true);
	}

	@Test
	void computerScience2026NeedsPlacementWithoutPassedMath() throws SQLException {
		checkMathCoverage(3, false);
	}

	@Test
	void passedCalculusCoversComputerScience2026Placement() throws SQLException {
		checkMathCoverage(3, true);
	}

	// student passed CS 46A and ENGL 1A, and MATH 30 when passedCalculus, only then placement is covered
	private void checkMathCoverage(int roadmapId, boolean passedCalculus) throws SQLException {
		try (Connection connection = Db.getConnection(); Statement sql = connection.createStatement()) {
			connection.setAutoCommit(false);
			try {
				sql.executeUpdate("INSERT INTO students (student_id, email, password_hash, roadmap_id) "
						+ "VALUES (901, 'placement-dao@example.test', 'unused', " + roadmapId + ")");
				sql.executeUpdate("INSERT INTO completed VALUES (901, 1, 1), (901, 22, 1)");
				if (passedCalculus) {
					sql.executeUpdate("INSERT INTO completed VALUES (901, 15, 1)");
				}
				assertEquals(passedCalculus, dao.isPlacementCovered(connection, 901));
			} finally {
				connection.rollback();
			}
		}
	}
}

package com.coursecraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.coursecraft.dao.BottleneckScoreDao;
import com.coursecraft.dao.CourseDao;
import com.coursecraft.dao.SectionDao;
import com.coursecraft.dao.SessionDao;
import com.coursecraft.dao.TermDao;
import com.coursecraft.model.AdminSection;
import com.coursecraft.model.Course;
import com.coursecraft.model.EnrollmentSnapshot;
import com.coursecraft.model.SessionInfo;
import com.coursecraft.util.Db;

// Talks to local MySQL (requires schema.sql and seed.sql loaded) and cleans up after itself
class AdminSectionServiceTest {

	private final AdminSectionService service = new AdminSectionService();
	private final BottleneckScoreDao scoreDao = new BottleneckScoreDao();

	@Test
	void addSectionSnapshotAndToggleStatusRecomputesBottleneckScores() throws SQLException {
		List<Course> courses = service.listCourses();
		List<SessionInfo> sessions = service.listSessions();
		assertFalse(courses.isEmpty(), "seed data must have courses");
		assertFalse(sessions.isEmpty(), "seed data must have sessions");
		int courseId = courses.get(0).getCourseId();
		SessionInfo session = sessions.get(0);
		int maxScoreIdBefore = maxScoreId();
		Integer createdSectionId = null;
		try {
			createdSectionId = service.addSection(courseId, session.getSessionId(), 999991, "99", "In Person", "LEC");
			AdminSection saved = service.findSection(createdSectionId);
			assertNotNull(saved);
			assertEquals("Active", saved.getStatus());
			assertEquals(999991, saved.getClassNumber());

			service.addSnapshot(createdSectionId, 40, 40, 0, 10);
			List<EnrollmentSnapshot> snapshots = service.listSnapshots(createdSectionId);
			assertEquals(1, snapshots.size());
			assertEquals(10, snapshots.get(0).getWaitlistCount());
			assertTrue(maxScoreId() > maxScoreIdBefore, "bottleneck_scores should have new recomputed rows");

			service.setSectionStatus(createdSectionId, "Cancelled");
			assertEquals("Cancelled", service.findSection(createdSectionId).getStatus());

			service.setSectionStatus(createdSectionId, "Active");
			assertEquals("Active", service.findSection(createdSectionId).getStatus());
		} finally {
			cleanup(createdSectionId, maxScoreIdBefore);
		}
	}

	@Test
	void failedRecomputeRollsBackSectionInsert() throws SQLException {
		BottleneckScoreDao failingDao = new BottleneckScoreDao() {
			@Override
			public int recomputeForTerm(Connection connection, int termId) throws SQLException {
				throw new SQLException("Simulated recompute failure");
			}
		};
		AdminSectionService failingService = new AdminSectionService(
				new SectionDao(), failingDao, new TermDao(), new SessionDao(), new CourseDao());
		int courseId = service.listCourses().get(0).getCourseId();
		int sessionId = service.listSessions().get(0).getSessionId();
		int classNumber = 999992;
		try {
			failingService.addSection(courseId, sessionId, classNumber, "98", "Online", "LEC");
			fail("Expected SQLException from simulated recompute failure");
		} catch (SQLException expected) {
			assertTrue(expected.getMessage().contains("Simulated recompute failure"));
		}
		assertNull(findSectionIdByClassNumber(sessionId, classNumber),
				"section insert should have been rolled back when recompute failed");
	}

	@Test
	void rejectsInvalidInputsAndDisagreeingSeatCounts() throws SQLException {
		try {
			service.addSection(1, 1, 0, "01", "In Person", "LEC");
			fail("Expected IllegalArgumentException for non-positive class number");
		} catch (IllegalArgumentException expected) {
		}
		try {
			service.addSection(1, 1, 12345, "  ", "In Person", "LEC");
			fail("Expected IllegalArgumentException for blank section code");
		} catch (IllegalArgumentException expected) {
		}
		try {
			service.addSection(1, 1, 12345, "01", "", "LEC");
			fail("Expected IllegalArgumentException for blank mode");
		} catch (IllegalArgumentException expected) {
		}
		try {
			service.addSection(1, 1, 12345, "01", "Hyflex", "LEC");
			fail("Expected IllegalArgumentException for invalid mode");
		} catch (IllegalArgumentException expected) {
		}
		try {
			service.addSection(1, 1, 12345, "01", "In Person", "INVALID");
			fail("Expected IllegalArgumentException for invalid type");
		} catch (IllegalArgumentException expected) {
		}
		try {
			service.setSectionStatus(1, "Deleted");
			fail("Expected IllegalArgumentException for invalid status");
		} catch (IllegalArgumentException expected) {
		}
		try {
			service.addSnapshot(1, 40, 10, -1, 0);
			fail("Expected IllegalArgumentException for negative open seats");
		} catch (IllegalArgumentException expected) {
		}

		// Item 2: valid save and 40/41/50 refused on both add and edit
		int maxScoreIdBefore = maxScoreId();
		Integer sectionId = null;
		try {
			sectionId = service.addSection(62, 12, 999993, "91", "In Person", "LEC");
			try {
				service.addSnapshot(sectionId, 40, 41, 50, 0);
				fail("Expected addSnapshot to refuse 40/41/50");
			} catch (IllegalArgumentException expected) {
			}

			service.addSnapshot(sectionId, 40, 30, 10, 0);
			List<EnrollmentSnapshot> snaps = service.listSnapshots(sectionId);
			assertEquals(1, snaps.size());
			String capturedAt = snaps.get(0).getCapturedAt();

			try {
				service.updateSnapshot(sectionId, capturedAt, 40, 41, 50, 0);
				fail("Expected updateSnapshot to refuse 40/41/50");
			} catch (IllegalArgumentException expected) {
			}

			service.updateSnapshot(sectionId, capturedAt, 40, 38, 2, 0);
			List<EnrollmentSnapshot> updated = service.listSnapshots(sectionId);
			assertEquals(38, updated.get(0).getEnrolledCount());
			assertEquals(2, updated.get(0).getOpenSeats());
		} finally {
			cleanup(sectionId, maxScoreIdBefore);
		}
	}

	@Test
	void staleRiskClearsOnCancelDeleteLastSnapshotAndMoveWhileKeepingHistory() throws SQLException {
		// Course 62 (KIN 2A) and Course 63 (KIN 2B) have no seeded sections in term 11 (session 12) or term 12 (session 13)
		int courseA = 62;
		int courseB = 63;
		int sessionTerm11 = 12;
		int term11 = 11;
		int sessionTerm12 = 13;
		int term12 = 12;
		int maxScoreIdBefore = maxScoreId();
		Integer sectionId = null;
		try (Connection connection = Db.getConnection()) {
			sectionId = service.addSection(courseA, sessionTerm11, 999994, "91", "In Person", "LEC");
			service.addSnapshot(sectionId, 40, 40, 0, 10);
			assertEquals("High", scoreDao.findRiskLevel(connection, courseA, term11));
			int historyRows = countScoreHistory(connection, courseA, term11);
			assertTrue(historyRows >= 1);

			// 1. Cancel the only active section -> no current risk, history stays
			service.setSectionStatus(sectionId, "Cancelled");
			assertNull(scoreDao.findRiskLevel(connection, courseA, term11));
			assertFalse(scoreDao.findNewestRisks(connection).containsKey(courseA));
			assertEquals(historyRows, countScoreHistory(connection, courseA, term11));

			// Reactivate -> risk returns
			service.setSectionStatus(sectionId, "Active");
			assertEquals("High", scoreDao.findRiskLevel(connection, courseA, term11));

			// 2. Delete the last snapshot -> no current risk, history stays
			List<EnrollmentSnapshot> snaps = service.listSnapshots(sectionId);
			service.deleteSnapshot(sectionId, snaps.get(0).getCapturedAt());
			assertNull(scoreDao.findRiskLevel(connection, courseA, term11));
			assertFalse(scoreDao.findNewestRisks(connection).containsKey(courseA));

			// Add snapshot back -> risk returns
			service.addSnapshot(sectionId, 40, 40, 0, 10);
			assertEquals("High", scoreDao.findRiskLevel(connection, courseA, term11));

			// 3a. Move the last section to another term -> old term has no risk, new term is scored
			service.updateSection(sectionId, courseA, sessionTerm12, 999994, "91", "In Person", "LEC");
			assertNull(scoreDao.findRiskLevel(connection, courseA, term11));
			assertEquals("High", scoreDao.findRiskLevel(connection, courseA, term12));

			// 3b. Move the last section to another course -> old course has no risk, new course is scored
			service.updateSection(sectionId, courseB, sessionTerm12, 999994, "91", "In Person", "LEC");
			assertNull(scoreDao.findRiskLevel(connection, courseA, term12));
			assertEquals("High", scoreDao.findRiskLevel(connection, courseB, term12));
		} finally {
			cleanup(sectionId, maxScoreIdBefore);
		}
	}

	@Test
	void riskLevelsComputeHighMediumLowAndUseLatestCatalogYearOnly() throws SQLException {
		// Course 62 (KIN 2A) has 1 dependent (KIN 2B) in seed data; use term 11 (session 12)
		int courseId = 62;
		int sessionId = 12;
		int termId = 11;
		int maxScoreIdBefore = maxScoreId();
		Integer sectionId = null;
		int tempGroupOld1 = 9901;
		int tempGroupOld2 = 9902;
		int tempGroupNew1 = 9903;
		int tempGroupNew2 = 9904;
		try (Connection connection = Db.getConnection()) {
			sectionId = service.addSection(courseId, sessionId, 999995, "91", "In Person", "LEC");

			// Low risk: 0 waitlist, 1 dependent
			service.addSnapshot(sectionId, 40, 20, 20, 0);
			assertEquals("Low", scoreDao.findRiskLevel(connection, courseId, termId));

			// Medium risk: waitlist ratio > 0 and <= 0.15 (4/40 = 0.10)
			String snapTime = service.listSnapshots(sectionId).get(0).getCapturedAt();
			service.updateSnapshot(sectionId, snapTime, 40, 40, 0, 4);
			assertEquals("Medium", scoreDao.findRiskLevel(connection, courseId, termId));

			// High risk: waitlist ratio > 0.15 (8/40 = 0.20)
			service.updateSnapshot(sectionId, snapTime, 40, 40, 0, 8);
			assertEquals("High", scoreDao.findRiskLevel(connection, courseId, termId));

			// Back to 0 waitlist (Low) to test catalog year prerequisite differences:
			// Give courses 59 and 60 an older 2024 prereq on course 62, superseded by 2025 prereq on course 1.
			// If all years were counted, course 62 would have 3 dependents (> 2 -> Medium).
			// Counting only each dependent's latest catalog year keeps it at 1 dependent (Low).
			service.updateSnapshot(sectionId, snapTime, 40, 20, 20, 0);
			insertPrereq(connection, tempGroupOld1, 59, 2024, courseId);
			insertPrereq(connection, tempGroupOld2, 60, 2024, courseId);
			insertPrereq(connection, tempGroupNew1, 59, 2025, 1);
			insertPrereq(connection, tempGroupNew2, 60, 2025, 1);

			scoreDao.recomputeForTerm(connection, termId);
			assertEquals("Low", scoreDao.findRiskLevel(connection, courseId, termId));
		} finally {
			cleanupPrereqGroups(new int[] { tempGroupOld1, tempGroupOld2, tempGroupNew1, tempGroupNew2 });
			cleanup(sectionId, maxScoreIdBefore);
		}
	}

	@Test
	void freshSeedAndFall2026RecomputeProduceSameScores() throws SQLException {
		int maxScoreIdBefore = maxScoreId();
		try (Connection connection = Db.getConnection()) {
			Map<Integer, String> seeded = loadLatestTermScores(connection, 7);
			assertFalse(seeded.isEmpty(), "Fall 2026 should have seeded bottleneck scores");

			scoreDao.recomputeForTerm(connection, 7);
			Map<Integer, String> recomputed = loadLatestTermScores(connection, 7);
			assertEquals(seeded, recomputed, "Seeded and recomputed Fall 2026 scores must match");
		} finally {
			cleanup(null, maxScoreIdBefore);
		}
	}

	private Map<Integer, String> loadLatestTermScores(Connection connection, int termId) throws SQLException {
		String sql = "SELECT b.course_id, b.waitlist_count, b.total_capacity, b.section_count, "
				+ "       b.dependent_course_count, b.risk_level, ROUND(b.score, 4) AS rounded_score "
				+ "FROM bottleneck_scores b "
				+ "JOIN (SELECT course_id, MAX(score_id) AS max_id "
				+ "      FROM bottleneck_scores WHERE term_id = ? GROUP BY course_id) latest "
				+ "  ON b.score_id = latest.max_id";
		Map<Integer, String> rows = new HashMap<>();
		try (PreparedStatement ps = connection.prepareStatement(sql)) {
			ps.setInt(1, termId);
			try (ResultSet rs = ps.executeQuery()) {
				while (rs.next()) {
					String summary = rs.getInt("waitlist_count") + "/"
							+ rs.getInt("total_capacity") + "/"
							+ rs.getInt("section_count") + "/"
							+ rs.getInt("dependent_course_count") + "/"
							+ rs.getString("risk_level") + "/"
							+ rs.getString("rounded_score");
					rows.put(rs.getInt("course_id"), summary);
				}
			}
		}
		return rows;
	}

	private int countScoreHistory(Connection connection, int courseId, int termId) throws SQLException {
		String sql = "SELECT COUNT(*) FROM bottleneck_scores WHERE course_id = ? AND term_id = ?";
		try (PreparedStatement ps = connection.prepareStatement(sql)) {
			ps.setInt(1, courseId);
			ps.setInt(2, termId);
			try (ResultSet rs = ps.executeQuery()) {
				rs.next();
				return rs.getInt(1);
			}
		}
	}

	private void insertPrereq(Connection connection, int groupId, int targetCourseId, int year, int prereqCourseId)
			throws SQLException {
		try (PreparedStatement ps = connection.prepareStatement(
				"INSERT INTO prerequisite_groups (group_id, course_id, catalog_year) VALUES (?, ?, ?)")) {
			ps.setInt(1, groupId);
			ps.setInt(2, targetCourseId);
			ps.setInt(3, year);
			ps.executeUpdate();
		}
		try (PreparedStatement ps = connection.prepareStatement(
				"INSERT INTO counts_towards (group_id, course_id) VALUES (?, ?)")) {
			ps.setInt(1, groupId);
			ps.setInt(2, prereqCourseId);
			ps.executeUpdate();
		}
	}

	private void cleanupPrereqGroups(int[] groupIds) throws SQLException {
		try (Connection connection = Db.getConnection()) {
			for (int i = 0; i < groupIds.length; i++) {
				try (PreparedStatement ps = connection.prepareStatement(
						"DELETE FROM counts_towards WHERE group_id = ?")) {
					ps.setInt(1, groupIds[i]);
					ps.executeUpdate();
				}
				try (PreparedStatement ps = connection.prepareStatement(
						"DELETE FROM prerequisite_groups WHERE group_id = ?")) {
					ps.setInt(1, groupIds[i]);
					ps.executeUpdate();
				}
			}
		}
	}

	private int maxScoreId() throws SQLException {
		try (Connection connection = Db.getConnection();
				PreparedStatement ps = connection.prepareStatement("SELECT COALESCE(MAX(score_id), 0) FROM bottleneck_scores");
				ResultSet rs = ps.executeQuery()) {
			rs.next();
			return rs.getInt(1);
		}
	}

	private Integer findSectionIdByClassNumber(int sessionId, int classNumber) throws SQLException {
		String sql = "SELECT section_id FROM sections WHERE session_id = ? AND class_number = ?";
		try (Connection connection = Db.getConnection();
				PreparedStatement ps = connection.prepareStatement(sql)) {
			ps.setInt(1, sessionId);
			ps.setInt(2, classNumber);
			try (ResultSet rs = ps.executeQuery()) {
				if (rs.next()) {
					return rs.getInt("section_id");
				}
				return null;
			}
		}
	}

	private void cleanup(Integer sectionId, int maxScoreIdBefore) throws SQLException {
		try (Connection connection = Db.getConnection()) {
			try (PreparedStatement ps = connection.prepareStatement("DELETE FROM bottleneck_scores WHERE score_id > ?")) {
				ps.setInt(1, maxScoreIdBefore);
				ps.executeUpdate();
			}
			if (sectionId != null) {
				try (PreparedStatement ps = connection.prepareStatement("DELETE FROM enrollment_snapshots WHERE section_id = ?")) {
					ps.setInt(1, sectionId);
					ps.executeUpdate();
				}
				try (PreparedStatement ps = connection.prepareStatement("DELETE FROM sections WHERE section_id = ?")) {
					ps.setInt(1, sectionId);
					ps.executeUpdate();
				}
			}
		}
	}
}
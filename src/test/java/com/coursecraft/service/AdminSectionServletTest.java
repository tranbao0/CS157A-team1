package com.coursecraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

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

			service.addSnapshot(createdSectionId, 40, 35, 5, 10);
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

		assertThrows(SQLException.class, () -> failingService.addSection(
				courseId, sessionId, classNumber, "98", "Online", "LEC"));

		assertNull(findSectionIdByClassNumber(sessionId, classNumber),
				"section insert should have been rolled back when recompute failed");
	}

	@Test
	void rejectsInvalidInputs() {
		assertThrows(IllegalArgumentException.class,
				() -> service.addSection(1, 1, 0, "01", "In Person", "LEC"));
		assertThrows(IllegalArgumentException.class,
				() -> service.addSection(1, 1, 12345, "  ", "In Person", "LEC"));
		assertThrows(IllegalArgumentException.class,
				() -> service.setSectionStatus(1, "Deleted"));
		assertThrows(IllegalArgumentException.class,
				() -> service.addSnapshot(1, 40, 10, -1, 0));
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
				return rs.next() ? rs.getInt("section_id") : null;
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
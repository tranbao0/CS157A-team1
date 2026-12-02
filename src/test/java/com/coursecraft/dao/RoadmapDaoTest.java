package com.coursecraft.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.coursecraft.model.Major;
import com.coursecraft.model.Roadmap;
import com.coursecraft.model.StudentProfile;
import com.coursecraft.service.ProfileService;
import com.coursecraft.util.Db;

class RoadmapDaoTest {

	// seed majors: 1 = Computer Science (2024, 2025 complete, 2026), 2 = Software Engineering, 9 = History
	private static final int CS = 1;
	private static final int SE = 2;
	private static final int HISTORY = 9;

	private final ProfileService service = new ProfileService();
	private final Set<Integer> completeIds = new HashSet<>();
	private Integer incompleteId;

	@BeforeEach
	void readRoadmapRequirements() throws SQLException {
		String sql = "SELECT r.roadmap_id, COUNT(DISTINCT c.course_id) AS courses, "
				+ "COUNT(DISTINCT g.ge_area_code) AS ge_areas FROM roadmaps r "
				+ "LEFT JOIN requires_course c ON c.roadmap_id = r.roadmap_id "
				+ "LEFT JOIN requires_ge_area g ON g.roadmap_id = r.roadmap_id "
				+ "GROUP BY r.roadmap_id ORDER BY r.roadmap_id";
		try (Connection connection = Db.getConnection();
				PreparedStatement statement = connection.prepareStatement(sql);
				ResultSet rows = statement.executeQuery()) {
			while (rows.next()) {
				int roadmapId = rows.getInt("roadmap_id");
				if (rows.getInt("courses") > 0 && rows.getInt("ge_areas") > 0) {
					completeIds.add(roadmapId);
				} else if (incompleteId == null) {
					incompleteId = roadmapId;
				}
			}
		}
	}

	@Test
	void listsOnlyRoadmapsWithCoursesAndGeAreas() throws SQLException {
		try (Connection connection = Db.getConnection()) {
			assertEquals(completeIds, ids(new RoadmapDao().findForProfile(connection, null)));
		}
	}

	@Test
	void keepsTheSavedRoadmapInTheList() throws SQLException {
		assumeTrue(incompleteId != null);
		Set<Integer> expected = new HashSet<>(completeIds);
		expected.add(incompleteId);
		assertEquals(expected, ids(service.listRoadmaps(incompleteId)));
	}

	@Test
	void refusesAnIncompleteRoadmapWhenItIsNotSaved() throws SQLException {
		assumeTrue(incompleteId != null);
		assertEquals("Pick your major from the list.", service.check(profile(incompleteId), null, null));
	}

	@Test
	void acceptsTheSavedIncompleteRoadmap() throws SQLException {
		assumeTrue(incompleteId != null);
		assertNull(service.check(profile(incompleteId), null, incompleteId));
	}

	@Test
	void acceptsEveryCompleteRoadmap() throws SQLException {
		for (int roadmapId : completeIds) {
			assertNull(service.check(profile(roadmapId), null, null));
		}
	}

	@Test
	void uploadMatchesOnlyMajorsWithACompleteRoadmap() throws SQLException {
		Set<Integer> expected = new HashSet<>();
		String sql = "SELECT major_id FROM roadmaps WHERE roadmap_id = ?";
		try (Connection connection = Db.getConnection();
				PreparedStatement statement = connection.prepareStatement(sql)) {
			for (int roadmapId : completeIds) {
				statement.setInt(1, roadmapId);
				try (ResultSet rows = statement.executeQuery()) {
					rows.next();
					expected.add(rows.getInt("major_id"));
				}
			}
			Set<Integer> majorIds = new HashSet<>();
			for (Major major : new RoadmapDao().findMajorsWithCompleteRoadmap(connection)) {
				majorIds.add(major.getMajorId());
			}
			assertEquals(expected, majorIds);
		}
	}

	@Test
	void noCatalogYearPicksNewestCompleteYear() throws SQLException {
		assertEquals(roadmap(CS, 2025), pick(CS, null));
		assertEquals(roadmap(SE, 2025), pick(SE, null));
	}

	@Test
	void givenYearPicksThatYearWhenComplete() throws SQLException {
		assertEquals(roadmap(CS, 2025), pick(CS, 2025));
	}

	@Test
	void givenIncompleteYearPicksNewestCompleteYearBeforeIt() throws SQLException {
		assertEquals(roadmap(CS, 2025), pick(CS, 2026));
		assertEquals(roadmap(CS, 2025), pick(CS, 2030));
	}

	@Test
	void givenYearWithNoCompleteYearBeforeItPicksClosestCompleteYearAfter() throws SQLException {
		assertEquals(roadmap(CS, 2025), pick(CS, 2024));
	}

	@Test
	void majorWithNoCompleteRoadmapPicksNothing() throws SQLException {
		assertNull(pick(HISTORY, null));
		assertNull(pick(HISTORY, 2025));
	}

	private Integer pick(int majorId, Integer catalogYear) throws SQLException {
		try (Connection connection = Db.getConnection()) {
			return new RoadmapDao().findForMajor(connection, majorId, catalogYear);
		}
	}

	private int roadmap(int majorId, int catalogYear) throws SQLException {
		String sql = "SELECT roadmap_id FROM roadmaps WHERE major_id = ? AND catalog_year = ?";
		try (Connection connection = Db.getConnection();
				PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, majorId);
			statement.setInt(2, catalogYear);
			try (ResultSet rows = statement.executeQuery()) {
				rows.next();
				int roadmapId = rows.getInt("roadmap_id");
				assertTrue(completeIds.contains(roadmapId), "seed roadmap is no longer complete");
				return roadmapId;
			}
		}
	}

	private Set<Integer> ids(List<Roadmap> roadmaps) {
		Set<Integer> ids = new HashSet<>();
		for (Roadmap roadmap : roadmaps) {
			ids.add(roadmap.getRoadmapId());
		}
		assertEquals(ids.size(), roadmaps.size());
		return ids;
	}

	@Test
	void savingPlanEntryForCompletedElectiveKeepsCompletedOrder() throws SQLException {
		try (Connection connection = Db.getConnection()) {
			connection.setAutoCommit(false);
			try {
				int testStudentId = 9901;
				Integer roadmapId = new RoadmapDao().findForMajor(connection, CS, 2025);
				assumeTrue(roadmapId != null);

				try (PreparedStatement insStudent = connection.prepareStatement(
						"INSERT INTO students (student_id, email, password_hash, roadmap_id) "
						+ "VALUES (?, 'elective-order@example.test', 'unused', ?)")) {
					insStudent.setInt(1, testStudentId);
					insStudent.setInt(2, roadmapId);
					insStudent.executeUpdate();
				}

				int groupId = 0;
				int firstCourseId = 0;
				int secondCourseId = 0;
				try (PreparedStatement findPair = connection.prepareStatement(
						"SELECT eg.group_id, egc.course_id "
						+ "FROM elective_groups eg "
						+ "JOIN elective_group_courses egc ON egc.group_id = eg.group_id "
						+ "JOIN courses c ON c.course_id = egc.course_id "
						+ "WHERE eg.roadmap_id = ? "
						+ "ORDER BY eg.group_id, c.subject, CAST(c.course_number AS UNSIGNED), c.course_number, c.course_id")) {
					findPair.setInt(1, roadmapId);
					try (ResultSet rows = findPair.executeQuery()) {
						while (rows.next()) {
							int currentGroup = rows.getInt("group_id");
							int currentCourse = rows.getInt("course_id");
							if (groupId == 0) {
								groupId = currentGroup;
								firstCourseId = currentCourse;
							} else if (currentGroup == groupId && secondCourseId == 0) {
								secondCourseId = currentCourse;
								break;
							}
						}
					}
				}
				assumeTrue(groupId > 0 && firstCourseId > 0 && secondCourseId > 0);

				try (PreparedStatement insCompleted = connection.prepareStatement(
						"INSERT INTO completed (student_id, course_id, taken_and_passed) "
						+ "VALUES (?, ?, 1), (?, ?, 1)")) {
					insCompleted.setInt(1, testStudentId);
					insCompleted.setInt(2, firstCourseId);
					insCompleted.setInt(3, testStudentId);
					insCompleted.setInt(4, secondCourseId);
					insCompleted.executeUpdate();
				}

				List<String> beforeOrder = new ArrayList<>();
				for (RoadmapDao.GroupTakenCourse item : new RoadmapDao().findTakenElectivesForStudent(connection, testStudentId)) {
					if (item.groupId == groupId && item.course.isPassed()) {
						beforeOrder.add(item.course.getCode());
					}
				}

				int sessionId = 0;
				try (PreparedStatement findSession = connection.prepareStatement(
						"SELECT se.session_id FROM sessions se "
						+ "JOIN terms t ON t.term_id = se.term_id "
						+ "ORDER BY t.year DESC, FIELD(t.season, 'Winter', 'Spring', 'Summer', 'Fall') DESC, se.session_id ASC "
						+ "LIMIT 1");
						ResultSet rows = findSession.executeQuery()) {
					if (rows.next()) {
						sessionId = rows.getInt("session_id");
					}
				}
				assumeTrue(sessionId > 0);

				try (PreparedStatement insPlan = connection.prepareStatement(
						"INSERT INTO plan_entries (student_id, course_id, session_id, added_at) "
						+ "VALUES (?, ?, ?, NOW())")) {
					insPlan.setInt(1, testStudentId);
					insPlan.setInt(2, secondCourseId);
					insPlan.setInt(3, sessionId);
					insPlan.executeUpdate();
				}

				List<String> afterOrder = new ArrayList<>();
				for (RoadmapDao.GroupTakenCourse item : new RoadmapDao().findTakenElectivesForStudent(connection, testStudentId)) {
					if (item.groupId == groupId && item.course.isPassed()) {
						afterOrder.add(item.course.getCode());
					}
				}

				assertEquals(beforeOrder, afterOrder);
			} finally {
				connection.rollback();
			}
		}
	}

	private StudentProfile profile(int roadmapId) {
		return new StudentProfile(roadmapId, null, null, null, null);
	}
}

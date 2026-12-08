package com.coursecraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.coursecraft.dao.CompletedDao;
import com.coursecraft.dao.PlanEntryDao;
import com.coursecraft.dao.StudentDao;
import com.coursecraft.model.Major;
import com.coursecraft.model.PlanTerm;
import com.coursecraft.model.PlanWarning;
import com.coursecraft.util.Db;

/*
 * TranscriptService.save() is what upload and the Save button both call.
 * Upload is parsed in transcript.js, which posts the matched courses ticked and the matched major.
 * Talks to real local MySQL, needs schema.sql and seed.sql loaded first. Each test uses a new student.
 */
class TranscriptServiceTest {

	// seed courses and majors
	private static final int CS_157A = 11;
	private static final int ENGL_1B = 37;
	private static final int ENGL_2 = 66;
	private static final int CS = 1;
	private static final int SE = 2;
	private static final int HISTORY = 9; // no complete roadmap
	private static final int FIRST_SESSION = 1; // Fall 2024
	private static final int LAST_SESSION = 18; // Spring 2030

	private final TranscriptService service = new TranscriptService();
	private int studentId;

	@BeforeEach
	void createStudent() throws SQLException {
		studentId = new StudentDao().create("transcript-test-" + System.nanoTime() + "@example.com", "x")
				.getStudentId();
	}

	@AfterEach
	void deleteStudent() throws SQLException {
		try (Connection connection = Db.getConnection()) {
			run(connection, "DELETE FROM plan_entries WHERE student_id = ?");
			run(connection, "DELETE FROM completed WHERE student_id = ?");
			run(connection, "DELETE FROM students WHERE student_id = ?");
		}
	}

	@Test
	void uploadMarksCoursesAndSetsMajorToNewestCompleteYear() throws SQLException {
		String newMajor = service.save(studentId, List.of(CS_157A, ENGL_1B), Set.of(CS_157A, ENGL_1B), CS);

		assertEquals("Computer Science, BS", newMajor);
		assertEquals(Set.of(CS_157A, ENGL_1B), passed());
		assertEquals(CS, major().getMajorId());
		assertEquals(2026, catalogYear());
	}

	@Test
	void uploadOfCurrentMajorChangesNothingAboutTheMajor() throws SQLException {
		service.save(studentId, List.of(), Set.of(), CS);

		assertNull(service.save(studentId, List.of(ENGL_2), Set.of(ENGL_2), CS));
		assertEquals(CS, major().getMajorId());
		assertEquals(Set.of(ENGL_2), passed());
	}

	@Test
	void uploadOfNewMajorKeepsTheCatalogYear() throws SQLException {
		service.save(studentId, List.of(), Set.of(), CS);

		assertEquals("Software Engineering, BS", service.save(studentId, List.of(), Set.of(), SE));
		assertEquals(SE, major().getMajorId());
		assertEquals(2025, catalogYear());
	}

	@Test
	void uploadOfMajorWithNoCompleteRoadmapStillSavesCourses() throws SQLException {
		assertNull(service.save(studentId, List.of(ENGL_1B), Set.of(ENGL_1B), HISTORY));
		assertNull(major());
		assertEquals(Set.of(ENGL_1B), passed());
	}

	@Test
	void saveUntickRemovesOnlyShownPassedCourses() throws SQLException {
		service.save(studentId, List.of(CS_157A, ENGL_1B), Set.of(CS_157A, ENGL_1B), null);

		// ENGL 1B not shown keeps its row, CS 157A shown unticked loses it, ENGL 2 ticked is added
		service.save(studentId, List.of(CS_157A, ENGL_2), Set.of(ENGL_2), null);
		assertEquals(Set.of(ENGL_1B, ENGL_2), passed());
		assertNull(major());
	}

	@Test
	void saveKeepsFailedAttemptShownUnticked() throws SQLException {
		try (Connection connection = Db.getConnection();
				PreparedStatement statement = connection.prepareStatement(
						"INSERT INTO completed (student_id, course_id, taken_and_passed) VALUES (?, ?, 0)")) {
			statement.setInt(1, studentId);
			statement.setInt(2, ENGL_2);
			statement.executeUpdate();
		}

		service.save(studentId, List.of(ENGL_2), Set.of(), null);
		assertEquals(1, rowCount());
		assertEquals(Set.of(), passed());
	}

	@Test
	void saveSkipsMadeUpCourseIds() throws SQLException {
		service.save(studentId, List.of(999999, ENGL_2), Set.of(999999, ENGL_2), null);
		assertEquals(Set.of(ENGL_2), passed());
	}

	@Test
	void failedCourseSaveRollsBackTheMajorChange() throws SQLException {
		service.save(studentId, List.of(CS_157A), Set.of(CS_157A), CS);

		// fails after the major was updated and the course rows were written, in the same transaction
		CompletedDao failing = new CompletedDao() {
			@Override
			public void saveChecked(Connection connection, int id, List<Integer> shown, Set<Integer> ticked)
					throws SQLException {
				super.saveChecked(connection, id, shown, ticked);
				throw new SQLException("simulated failure");
			}
		};
		assertThrows(SQLException.class, () -> new TranscriptService(failing)
				.save(studentId, List.of(CS_157A, ENGL_1B), Set.of(ENGL_1B), SE));

		assertEquals(CS, major().getMajorId());
		assertEquals(Set.of(CS_157A), passed());
	}

	@Test
	void uploadOfPlannedCourseWarnsInUpcomingTermAndKeepsTheRow() throws SQLException {
		plan(ENGL_2, LAST_SESSION);
		assertEquals(List.of(), completedWarnings());

		service.save(studentId, List.of(ENGL_2), Set.of(ENGL_2), null);
		assertEquals(List.of("ENGL 2 is already on your completed list. Remove ENGL 2 from your plan."),
				completedWarnings());
		assertEquals(1, new PlanService().summarize(studentId).get(0).getCourses().size());
	}

	// passing a course in the term it was planned for is plan working, not a mistake
	@Test
	void passedCourseInStartedTermGetsNoWarning() throws SQLException {
		plan(ENGL_2, FIRST_SESSION);
		service.save(studentId, List.of(ENGL_2), Set.of(ENGL_2), null);
		assertEquals(List.of(), completedWarnings());
	}

	@Test
	void skippedTextNamesEachCourseOnceAndDropsOtherText() {
		assertEquals("", TranscriptService.skippedText(List.of()));
		assertEquals("", TranscriptService.skippedText(List.of("<b>hi</b>", "")));
		assertEquals("Skipped, not in the CourseCraft catalog: NUFS 16, CS 49J.",
				TranscriptService.skippedText(List.of("NUFS 16", "CS 49J", "NUFS 16", "not a course")));
	}

	@Test
	void skippedTextCountsCoursesPastTheFirstTen() {
		List<String> codes = new ArrayList<>();
		for (int i = 1; i <= 12; i++) {
			codes.add("ART " + i);
		}
		assertEquals("Skipped, not in the CourseCraft catalog: ART 1, ART 2, ART 3, ART 4, ART 5, ART 6, ART 7, "
				+ "ART 8, ART 9, ART 10 and 2 more.", TranscriptService.skippedText(codes));
	}

	private void plan(int courseId, int sessionId) throws SQLException {
		try (Connection connection = Db.getConnection()) {
			new PlanEntryDao().add(connection, studentId, courseId, sessionId);
		}
	}

	private List<String> completedWarnings() throws SQLException {
		List<PlanTerm> terms = new PlanService().summarize(studentId);
		service.addCompletedWarnings(studentId, terms);
		List<String> texts = new ArrayList<>();
		for (PlanTerm term : terms) {
			for (PlanWarning warning : term.getWarnings()) {
				if ("Already completed".equals(warning.getTitle())) {
					texts.add(warning.getText());
				}
			}
		}
		return texts;
	}

	private Major major() throws SQLException {
		return service.findMajor(studentId);
	}

	private Integer catalogYear() throws SQLException {
		try (Connection connection = Db.getConnection()) {
			return new StudentDao().findCatalogYear(connection, studentId);
		}
	}

	private Set<Integer> passed() throws SQLException {
		try (Connection connection = Db.getConnection()) {
			return new CompletedDao().findPassedIds(connection, studentId);
		}
	}

	private int rowCount() throws SQLException {
		try (Connection connection = Db.getConnection();
				PreparedStatement statement = connection.prepareStatement(
						"SELECT COUNT(*) FROM completed WHERE student_id = ?")) {
			statement.setInt(1, studentId);
			try (ResultSet rows = statement.executeQuery()) {
				rows.next();
				return rows.getInt(1);
			}
		}
	}

	private void run(Connection connection, String sql) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, studentId);
			statement.executeUpdate();
		}
	}
}

package com.coursecraft.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.coursecraft.util.Db;

class CatalogSearchTest {

	// holds seed term IDs: 7 = Fall 2026, 8 = Winter 2027, 9 = Spring 2027
	private static final int FALL_2026 = 7;
	private static final int WINTER_2027 = 8;
	private static final int SPRING_2027 = 9;

	private final CatalogSearch search = new CatalogSearch();

	@Test
	void matchesEverySeedGeAreaCodeAndKeepsCourseMatches() throws SQLException {
		try (Connection connection = openDateSafeConnection()) {
			try {
				assertEquals(List.of("ENGL 1AS"), codes(connection, SPRING_2027, "1A", false));
				assertEquals(List.of("ENGL 1AS"), codes(connection, SPRING_2027, "Area 1A", false));
				assertEquals(List.of("ENGL 1AS"), codes(connection, SPRING_2027, "GE Area 1A", false));

				// bare 1B keeps ENGL 1B alongside Area 1B courses; prefixed Area 1B returns Area 1B only
				assertEquals(List.of("COMM 41", "ENGL 1B", "ENGL 2"), codes(connection, SPRING_2027, "1B", false));
				assertEquals(List.of("COMM 41", "ENGL 2"), codes(connection, SPRING_2027, "Area 1B", false));

				assertEquals(List.of("COMM 20"), codes(connection, WINTER_2027, "1C", false));
				assertEquals(List.of("CCS 74", "COMM 40"), codes(connection, SPRING_2027, "1C", false));

				// bare 2 keeps course-number matches on both terms and adds Area 2 on Fall 2026
				assertEquals(List.of("CS 152", "MATH 30", "MATH 31", "MATH 42"), codes(connection, FALL_2026, "2", false));
				assertEquals(List.of("MATH 30", "MATH 31"), codes(connection, FALL_2026, "Area 2", false));
				assertEquals(List.of("ANTH 12", "ENGL 2", "METR 112", "SOCI 162"), codes(connection, SPRING_2027, "2", false));

				assertEquals(List.of("ARTH 15", "RTVF 10"), codes(connection, SPRING_2027, "3A", false));
				assertEquals(List.of("ENGL 1B", "PHIL 61"), codes(connection, SPRING_2027, "3B", false));
				assertEquals(List.of("ENGL 1B", "PHIL 61"), codes(connection, SPRING_2027, "area 3b", false));
				assertEquals(List.of("ENGL 1B", "PHIL 61"), codes(connection, SPRING_2027, "GE 3B", false));

				assertEquals(List.of("CCS 74", "COMM 40", "COMM 41", "CS 146", "GEOL 4L", "PSYC 1", "SOCI 1"),
						codes(connection, SPRING_2027, "4", false));
				assertEquals(List.of("PSYC 1", "SOCI 1"), codes(connection, SPRING_2027, "Area 4", false));

				assertEquals(List.of("PHYS 50", "PHYS 50"), codes(connection, FALL_2026, "5A", false));
				assertEquals(List.of("ASTR 10", "METR 10"), codes(connection, SPRING_2027, "5A", false));
				assertEquals(List.of("ANTH 12"), codes(connection, SPRING_2027, "5B", false));
				assertEquals(List.of("PHYS 50", "PHYS 50"), codes(connection, FALL_2026, "5C", false));
				assertEquals(List.of("ASTR 11L", "CHEM 5", "GEOL 4L"), codes(connection, SPRING_2027, "5C", false));

				assertEquals(List.of("CCS 1", "NAIS 1"), codes(connection, SPRING_2027, "Area 6", false));
				assertTrue(codes(connection, SPRING_2027, "6", false).containsAll(List.of("CCS 1", "NAIS 1", "CS 146")));
				assertEquals(List.of("METR 112"), codes(connection, SPRING_2027, "UD2/5", false));
				assertEquals(List.of("ANTH 115", "CMPE 198"), codes(connection, SPRING_2027, "UD3", false));
				assertEquals(List.of("PHIL 186", "SOCI 162"), codes(connection, SPRING_2027, "UD4", false));
			} finally {
				connection.rollback();
			}
		}
	}

	@Test
	void matchesEverySeedGeAreaNameAndPrefixedName() throws SQLException {
		try (Connection connection = openDateSafeConnection()) {
			try {
				assertEquals(List.of("ENGL 1AS"), codes(connection, SPRING_2027, "Written Communication", false));
				assertEquals(List.of("COMM 41", "ENGL 2"), codes(connection, SPRING_2027, "Critical Thinking and Writing", false));
				assertEquals(List.of("CCS 74", "COMM 40"), codes(connection, SPRING_2027, "Oral Communication", false));
				assertEquals(List.of("MATH 30", "MATH 31"), codes(connection, FALL_2026, "Quantitative Reasoning", false));
				assertEquals(List.of("ARTH 15", "RTVF 10"), codes(connection, SPRING_2027, "Arts", false));
				assertEquals(List.of("ENGL 1B", "PHIL 61"), codes(connection, SPRING_2027, "Humanities", false));
				assertEquals(List.of("PSYC 1", "SOCI 1"), codes(connection, SPRING_2027, "Social and Behavioral Sciences", false));
				assertEquals(List.of("ASTR 10", "METR 10"), codes(connection, SPRING_2027, "Physical Science", false));
				assertEquals(List.of("ANTH 12"), codes(connection, SPRING_2027, "Life Science", false));
				assertEquals(List.of("ASTR 11L", "CHEM 5", "GEOL 4L"), codes(connection, SPRING_2027, "Laboratory", false));
				assertEquals(List.of("CCS 1", "NAIS 1"), codes(connection, SPRING_2027, "Ethnic Studies", false));
				assertEquals(List.of("METR 112"), codes(connection, SPRING_2027, "Earth, Environment, and Sustainability", false));
				assertEquals(List.of("METR 112"), codes(connection, SPRING_2027, "GE Sustainability", false));
				assertEquals(List.of("ANTH 115", "CMPE 198"), codes(connection, SPRING_2027, "Cultures and Global Understanding", false));
				assertEquals(List.of("PHIL 186", "SOCI 162"), codes(connection, SPRING_2027, "Self, Society, and Equality in the U.S.", false));
			} finally {
				connection.rollback();
			}
		}
	}

	@Test
	void keepsSubjectFragmentAndRegularCourseSearchesExact() throws SQLException {
		try (Connection connection = openDateSafeConnection()) {
			try {
				String[] queries = {
					"", "CS", "CS 146", "ENGL 1B", "Algorithms",
					"PHYS", "COMM", "SOCI", "ARTH", "Art", "and", "the", "a%b"
				};
				int[] terms = { FALL_2026, SPRING_2027 };
				for (int termId : terms) {
					for (String query : queries) {
						assertEquals(courseOnlyCodes(connection, termId, query), codes(connection, termId, query, false),
								"term=" + termId + " q=" + query);
					}
				}
			} finally {
				connection.rollback();
			}
		}
	}

	@Test
	void appliesOpenSeatsOnlyAndAvoidsDuplicateMultiGeSections() throws SQLException {
		try (Connection connection = openDateSafeConnection()) {
			try {
				// sets latest snapshot on PHIL 61 (section 42, Area 3B) to 0 open seats
				String fullSnap = "INSERT INTO enrollment_snapshots "
						+ "(section_id, captured_at, seat_capacity, enrolled_count, open_seats, waitlist_count) "
						+ "VALUES (42, '2026-10-01 08:00:00', 40, 40, 0, 2)";
				try (PreparedStatement statement = connection.prepareStatement(fullSnap)) {
					statement.executeUpdate();
				}
				assertEquals(List.of("ENGL 1B", "PHIL 61"), codes(connection, SPRING_2027, "3B", false));
				assertEquals(List.of("ENGL 1B"), codes(connection, SPRING_2027, "3B", true));

				// course 50 (CMPE 195A) belongs to GE sequence covering both UD3 and UD4
				String seqSection = "INSERT INTO sections (course_id, session_id, class_number, section_code, "
						+ "mode_of_instruction, type, status) VALUES (50, 11, 99195, '01', 'In Person', 'LEC', 'Active')";
				try (PreparedStatement statement = connection.prepareStatement(seqSection)) {
					statement.executeUpdate();
				}
				assertEquals(List.of("ANTH 115", "CMPE 195A", "CMPE 198"), codes(connection, SPRING_2027, "UD3", false));
				assertEquals(List.of("CMPE 195A", "PHIL 186", "SOCI 162"), codes(connection, SPRING_2027, "UD4", false));

				// confirms multi-area GE match ("GE Science" hits 5A and 5B) returns CMPE 195A section once
				try (PreparedStatement statement = connection.prepareStatement(
						"INSERT INTO ge_sequence_areas (sequence_id, ge_area_code) VALUES (1, '5A'), (1, '5B')")) {
					statement.executeUpdate();
				}
				List<String[]> rows = search.findSections(connection, SPRING_2027, "GE Science", false);
				Set<String> uniqueSectionIds = new HashSet<>();
				int cmpe195aCount = 0;
				for (String[] row : rows) {
					uniqueSectionIds.add(row[9]);
					if ("CMPE 195A".equals(row[0])) {
						cmpe195aCount++;
					}
				}
				assertEquals(1, cmpe195aCount);
				assertEquals(uniqueSectionIds.size(), rows.size());
			} finally {
				connection.rollback();
			}
		}
	}

	// shifts seed sessions 9, 10, 11 past CURDATE() inside rolled-back transaction so tests never expire
	private Connection openDateSafeConnection() throws SQLException {
		Connection connection = Db.getConnection();
		connection.setAutoCommit(false);
		String sql = "UPDATE sessions SET end_date = DATE_ADD(CURDATE(), INTERVAL 60 DAY) WHERE session_id IN (9, 10, 11)";
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.executeUpdate();
		}
		return connection;
	}

	private List<String> codes(Connection connection, int termId, String query, boolean openOnly) throws SQLException {
		List<String> list = new ArrayList<>();
		for (String[] row : search.findSections(connection, termId, query, openOnly)) {
			list.add(row[0]);
		}
		return list;
	}

	// runs pre-GE course code and title search to verify regular queries match baseline rows
	private List<String> courseOnlyCodes(Connection connection, int termId, String query) throws SQLException {
		StringBuilder sql = new StringBuilder(
				"SELECT CONCAT(c.subject, ' ', c.course_number) AS code "
				+ "FROM courses c "
				+ "JOIN sections s ON c.course_id = s.course_id "
				+ "JOIN sessions se ON se.session_id = s.session_id "
				+ "WHERE se.term_id = ? AND se.end_date >= CURDATE() AND s.status = 'Active'");
		String trimmed = query.trim();
		if (!trimmed.isEmpty()) {
			sql.append(" AND (CONCAT(c.subject, ' ', c.course_number) LIKE ? OR c.title LIKE ?)");
		}
		sql.append(" ORDER BY c.subject, CAST(c.course_number AS UNSIGNED), c.course_number, s.section_code");

		List<String> list = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql.toString())) {
			statement.setInt(1, termId);
			if (!trimmed.isEmpty()) {
				String like = "%" + trimmed + "%";
				statement.setString(2, like);
				statement.setString(3, like);
			}
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					list.add(rs.getString("code"));
				}
			}
		}
		return list;
	}
}

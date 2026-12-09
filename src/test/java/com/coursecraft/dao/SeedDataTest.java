package com.coursecraft.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;

import com.coursecraft.util.Db;
import com.coursecraft.util.Passwords;

/*
 * Reads sql/seed.sql as plain text and checks seed integrity rules against MySQL.
 * Run from repo root (Eclipse does this by default).
 * Every sample student should sign in with password123.
 */
class SeedDataTest {

	private List<String> hashes;

	// pulls every bcrypt hash ('$2a$...') out of seed file before each test
	@BeforeEach
	void readHashesFromSeedFile() throws IOException {
		String seed = Files.readString(Path.of("sql", "seed.sql"));

		hashes = new ArrayList<>();
		Matcher matcher = Pattern.compile("'(\\$2a\\$[^']*)'").matcher(seed);
		while (matcher.find()) {
			hashes.add(matcher.group(1));
		}
	}

	@Test
	void seedFileHasPasswordHashes() {
		assertFalse(hashes.isEmpty(), "no bcrypt hashes found in seed.sql");
	}

	// bcrypt hash is always 60 chars, extra char (like hidden \r) breaks login
	@Test
	void everyHashIsSixtyCharacters() {
		for (String hash : hashes) {
			assertEquals(60, hash.length(), "wrong length: " + hash);
		}
	}

	@Test
	void everyHashMatchesDemoPassword() {
		for (String hash : hashes) {
			assertTrue(BCrypt.checkpw("password123", hash), "does not match password123: " + hash);
		}
	}

	// login's dummy hash uses app cost, seed hashes must match or timing leaks again
	@Test
	void everyHashUsesAppCost() {
		String expectedStart = String.format("$2a$%02d$", Passwords.BCRYPT_COST);
		for (String hash : hashes) {
			assertTrue(hash.startsWith(expectedStart), "different cost: " + hash);
		}
	}

	// transcript GE rows, roadmap GE status, and plan GE picks need courses in every area.
	// SJSU lists only two Area 1A courses (ENGL 1A, ENGL 1AS), every other area needs three.
	// Engineering capstone courses have no area of their own, they count only as GE sequence.
	@Test
	void everyGeAreaHasEnoughCourses() throws IOException {
		String seed = Files.readString(Path.of("sql", "seed.sql"));

		Map<String, Integer> counts = new TreeMap<>();
		Matcher areas = Pattern.compile("^\\s*\\('([^']+)',\\s*'[^']+',\\s*\\d+\\)", Pattern.MULTILINE)
				.matcher(insertBlock(seed, "ge_areas"));
		while (areas.find()) {
			counts.put(areas.group(1), 0);
		}
		assertFalse(counts.isEmpty(), "no GE areas found in seed.sql");

		Map<Integer, String> courseAreas = readCourseAreas(seed);
		for (String area : courseAreas.values()) {
			if (area != null) {
				assertTrue(counts.containsKey(area), "course has unknown GE area: " + area);
				counts.put(area, counts.get(area) + 1);
			}
		}

		for (Map.Entry<String, Integer> entry : counts.entrySet()) {
			int needed = 3;
			if (entry.getKey().equals("1A")) {
				needed = 2;
			}
			assertTrue(entry.getValue() >= needed,
					"GE area " + entry.getKey() + " has " + entry.getValue() + " courses, needs " + needed);
		}
	}

	// GE sequence course meets its areas only with rest of sequence, so it must have no GE area of its own
	@Test
	void geSequenceCoursesHaveNoAreaOfTheirOwn() throws IOException {
		String seed = Files.readString(Path.of("sql", "seed.sql"));
		Map<Integer, String> courseAreas = readCourseAreas(seed);

		Matcher rows = Pattern.compile("\\((\\d+),\\s*(\\d+)\\)").matcher(insertBlock(seed, "ge_sequence_courses"));
		int found = 0;
		while (rows.find()) {
			int courseId = Integer.parseInt(rows.group(2));
			assertTrue(courseAreas.containsKey(courseId), "GE sequence lists unknown course " + courseId);
			assertEquals(null, courseAreas.get(courseId), "GE sequence course " + courseId + " has its own GE area");
			found++;
		}
		assertTrue(found > 0, "no GE sequence courses found in seed.sql");
	}

	// course ID -> ge_area_code (null for NULL), courses row starts (id, 'subject', 'number', and ends with area
	private static Map<Integer, String> readCourseAreas(String seed) {
		Map<Integer, String> areas = new TreeMap<>();
		Matcher courses = Pattern.compile(
				"^\\s*\\((\\d+),\\s*'[^']+',\\s*'[^']+',.*,\\s*(?:NULL|'([^']+)')\\)[,;]", Pattern.MULTILINE)
				.matcher(insertBlock(seed, "courses"));
		while (courses.find()) {
			areas.put(Integer.parseInt(courses.group(1)), courses.group(2));
		}
		return areas;
	}

	// text of one INSERT INTO table statement, up to its closing semicolon
	private static String insertBlock(String seed, String table) {
		int start = seed.indexOf("INSERT INTO " + table + " ");
		assertTrue(start >= 0, "no INSERT INTO " + table + " in seed.sql");
		return seed.substring(start, seed.indexOf(";", start) + 1);
	}

	// same password but own salt each, so no two hashes should be equal
	@Test
	void everyHashIsDifferent() {
		Set<String> unique = new HashSet<>(hashes);
		assertEquals(hashes.size(), unique.size());
	}

	// slot units of a group must add up to its min_units when min_units is set
	@Test
	void electiveSlotUnitsMatchGroupMinUnits() throws SQLException {
		String sql = "SELECT eg.group_id, eg.name, eg.min_units, COALESCE(SUM(es.units), 0) AS slot_units "
				+ "FROM elective_groups eg "
				+ "LEFT JOIN elective_slots es ON es.group_id = eg.group_id "
				+ "WHERE eg.min_units IS NOT NULL "
				+ "GROUP BY eg.group_id, eg.name, eg.min_units "
				+ "HAVING ABS(eg.min_units - COALESCE(SUM(es.units), 0)) > 0.001";

		try (Connection connection = Db.getConnection();
				PreparedStatement stmt = connection.prepareStatement(sql);
				ResultSet rs = stmt.executeQuery()) {
			assertFalse(rs.next(), "Found elective group where slot units do not equal min_units");
		}
	}

	// no course is both required and in an elective group of the same roadmap
	@Test
	void noCourseBothRequiredAndInElectiveGroupOfSameRoadmap() throws SQLException {
		String sql = "SELECT rc.roadmap_id, rc.course_id, eg.group_id "
				+ "FROM requires_course rc "
				+ "JOIN elective_groups eg ON eg.roadmap_id = rc.roadmap_id "
				+ "JOIN elective_group_courses egc ON egc.group_id = eg.group_id AND egc.course_id = rc.course_id";

		try (Connection connection = Db.getConnection();
				PreparedStatement stmt = connection.prepareStatement(sql);
				ResultSet rs = stmt.executeQuery()) {
			assertFalse(rs.next(), "Found course both required and in an elective group on same roadmap");
		}
	}

	@Test
	void everyStudentRoadmapHasRequiredCoursesAndGeAreas() throws SQLException {
		String sql = "SELECT s.email, r.roadmap_id, "
				+ "       EXISTS (SELECT 1 FROM requires_course rc WHERE rc.roadmap_id = r.roadmap_id) AS has_courses, "
				+ "       EXISTS (SELECT 1 FROM requires_ge_area rga WHERE rga.roadmap_id = r.roadmap_id) AS has_ge "
				+ "FROM students s "
				+ "JOIN roadmaps r ON r.roadmap_id = s.roadmap_id "
				+ "WHERE s.roadmap_id IS NOT NULL "
				+ "ORDER BY s.student_id";

		try (Connection connection = Db.getConnection();
				PreparedStatement stmt = connection.prepareStatement(sql);
				ResultSet rs = stmt.executeQuery()) {
			int checked = 0;
			while (rs.next()) {
				checked++;
				String email = rs.getString("email");
				int roadmapId = rs.getInt("roadmap_id");
				assertTrue(rs.getBoolean("has_courses"),
						"Roadmap " + roadmapId + " for " + email + " is missing requires_course rows");
				assertTrue(rs.getBoolean("has_ge"),
						"Roadmap " + roadmapId + " for " + email + " is missing requires_ge_area rows");
			}
			assertTrue(checked > 0, "Expected seeded students with roadmaps");
		}
	}

	// student who passed calculus may have skipped MATH 19, so higher math must open the same courses.
	// MATH 30 is left out, it cannot be its own prerequisite.
	@Test
	void groupsAcceptingMath19AlsoAcceptHigherMath() throws SQLException {
		String sql = "SELECT pg.group_id, c.subject, c.course_number, pg.catalog_year, "
				+ "       (SELECT COUNT(*) FROM counts_towards ct "
				+ "        JOIN courses o ON o.course_id = ct.course_id "
				+ "        WHERE ct.group_id = pg.group_id AND o.subject = 'MATH' "
				+ "          AND o.course_number IN ('30', '31', '32')) AS higher_math "
				+ "FROM prerequisite_groups pg "
				+ "JOIN courses c ON c.course_id = pg.course_id "
				+ "JOIN counts_towards ct19 ON ct19.group_id = pg.group_id "
				+ "JOIN courses m19 ON m19.course_id = ct19.course_id "
				+ "                AND m19.subject = 'MATH' AND m19.course_number = '19' "
				+ "WHERE NOT (c.subject = 'MATH' AND c.course_number = '30') "
				+ "ORDER BY pg.group_id";

		int checked = 0;
		List<String> missing = new ArrayList<>();
		try (Connection connection = Db.getConnection();
				PreparedStatement stmt = connection.prepareStatement(sql);
				ResultSet rs = stmt.executeQuery()) {
			while (rs.next()) {
				checked++;
				if (rs.getInt("higher_math") != 3) {
					missing.add("group " + rs.getInt("group_id") + " " + rs.getString("subject") + " "
							+ rs.getString("course_number") + " (" + rs.getInt("catalog_year") + ")");
				}
			}
		}
		assertTrue(checked > 0, "Expected groups that accept MATH 19");
		assertTrue(missing.isEmpty(), "Groups that accept MATH 19 but not all of MATH 30, 31 and 32: " + missing);
	}

	// course with 2025 rules but none at or before student's catalog year would show no prerequisites at all
	@Test
	void coursesWith2025PrerequisitesHaveRulesForEarlierStudentYears() throws SQLException {
		String sql = "SELECT c.subject, c.course_number, years.catalog_year "
				+ "FROM (SELECT DISTINCT r.catalog_year FROM students s "
				+ "      JOIN roadmaps r ON r.roadmap_id = s.roadmap_id WHERE r.catalog_year < 2025) years "
				+ "CROSS JOIN courses c "
				+ "WHERE EXISTS (SELECT 1 FROM prerequisite_groups pg "
				+ "              WHERE pg.course_id = c.course_id AND pg.catalog_year = 2025) "
				+ "AND NOT EXISTS (SELECT 1 FROM prerequisite_groups pg "
				+ "                WHERE pg.course_id = c.course_id AND pg.catalog_year <= years.catalog_year) "
				+ "ORDER BY years.catalog_year, c.course_id";

		List<String> missing = new ArrayList<>();
		try (Connection connection = Db.getConnection();
				PreparedStatement stmt = connection.prepareStatement(sql);
				ResultSet rs = stmt.executeQuery()) {
			while (rs.next()) {
				missing.add(rs.getString("subject") + " " + rs.getString("course_number")
						+ " (" + rs.getInt("catalog_year") + ")");
			}
		}
		assertTrue(missing.isEmpty(), "Courses with no prerequisite rules for a student's catalog year: " + missing);
	}

	@Test
	void everySeededCourseHasDescription() throws SQLException {
		String sql = "SELECT subject, course_number FROM courses WHERE description IS NULL OR TRIM(description) = '' ORDER BY course_id";
		List<String> missing = new ArrayList<>();
		try (Connection connection = Db.getConnection();
				PreparedStatement stmt = connection.prepareStatement(sql);
				ResultSet rs = stmt.executeQuery()) {
			while (rs.next()) {
				missing.add(rs.getString("subject") + " " + rs.getString("course_number"));
			}
		}
		assertTrue(missing.isEmpty(), "Courses with NULL or blank description: " + missing);
	}
}

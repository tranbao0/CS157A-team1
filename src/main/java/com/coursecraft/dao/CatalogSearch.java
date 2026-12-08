package com.coursecraft.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// queries active catalog sections and builds GE-aware search filter
public class CatalogSearch {

	// checks if courses alias c satisfies ge_areas alias g: direct ge_area_code,
	// 4-unit 5A/5B lab credit for 5C, or GE sequence area
	private static final String COURSE_MEETS_GE =
			"(c.ge_area_code = g.code"
			+ " OR (g.code = '5C' AND c.ge_area_code IN ('5A', '5B') AND c.units >= 4.0)"
			+ " OR EXISTS (SELECT 1 FROM ge_sequence_courses gsc"
			+ "            JOIN ge_sequence_areas gsa ON gsa.sequence_id = gsc.sequence_id"
			+ "            WHERE gsc.course_id = c.course_id AND gsa.ge_area_code = g.code))";

	// loads active sections for one term with optional search text and open-seats filter
	public List<String[]> findSections(Connection connection, int termId, String query, boolean openOnly)
			throws SQLException {
		List<String[]> rows = new ArrayList<>();
		if (termId == 0) {
			return rows;
		}

		StringBuilder sql = new StringBuilder(
				"SELECT c.course_id, s.section_id, s.session_id, s.class_number, c.subject, c.course_number, s.section_code, "
				+ "       c.title, c.units, s.mode_of_instruction, s.type, "
				+ "       (SELECT e.open_seats FROM enrollment_snapshots e "
				+ "        WHERE e.section_id = s.section_id "
				+ "        ORDER BY e.captured_at DESC LIMIT 1) AS open_seats, "
				+ "       (SELECT b.risk_level FROM bottleneck_scores b "
				+ "        WHERE b.course_id = c.course_id AND b.term_id = se.term_id "
				+ "          AND EXISTS (SELECT 1 FROM sections s2 "
				+ "                      JOIN sessions se2 ON se2.session_id = s2.session_id "
				+ "                      JOIN enrollment_snapshots es2 ON es2.section_id = s2.section_id "
				+ "                      WHERE s2.course_id = b.course_id "
				+ "                        AND se2.term_id = b.term_id "
				+ "                        AND s2.status = 'Active') "
				+ "        ORDER BY b.computed_at DESC, b.score_id DESC LIMIT 1) AS risk_level "
				+ "FROM courses c "
				+ "JOIN sections s ON c.course_id = s.course_id "
				+ "JOIN sessions se ON se.session_id = s.session_id "
				+ "WHERE se.term_id = ? AND se.end_date >= CURDATE() AND s.status = 'Active'");

		List<Object> params = new ArrayList<>();
		params.add(termId);
		appendFilter(connection, query, sql, params);

		if (openOnly) {
			sql.append(" HAVING open_seats > 0");
		}
		sql.append(" ORDER BY c.subject, CAST(c.course_number AS UNSIGNED), c.course_number, s.section_code");

		try (PreparedStatement statement = connection.prepareStatement(sql.toString())) {
			for (int i = 0; i < params.size(); i++) {
				statement.setObject(i + 1, params.get(i));
			}
			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					rows.add(new String[] {
						result.getString("subject") + " " + result.getString("course_number"),
						result.getString("section_code"),
						String.valueOf(result.getInt("class_number")),
						result.getString("title"),
						String.valueOf(result.getDouble("units")),
						result.getString("mode_of_instruction"),
						result.getString("type"),
						result.getString("open_seats"),
						String.valueOf(result.getInt("course_id")),
						String.valueOf(result.getInt("section_id")),
						result.getString("risk_level"),
						String.valueOf(result.getInt("session_id"))
					});
				}
			}
		}
		return rows;
	}

	// trims and collapses whitespace so prefix and name checks stay consistent
	static String normalize(String query) {
		if (query == null) {
			return "";
		}
		return query.trim().replaceAll("\\s+", " ");
	}

	// removes optional leading "GE Area", "Area", or "GE" label before GE code or name
	public static String stripGePrefix(String query) {
		String normalized = normalize(query);
		String upper = normalized.toUpperCase(Locale.ROOT);
		if (upper.startsWith("GE AREA ")) {
			return normalized.substring(8).trim();
		}
		if (upper.startsWith("AREA ")) {
			return normalized.substring(5).trim();
		}
		if (upper.startsWith("GE ")) {
			return normalized.substring(3).trim();
		}
		return normalized;
	}

	/*
	   Checks if query matches whole words inside areaName (case-insensitive, min 4 chars).
	   Unprefixed queries match only at start of areaName or as multi-word phrase, so short
	   fragments like "and" or "Art" and single title words never pull in unrelated GE areas.
	 */
	static boolean matchesGeName(String query, String areaName, boolean hasPrefix) {
		String q = query.toLowerCase(Locale.ROOT);
		if (q.length() < 4) {
			return false;
		}
		String name = areaName.toLowerCase(Locale.ROOT);
		int from = 0;
		while (true) {
			int index = name.indexOf(q, from);
			if (index < 0) {
				return false;
			}
			boolean startOk = index == 0 || !Character.isLetterOrDigit(name.charAt(index - 1));
			int end = index + q.length();
			boolean endOk = end == name.length() || !Character.isLetterOrDigit(name.charAt(end));
			if (startOk && endOk) {
				if (index == 0 || hasPrefix || q.contains(" ")) {
					return true;
				}
			}
			from = index + 1;
		}
	}

	// checks if text matches any subject code in courses table (case-insensitive)
	private boolean isSubjectCode(Connection connection, String text) throws SQLException {
		String sql = "SELECT 1 FROM courses WHERE LOWER(subject) = LOWER(?) LIMIT 1";
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setString(1, text);
			try (ResultSet rs = statement.executeQuery()) {
				return rs.next();
			}
		}
	}

	// resolves GE area codes matching query by exact code or whole-word area name
	List<String> findMatchingGeCodes(Connection connection, String query) throws SQLException {
		String normalized = normalize(query);
		if (normalized.isEmpty()) {
			return List.of();
		}
		String stripped = stripGePrefix(normalized);
		boolean hasPrefix = !stripped.equals(normalized);

		List<String[]> areas = new ArrayList<>();
		String sql = "SELECT code, name FROM ge_areas ORDER BY code";
		try (PreparedStatement statement = connection.prepareStatement(sql);
				ResultSet rs = statement.executeQuery()) {
			while (rs.next()) {
				areas.add(new String[] { rs.getString("code"), rs.getString("name") });
			}
		}

		for (String[] area : areas) {
			if (area[0].equalsIgnoreCase(stripped)) {
				return List.of(area[0]);
			}
		}

		if (!hasPrefix && isSubjectCode(connection, normalized)) {
			return List.of();
		}

		List<String> matched = new ArrayList<>();
		for (String[] area : areas) {
			if (matchesGeName(stripped, area[1], hasPrefix)) {
				matched.add(area[0]);
			}
		}
		return matched;
	}

	/*
	   Appends WHERE condition and bound parameters for catalog search text.
	   Always keeps course code and title LIKE match so GE lookup only adds matching
	   GE courses via EXISTS without hiding course rows or duplicating sections.
	 */
	public void appendFilter(Connection connection, String query, StringBuilder sql, List<Object> params)
			throws SQLException {
		if (query == null) {
			return;
		}
		String trimmed = query.trim();
		if (trimmed.isEmpty()) {
			return;
		}

		String like = "%" + trimmed + "%";
		List<String> geCodes = findMatchingGeCodes(connection, trimmed);
		if (geCodes.isEmpty()) {
			sql.append(" AND (CONCAT(c.subject, ' ', c.course_number) LIKE ?"
					+ " OR c.title LIKE ?)");
			params.add(like);
			params.add(like);
			return;
		}

		StringBuilder placeholders = new StringBuilder();
		for (int i = 0; i < geCodes.size(); i++) {
			if (i > 0) {
				placeholders.append(", ");
			}
			placeholders.append("?");
		}
		sql.append(" AND (CONCAT(c.subject, ' ', c.course_number) LIKE ?"
				+ " OR c.title LIKE ?"
				+ " OR EXISTS (SELECT 1 FROM ge_areas g WHERE g.code IN (" + placeholders + ") AND " + COURSE_MEETS_GE + "))");
		params.add(like);
		params.add(like);
		params.addAll(geCodes);
	}
}

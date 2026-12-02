package com.coursecraft.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import com.coursecraft.model.BottleneckScore;

// SQL for bottleneck_scores table lives here
public class BottleneckScoreDao {

	// finds newest current bottleneck score for a course in one term,
	// null when not scored or when no active section has a snapshot in that term
	public BottleneckScore findCurrentScore(Connection connection, int courseId, int termId) throws SQLException {
		String sql = "SELECT b.risk_level, b.waitlist_count, b.total_capacity, "
				+ "       b.section_count, b.dependent_course_count "
				+ "FROM bottleneck_scores b "
				+ "WHERE b.course_id = ? AND b.term_id = ? "
				+ "  AND EXISTS (SELECT 1 FROM sections s "
				+ "              JOIN sessions se ON se.session_id = s.session_id "
				+ "              JOIN enrollment_snapshots es ON es.section_id = s.section_id "
				+ "              WHERE s.course_id = b.course_id "
				+ "                AND se.term_id = b.term_id "
				+ "                AND s.status = 'Active') "
				+ "ORDER BY b.computed_at DESC, b.score_id DESC LIMIT 1";
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, courseId);
			statement.setInt(2, termId);
			try (ResultSet rs = statement.executeQuery()) {
				if (!rs.next()) {
					return null;
				}
				return new BottleneckScore(
						rs.getString("risk_level"),
						rs.getInt("waitlist_count"),
						rs.getInt("total_capacity"),
						rs.getInt("section_count"),
						rs.getInt("dependent_course_count"));
			}
		}
	}

	// finds newest current risk level ("Low", "Medium", "High") of course in one term,
	// null when not scored or when no active section has a snapshot in that term
	public String findRiskLevel(Connection connection, int courseId, int termId) throws SQLException {
		BottleneckScore current = findCurrentScore(connection, courseId, termId);
		if (current == null) {
			return null;
		}
		return current.getRiskLevel();
	}

	// newest current risk per course across terms that still have an active section with a snapshot
	public Map<Integer, String> findNewestRisks(Connection connection) throws SQLException {
		String sql = "SELECT course_id, risk_level FROM ("
				+ "SELECT b.course_id, b.risk_level, ROW_NUMBER() OVER (PARTITION BY b.course_id "
				+ "ORDER BY b.computed_at DESC, "
				+ "(t.year * 10 + FIELD(t.season, 'Winter', 'Spring', 'Summer', 'Fall')) DESC, "
				+ "b.score_id DESC) AS risk_rank "
				+ "FROM bottleneck_scores b "
				+ "JOIN terms t ON t.term_id = b.term_id "
				+ "WHERE EXISTS (SELECT 1 FROM sections s "
				+ "              JOIN sessions se ON se.session_id = s.session_id "
				+ "              JOIN enrollment_snapshots es ON es.section_id = s.section_id "
				+ "              WHERE s.course_id = b.course_id "
				+ "                AND se.term_id = b.term_id "
				+ "                AND s.status = 'Active')"
				+ ") ranked WHERE risk_rank = 1";
		Map<Integer, String> risks = new HashMap<>();
		try (PreparedStatement statement = connection.prepareStatement(sql);
				ResultSet rs = statement.executeQuery()) {
			while (rs.next()) {
				risks.put(rs.getInt("course_id"), rs.getString("risk_level"));
			}
		}
		return risks;
	}

	/*
	 * Appends a fresh set of bottleneck scores for every course with an active section
	 * and enrollment snapshot in the given term. Keeps score history (computed_at = NOW()).
	 * Caller owns the transaction so a failure rolls back the section/snapshot save too.
	 */
	public int recomputeForTerm(Connection connection, int termId) throws SQLException {
		String sql = "INSERT INTO bottleneck_scores ("
				+ "    course_id, term_id, computed_at,"
				+ "    waitlist_count, total_capacity, section_count,"
				+ "    dependent_course_count, risk_level, score"
				+ ") "
				+ "SELECT "
				+ "    BaseStats.course_id,"
				+ "    BaseStats.term_id,"
				+ "    (SELECT CASE WHEN MAX(b2.computed_at) IS NOT NULL AND MAX(b2.computed_at) >= NOW() "
				+ "                 THEN DATE_ADD(MAX(b2.computed_at), INTERVAL 1 SECOND) "
				+ "                 ELSE NOW() END "
				+ "     FROM bottleneck_scores b2 WHERE b2.term_id = BaseStats.term_id) AS computed_at,"
				+ "    BaseStats.waitlist_count,"
				+ "    BaseStats.total_capacity,"
				+ "    BaseStats.section_count,"
				+ "    BaseStats.dependent_course_count,"
				+ "    CASE "
				+ "        WHEN (BaseStats.total_capacity > 0 AND (BaseStats.waitlist_count * 1.0 / BaseStats.total_capacity) > 0.15) "
				+ "             OR BaseStats.dependent_course_count > 4 THEN 'High' "
				+ "        WHEN (BaseStats.total_capacity > 0 AND (BaseStats.waitlist_count * 1.0 / BaseStats.total_capacity) > 0) "
				+ "             OR BaseStats.dependent_course_count > 2 THEN 'Medium' "
				+ "        ELSE 'Low' "
				+ "    END AS risk_level,"
				+ "    (CASE WHEN BaseStats.total_capacity > 0 "
				+ "          THEN (BaseStats.waitlist_count * 1.0 / BaseStats.total_capacity) * 0.7 "
				+ "          ELSE 0 END) + (BaseStats.dependent_course_count * 0.1) AS score "
				+ "FROM ("
				+ "    SELECT "
				+ "        c.course_id,"
				+ "        sess.term_id,"
				+ "        SUM(es.waitlist_count) AS waitlist_count,"
				+ "        SUM(es.seat_capacity) AS total_capacity,"
				+ "        COUNT(DISTINCT s.section_id) AS section_count,"
				+ "        (SELECT COUNT(DISTINCT pg.course_id) "
				+ "         FROM counts_towards ct "
				+ "         JOIN prerequisite_groups pg ON ct.group_id = pg.group_id "
				+ "         WHERE ct.course_id = c.course_id "
				+ "           AND pg.catalog_year = (SELECT MAX(pg2.catalog_year) "
				+ "                                  FROM prerequisite_groups pg2 "
				+ "                                  WHERE pg2.course_id = pg.course_id)) AS dependent_course_count "
				+ "    FROM courses c "
				+ "    JOIN sections s ON c.course_id = s.course_id "
				+ "    JOIN sessions sess ON s.session_id = sess.session_id "
				+ "    JOIN enrollment_snapshots es ON s.section_id = es.section_id "
				+ "    JOIN (SELECT section_id, MAX(captured_at) AS max_time "
				+ "          FROM enrollment_snapshots GROUP BY section_id) latest "
				+ "      ON es.section_id = latest.section_id AND es.captured_at = latest.max_time "
				+ "    WHERE sess.term_id = ? "
				+ "      AND s.status = 'Active' "
				+ "    GROUP BY c.course_id, sess.term_id"
				+ ") BaseStats";
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, termId);
			return statement.executeUpdate();
		}
	}
}
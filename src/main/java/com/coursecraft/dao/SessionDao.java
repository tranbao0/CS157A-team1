package com.coursecraft.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;

import com.coursecraft.model.SessionInfo;

// SQL for sessions table lives here, servlets just call these methods
public class SessionDao {

	// A session remains available for planning through its last day.
	public boolean isOpenForPlanning(Connection connection, int sessionId) throws SQLException {
		String sql = "SELECT 1 FROM sessions WHERE session_id = ? AND end_date >= CURDATE()";
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, sessionId);
			try (ResultSet rs = statement.executeQuery()) {
				return rs.next();
			}
		}
	}

	// Reads the target term of every session still open for planning in one query.
	public Map<Integer, Integer> findOpenTermOrders(Connection connection) throws SQLException {
		Map<Integer, Integer> terms = new HashMap<>();
		String sql = "SELECT se.session_id, t.year * 10 + FIELD(t.season, 'Winter', 'Spring', 'Summer', 'Fall') AS term_order "
				+ "FROM sessions se JOIN terms t ON t.term_id = se.term_id WHERE se.end_date >= CURDATE()";
		try (PreparedStatement statement = connection.prepareStatement(sql);
				ResultSet rs = statement.executeQuery()) {
			while (rs.next()) {
				terms.put(rs.getInt("session_id"), rs.getInt("term_order"));
			}
		}
		return terms;
	}

	// Fall and Spring Regular sessions that have not started yet, oldest first
	public List<SessionInfo> findUnstartedRegularTerms(Connection connection) throws SQLException {
		String sql = "SELECT se.session_id, t.term_id, t.season, "
				+ "CONCAT(t.season, ' ', t.year) AS label, "
				+ "t.year * 10 + FIELD(t.season, 'Winter', 'Spring', 'Summer', 'Fall') AS term_order "
				+ "FROM sessions se JOIN terms t ON t.term_id = se.term_id "
				+ "WHERE se.name = 'Regular' AND se.start_date > CURDATE() "
				+ "AND t.season IN ('Fall', 'Spring') ORDER BY term_order";
		List<SessionInfo> sessions = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql);
				ResultSet rs = statement.executeQuery()) {
			while (rs.next()) {
				String label = rs.getString("label");
				sessions.add(new SessionInfo(rs.getInt("session_id"), rs.getInt("term_id"),
						rs.getString("season"), label, label, rs.getInt("term_order")));
			}
		}
		return sessions;
	}

	/*
	 * Finds session with its term, null when no session has that ID.
	 * Regular session gets label "Fall 2026",
	 * others add their name like "Summer 2026 (Summer Session 1)".
	 * Term label skips session name, so it is "Summer 2026" for both summer sessions.
	 * Term order is year * 10 + season place (Winter 1, Spring 2, Summer 3, Fall 4), so Fall 2026 = 20264.
	 */
	public SessionInfo find(Connection connection, int sessionId) throws SQLException {
		String sql = "SELECT se.session_id, se.term_id, t.season, "
				+ "       CONCAT(t.season, ' ', t.year) AS term_label, "
				+ "       CASE WHEN se.name = 'Regular' "
				+ "            THEN CONCAT(t.season, ' ', t.year) "
				+ "            ELSE CONCAT(t.season, ' ', t.year, ' (', se.name, ')') "
				+ "       END AS label, "
				+ "       t.year * 10 + FIELD(t.season, 'Winter', 'Spring', 'Summer', 'Fall') AS term_order "
				+ "FROM sessions se JOIN terms t ON t.term_id = se.term_id "
				+ "WHERE se.session_id = ?";

		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, sessionId);

			try (ResultSet rs = statement.executeQuery()) {
				if (!rs.next()) {
					return null;
				}
				return new SessionInfo(rs.getInt("session_id"), rs.getInt("term_id"),
						rs.getString("season"), rs.getString("label"), rs.getString("term_label"),
						rs.getInt("term_order"));
			}
		}
	}

	// lists every session in time order for admin section add/edit dropdown
	public List<SessionInfo> findAll(Connection connection) throws SQLException {
		String sql = "SELECT se.session_id, se.term_id, t.season, "
				+ "       CONCAT(t.season, ' ', t.year) AS term_label, "
				+ "       CASE WHEN se.name = 'Regular' "
				+ "            THEN CONCAT(t.season, ' ', t.year) "
				+ "            ELSE CONCAT(t.season, ' ', t.year, ' (', se.name, ')') "
				+ "       END AS label, "
				+ "       t.year * 10 + FIELD(t.season, 'Winter', 'Spring', 'Summer', 'Fall') AS term_order "
				+ "FROM sessions se JOIN terms t ON t.term_id = se.term_id "
				+ "ORDER BY term_order, se.session_id";

		List<SessionInfo> sessions = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql);
				ResultSet rs = statement.executeQuery()) {
			while (rs.next()) {
				sessions.add(new SessionInfo(rs.getInt("session_id"), rs.getInt("term_id"),
						rs.getString("season"), rs.getString("label"), rs.getString("term_label"),
						rs.getInt("term_order")));
			}
		}
		return sessions;
	}
}

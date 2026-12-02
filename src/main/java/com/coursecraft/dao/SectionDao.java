package com.coursecraft.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import com.coursecraft.model.AdminSection;
import com.coursecraft.model.CourseSection;
import com.coursecraft.model.EnrollmentSnapshot;

// SQL for sections and enrollment_snapshots tables lives here
public class SectionDao {

	private static final String SECTION_SELECT = "SELECT s.section_id, s.course_id, "
			+ "       CONCAT(c.subject, ' ', c.course_number) AS course_code, c.title AS course_title, "
			+ "       s.session_id, se.term_id, "
			+ "       CASE WHEN se.name = 'Regular' THEN CONCAT(t.season, ' ', t.year) "
			+ "            ELSE CONCAT(t.season, ' ', t.year, ' (', se.name, ')') END AS session_label, "
			+ "       s.class_number, s.section_code, s.mode_of_instruction, s.type, s.status, "
			+ "       es.seat_capacity, es.enrolled_count, es.open_seats, es.waitlist_count, "
			+ "       DATE_FORMAT(es.captured_at, '%Y-%m-%d %H:%i:%s') AS latest_captured_at "
			+ "FROM sections s "
			+ "JOIN courses c ON c.course_id = s.course_id "
			+ "JOIN sessions se ON se.session_id = s.session_id "
			+ "JOIN terms t ON t.term_id = se.term_id "
			+ "LEFT JOIN enrollment_snapshots es ON es.section_id = s.section_id "
			+ "  AND es.captured_at = (SELECT MAX(es2.captured_at) FROM enrollment_snapshots es2 "
			+ "                        WHERE es2.section_id = s.section_id) ";

	/*
	 * Adds up open seats of course in one session, using newest snapshot of each section.
	 * Cancelled sections do not count (team rule 5).
	 * Gives null when no active section has snapshot yet.
	 */
	public Integer sumOpenSeats(Connection connection, int courseId, int sessionId) throws SQLException {
		String sql = "SELECT SUM(es.open_seats) AS open_seats "
				+ "FROM sections s "
				+ "JOIN enrollment_snapshots es ON es.section_id = s.section_id "
				+ "WHERE s.course_id = ? AND s.session_id = ? AND s.status = 'Active' "
				+ "  AND es.captured_at = (SELECT MAX(es2.captured_at) FROM enrollment_snapshots es2 "
				+ "                        WHERE es2.section_id = s.section_id)";

		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, courseId);
			statement.setInt(2, sessionId);

			try (ResultSet rs = statement.executeQuery()) {
				rs.next();
				int seats = rs.getInt("open_seats");
				// getInt gives 0 for SQL NULL, wasNull tells real 0 apart from no data
				if (rs.wasNull()) {
					return null;
				}
				return seats;
			}
		}
	}

	// Admin-only: lists Active and Cancelled sections in one term with their latest snapshot counts.
	// Student queries must filter status = 'Active'.
	public List<AdminSection> findAllByTermForAdmin(Connection connection, int termId) throws SQLException {
		String sql = SECTION_SELECT
				+ "WHERE se.term_id = ? "
				+ "ORDER BY c.subject, CAST(c.course_number AS UNSIGNED), c.course_number, s.section_code, s.section_id";

		List<AdminSection> sections = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, termId);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					sections.add(mapSection(rs));
				}
			}
		}
		return sections;
	}

	// finds one section by ID, null when not found
	public AdminSection findById(Connection connection, int sectionId) throws SQLException {
		String sql = SECTION_SELECT + "WHERE s.section_id = ?";

		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, sectionId);
			try (ResultSet rs = statement.executeQuery()) {
				if (!rs.next()) {
					return null;
				}
				return mapSection(rs);
			}
		}
	}

	// adds a new Active section and returns its generated section_id
	public int insert(Connection connection, int courseId, int sessionId, int classNumber,
			String sectionCode, String modeOfInstruction, String type) throws SQLException {
		String sql = "INSERT INTO sections (course_id, session_id, class_number, section_code, "
				+ "mode_of_instruction, type, status) VALUES (?, ?, ?, ?, ?, ?, 'Active')";

		try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
			statement.setInt(1, courseId);
			statement.setInt(2, sessionId);
			statement.setInt(3, classNumber);
			statement.setString(4, sectionCode);
			statement.setString(5, modeOfInstruction);
			statement.setString(6, type);
			statement.executeUpdate();

			try (ResultSet keys = statement.getGeneratedKeys()) {
				keys.next();
				return keys.getInt(1);
			}
		}
	}

	// updates editable fields of an existing section
	public int update(Connection connection, int sectionId, int courseId, int sessionId, int classNumber,
			String sectionCode, String modeOfInstruction, String type) throws SQLException {
		String sql = "UPDATE sections SET course_id = ?, session_id = ?, class_number = ?, "
				+ "section_code = ?, mode_of_instruction = ?, type = ? WHERE section_id = ?";

		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, courseId);
			statement.setInt(2, sessionId);
			statement.setInt(3, classNumber);
			statement.setString(4, sectionCode);
			statement.setString(5, modeOfInstruction);
			statement.setString(6, type);
			statement.setInt(7, sectionId);
			return statement.executeUpdate();
		}
	}

	// sets status to 'Active' or 'Cancelled' (sections are never deleted)
	public int updateStatus(Connection connection, int sectionId, String status) throws SQLException {
		String sql = "UPDATE sections SET status = ? WHERE section_id = ?";

		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setString(1, status);
			statement.setInt(2, sectionId);
			return statement.executeUpdate();
		}
	}

	// lists all snapshots for a section, newest first
	public List<EnrollmentSnapshot> findSnapshots(Connection connection, int sectionId) throws SQLException {
		String sql = "SELECT section_id, DATE_FORMAT(captured_at, '%Y-%m-%d %H:%i:%s') AS captured_at, "
				+ "       seat_capacity, enrolled_count, open_seats, waitlist_count "
				+ "FROM enrollment_snapshots WHERE section_id = ? ORDER BY captured_at DESC";

		List<EnrollmentSnapshot> snapshots = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, sectionId);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					snapshots.add(new EnrollmentSnapshot(
							rs.getInt("section_id"),
							rs.getString("captured_at"),
							rs.getInt("seat_capacity"),
							rs.getInt("enrolled_count"),
							rs.getInt("open_seats"),
							rs.getInt("waitlist_count")));
				}
			}
		}
		return snapshots;
	}

	// records a new snapshot at NOW(), or 1 second after the latest snapshot if saved in the same second
	public void insertSnapshot(Connection connection, int sectionId, int seatCapacity,
			int enrolledCount, int openSeats, int waitlistCount) throws SQLException {
		String sql = "INSERT INTO enrollment_snapshots "
				+ "(section_id, captured_at, seat_capacity, enrolled_count, open_seats, waitlist_count) "
				+ "SELECT ?, "
				+ "       CASE WHEN latest.max_time IS NOT NULL AND latest.max_time >= NOW() "
				+ "            THEN DATE_ADD(latest.max_time, INTERVAL 1 SECOND) "
				+ "            ELSE NOW() END, "
				+ "       ?, ?, ?, ? "
				+ "FROM (SELECT MAX(captured_at) AS max_time FROM enrollment_snapshots WHERE section_id = ?) latest";
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, sectionId);
			statement.setInt(2, seatCapacity);
			statement.setInt(3, enrolledCount);
			statement.setInt(4, openSeats);
			statement.setInt(5, waitlistCount);
			statement.setInt(6, sectionId);
			statement.executeUpdate();
		}
	}

	// edits an existing snapshot identified by (section_id, captured_at)
	public int updateSnapshot(Connection connection, int sectionId, String capturedAt,
			int seatCapacity, int enrolledCount, int openSeats, int waitlistCount) throws SQLException {
		String sql = "UPDATE enrollment_snapshots "
				+ "SET seat_capacity = ?, enrolled_count = ?, open_seats = ?, waitlist_count = ? "
				+ "WHERE section_id = ? AND captured_at = ?";

		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, seatCapacity);
			statement.setInt(2, enrolledCount);
			statement.setInt(3, openSeats);
			statement.setInt(4, waitlistCount);
			statement.setInt(5, sectionId);
			statement.setString(6, capturedAt);
			return statement.executeUpdate();
		}
	}

	// deletes one snapshot identified by (section_id, captured_at)
	public int deleteSnapshot(Connection connection, int sectionId, String capturedAt) throws SQLException {
		String sql = "DELETE FROM enrollment_snapshots WHERE section_id = ? AND captured_at = ?";

		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, sectionId);
			statement.setString(2, capturedAt);
			return statement.executeUpdate();
		}
	}

	private AdminSection mapSection(ResultSet rs) throws SQLException {
		return new AdminSection(
				rs.getInt("section_id"),
				rs.getInt("course_id"),
				rs.getString("course_code"),
				rs.getString("course_title"),
				rs.getInt("session_id"),
				rs.getInt("term_id"),
				rs.getString("session_label"),
				rs.getInt("class_number"),
				rs.getString("section_code"),
				rs.getString("mode_of_instruction"),
				rs.getString("type"),
				rs.getString("status"),
				readInteger(rs, "seat_capacity"),
				readInteger(rs, "enrolled_count"),
				readInteger(rs, "open_seats"),
				readInteger(rs, "waitlist_count"),
				rs.getString("latest_captured_at"));
	}

	private Integer readInteger(ResultSet rs, String column) throws SQLException {
		int value = rs.getInt(column);
		if (rs.wasNull()) {
			return null;
		}
		return value;
	}

	// active sections of one course in sessions not over yet, with latest snapshot, newest term first
	public List<CourseSection> findActiveForCourse(Connection connection, int courseId) throws SQLException {
		String sql = "SELECT s.section_id, s.session_id, t.term_id, s.section_code, "
				+ "       es.seat_capacity, es.open_seats, es.waitlist_count, "
				+ "       CONCAT(t.season, ' ', t.year) AS term_label "
				+ "FROM sections s "
				+ "JOIN sessions se ON se.session_id = s.session_id "
				+ "JOIN terms t ON t.term_id = se.term_id "
				+ "LEFT JOIN enrollment_snapshots es ON es.section_id = s.section_id "
				+ "  AND es.captured_at = (SELECT MAX(captured_at) FROM enrollment_snapshots "
				+ "                        WHERE section_id = s.section_id) "
				+ "WHERE s.course_id = ? AND se.end_date >= CURDATE() AND s.status = 'Active' "
				+ "ORDER BY t.term_id DESC, s.section_code";

		List<CourseSection> sections = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setInt(1, courseId);
			try (ResultSet rs = statement.executeQuery()) {
				while (rs.next()) {
					sections.add(new CourseSection(rs.getInt("section_id"), rs.getInt("session_id"),
							rs.getInt("term_id"), rs.getString("section_code"), rs.getString("term_label"),
							rs.getString("seat_capacity"), rs.getString("open_seats"),
							rs.getString("waitlist_count")));
				}
			}
		}
		return sections;
	}
}
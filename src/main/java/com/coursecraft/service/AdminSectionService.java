package com.coursecraft.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import com.coursecraft.dao.BottleneckScoreDao;
import com.coursecraft.dao.CourseDao;
import com.coursecraft.dao.SectionDao;
import com.coursecraft.dao.SessionDao;
import com.coursecraft.dao.TermDao;
import com.coursecraft.util.Db;
import com.coursecraft.model.AdminSection;
import com.coursecraft.model.Course;
import com.coursecraft.model.EnrollmentSnapshot;
import com.coursecraft.model.SessionInfo;
import com.coursecraft.model.Term;

// Coordinates admin section/snapshot writes and transactional bottleneck score recomputes
public class AdminSectionService {

    private final SectionDao sectionDao;
    private final BottleneckScoreDao bottleneckScoreDao;
    private final TermDao termDao;
    private final SessionDao sessionDao;
    private final CourseDao courseDao;

    public AdminSectionService() {
        this(new SectionDao(), new BottleneckScoreDao(), new TermDao(), new SessionDao(), new CourseDao());
    }

    public AdminSectionService(SectionDao sectionDao, BottleneckScoreDao bottleneckScoreDao,
            TermDao termDao, SessionDao sessionDao, CourseDao courseDao) {
        this.sectionDao = sectionDao;
        this.bottleneckScoreDao = bottleneckScoreDao;
        this.termDao = termDao;
        this.sessionDao = sessionDao;
        this.courseDao = courseDao;
    }

    public List<Term> listTerms() throws SQLException {
        try (Connection connection = Db.getConnection()) {
            return termDao.findAll(connection);
        }
    }

    public List<SessionInfo> listSessions() throws SQLException {
        try (Connection connection = Db.getConnection()) {
            return sessionDao.findAll(connection);
        }
    }

    public List<Course> listCourses() throws SQLException {
        try (Connection connection = Db.getConnection()) {
            return courseDao.findAll(connection);
        }
    }

    public List<AdminSection> listSectionsByTerm(int termId) throws SQLException {
        try (Connection connection = Db.getConnection()) {
            return sectionDao.findAllByTermForAdmin(connection, termId);
        }
    }

    public AdminSection findSection(int sectionId) throws SQLException {
        try (Connection connection = Db.getConnection()) {
            return sectionDao.findById(connection, sectionId);
        }
    }

    public List<EnrollmentSnapshot> listSnapshots(int sectionId) throws SQLException {
        try (Connection connection = Db.getConnection()) {
            return sectionDao.findSnapshots(connection, sectionId);
        }
    }

    // Adds a new Active section and recomputes its term's bottleneck scores in one transaction
    public int addSection(int courseId, int sessionId, int classNumber, String sectionCode,
            String modeOfInstruction, String type) throws SQLException {
        String cleanMode = normalizeMode(modeOfInstruction);
        String cleanType = normalizeType(type);
        validateSectionFields(classNumber, sectionCode);
        try (Connection connection = Db.getConnection()) {
            connection.setAutoCommit(false);
            try {
                int termId = requireTermIdForSession(connection, sessionId);
                int sectionId = sectionDao.insert(connection, courseId, sessionId, classNumber,
                        sectionCode.trim(), cleanMode, cleanType);
                bottleneckScoreDao.recomputeForTerm(connection, termId);
                connection.commit();
                return sectionId;
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            } finally {
                resetAutoCommit(connection);
            }
        }
    }

    // Updates an existing section and recomputes affected term(s) in one transaction
    public void updateSection(int sectionId, int courseId, int sessionId, int classNumber,
            String sectionCode, String modeOfInstruction, String type) throws SQLException {
        String cleanMode = normalizeMode(modeOfInstruction);
        String cleanType = normalizeType(type);
        validateSectionFields(classNumber, sectionCode);
        try (Connection connection = Db.getConnection()) {
            connection.setAutoCommit(false);
            try {
                AdminSection existing = sectionDao.findById(connection, sectionId);
                if (existing == null) {
                    throw new IllegalArgumentException("Section not found.");
                }
                int newTermId = requireTermIdForSession(connection, sessionId);
                sectionDao.update(connection, sectionId, courseId, sessionId, classNumber,
                        sectionCode.trim(), cleanMode, cleanType);
                bottleneckScoreDao.recomputeForTerm(connection, newTermId);
                if (existing.getTermId() != newTermId) {
                    bottleneckScoreDao.recomputeForTerm(connection, existing.getTermId());
                }
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            } finally {
                resetAutoCommit(connection);
            }
        }
    }

    // Cancels or reactivates a section and recomputes its term's bottleneck scores in one transaction
    public void setSectionStatus(int sectionId, String status) throws SQLException {
        if (!"Active".equals(status) && !"Cancelled".equals(status)) {
            throw new IllegalArgumentException("Invalid section status.");
        }
        try (Connection connection = Db.getConnection()) {
            connection.setAutoCommit(false);
            try {
                AdminSection existing = sectionDao.findById(connection, sectionId);
                if (existing == null) {
                    throw new IllegalArgumentException("Section not found.");
                }
                sectionDao.updateStatus(connection, sectionId, status);
                bottleneckScoreDao.recomputeForTerm(connection, existing.getTermId());
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            } finally {
                resetAutoCommit(connection);
            }
        }
    }

    // Adds a snapshot at NOW() and recomputes the section's term in one transaction
    public void addSnapshot(int sectionId, int seatCapacity, int enrolledCount,
            int openSeats, int waitlistCount) throws SQLException {
        validateSnapshotCounts(seatCapacity, enrolledCount, openSeats, waitlistCount);
        try (Connection connection = Db.getConnection()) {
            connection.setAutoCommit(false);
            try {
                AdminSection existing = sectionDao.findById(connection, sectionId);
                if (existing == null) {
                    throw new IllegalArgumentException("Section not found.");
                }
                sectionDao.insertSnapshot(connection, sectionId, seatCapacity, enrolledCount, openSeats, waitlistCount);
                bottleneckScoreDao.recomputeForTerm(connection, existing.getTermId());
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            } finally {
                resetAutoCommit(connection);
            }
        }
    }

    // Edits an existing snapshot and recomputes the section's term in one transaction
    public void updateSnapshot(int sectionId, String capturedAt, int seatCapacity, int enrolledCount,
            int openSeats, int waitlistCount) throws SQLException {
        validateSnapshotCounts(seatCapacity, enrolledCount, openSeats, waitlistCount);
        if (capturedAt == null || capturedAt.trim().isEmpty()) {
            throw new IllegalArgumentException("Snapshot timestamp is required.");
        }
        try (Connection connection = Db.getConnection()) {
            connection.setAutoCommit(false);
            try {
                AdminSection existing = sectionDao.findById(connection, sectionId);
                if (existing == null) {
                    throw new IllegalArgumentException("Section not found.");
                }
                int updated = sectionDao.updateSnapshot(connection, sectionId, capturedAt.trim(),
                        seatCapacity, enrolledCount, openSeats, waitlistCount);
                if (updated == 0) {
                    throw new IllegalArgumentException("Snapshot not found.");
                }
                bottleneckScoreDao.recomputeForTerm(connection, existing.getTermId());
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            } finally {
                resetAutoCommit(connection);
            }
        }
    }

    // Deletes a snapshot and recomputes the section's term in one transaction
    public void deleteSnapshot(int sectionId, String capturedAt) throws SQLException {
        if (capturedAt == null || capturedAt.trim().isEmpty()) {
            throw new IllegalArgumentException("Snapshot timestamp is required.");
        }
        try (Connection connection = Db.getConnection()) {
            connection.setAutoCommit(false);
            try {
                AdminSection existing = sectionDao.findById(connection, sectionId);
                if (existing == null) {
                    throw new IllegalArgumentException("Section not found.");
                }
                int deleted = sectionDao.deleteSnapshot(connection, sectionId, capturedAt.trim());
                if (deleted == 0) {
                    throw new IllegalArgumentException("Snapshot not found.");
                }
                bottleneckScoreDao.recomputeForTerm(connection, existing.getTermId());
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            } finally {
                resetAutoCommit(connection);
            }
        }
    }

    private int requireTermIdForSession(Connection connection, int sessionId) throws SQLException {
        List<SessionInfo> sessions = sessionDao.findAll(connection);
        for (int i = 0; i < sessions.size(); i++) {
            SessionInfo s = sessions.get(i);
            if (s.getSessionId() == sessionId) {
                return s.getTermId();
            }
        }
        throw new IllegalArgumentException("Session not found.");
    }

    private void validateSectionFields(int classNumber, String sectionCode) {
        if (classNumber <= 0) {
            throw new IllegalArgumentException("Class number must be positive.");
        }
        if (sectionCode == null || sectionCode.trim().isEmpty()) {
            throw new IllegalArgumentException("Section code is required.");
        }
    }

    private String normalizeMode(String mode) {
        if (mode == null || mode.trim().isEmpty()) {
            throw new IllegalArgumentException("Mode of instruction is required.");
        }
        String trimmed = mode.trim();
        if (!"In Person".equals(trimmed) && !"Hybrid".equals(trimmed) && !"Online".equals(trimmed)) {
            throw new IllegalArgumentException("Mode must be In Person, Hybrid, or Online.");
        }
        return trimmed;
    }

    private String normalizeType(String type) {
        if (type == null || type.trim().isEmpty()) {
            throw new IllegalArgumentException("Section type is required.");
        }
        String trimmed = type.trim();
        if (!"LEC".equals(trimmed) && !"LAB".equals(trimmed) && !"SEM".equals(trimmed) && !"ACT".equals(trimmed)) {
            throw new IllegalArgumentException("Type must be LEC, LAB, SEM, or ACT.");
        }
        return trimmed;
    }

    private void validateSnapshotCounts(int seatCapacity, int enrolledCount, int openSeats, int waitlistCount) {
        if (seatCapacity < 0 || enrolledCount < 0 || openSeats < 0 || waitlistCount < 0) {
            throw new IllegalArgumentException("Seat counts cannot be negative.");
        }
        if (enrolledCount > seatCapacity) {
            throw new IllegalArgumentException("Enrolled count cannot exceed seat capacity.");
        }
        if (enrolledCount + openSeats != seatCapacity) {
            throw new IllegalArgumentException("Enrolled count plus open seats must equal seat capacity.");
        }
        if (waitlistCount > 0 && openSeats > 0) {
            throw new IllegalArgumentException("Waitlist count must be 0 when open seats are available.");
        }
    }

    private String cleanOptional(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed;
    }

    private void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    private void resetAutoCommit(Connection connection) {
        try {
            connection.setAutoCommit(true);
        } catch (SQLException ignored) {
        }
    }
}
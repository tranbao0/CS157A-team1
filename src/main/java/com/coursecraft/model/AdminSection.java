package com.coursecraft.model;

// holds one section row with its course, session, and latest snapshot counts for /admin/sections
public class AdminSection {

    private final int sectionId;
    private final int courseId;
    private final String courseCode;
    private final String courseTitle;
    private final int sessionId;
    private final int termId;
    private final String sessionLabel;
    private final int classNumber;
    private final String sectionCode;
    private final String modeOfInstruction;
    private final String type;
    private final String status;
    private final Integer seatCapacity;
    private final Integer enrolledCount;
    private final Integer openSeats;
    private final Integer waitlistCount;
    private final String latestCapturedAt;

    public AdminSection(int sectionId, int courseId, String courseCode, String courseTitle,
            int sessionId, int termId, String sessionLabel, int classNumber, String sectionCode,
            String modeOfInstruction, String type, String status,
            Integer seatCapacity, Integer enrolledCount, Integer openSeats, Integer waitlistCount,
            String latestCapturedAt) {
        this.sectionId = sectionId;
        this.courseId = courseId;
        this.courseCode = courseCode;
        this.courseTitle = courseTitle;
        this.sessionId = sessionId;
        this.termId = termId;
        this.sessionLabel = sessionLabel;
        this.classNumber = classNumber;
        this.sectionCode = sectionCode;
        this.modeOfInstruction = modeOfInstruction;
        this.type = type;
        this.status = status;
        this.seatCapacity = seatCapacity;
        this.enrolledCount = enrolledCount;
        this.openSeats = openSeats;
        this.waitlistCount = waitlistCount;
        this.latestCapturedAt = latestCapturedAt;
    }

    public int getSectionId() {
        return sectionId;
    }

    public int getCourseId() {
        return courseId;
    }

    public String getCourseCode() {
        return courseCode;
    }

    public String getCourseTitle() {
        return courseTitle;
    }

    public int getSessionId() {
        return sessionId;
    }

    public int getTermId() {
        return termId;
    }

    public String getSessionLabel() {
        return sessionLabel;
    }

    public int getClassNumber() {
        return classNumber;
    }

    public String getSectionCode() {
        return sectionCode;
    }

    public String getModeOfInstruction() {
        return modeOfInstruction;
    }

    public String getType() {
        return type;
    }

    public String getStatus() {
        return status;
    }

    public boolean isActive() {
        return "Active".equals(status);
    }

    public Integer getSeatCapacity() {
        return seatCapacity;
    }

    public Integer getEnrolledCount() {
        return enrolledCount;
    }

    public Integer getOpenSeats() {
        return openSeats;
    }

    public Integer getWaitlistCount() {
        return waitlistCount;
    }

    public String getLatestCapturedAt() {
        return latestCapturedAt;
    }
}
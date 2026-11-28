package com.coursecraft.model;

// holds one enrollment_snapshots row for admin snapshot add/edit/delete
public class EnrollmentSnapshot {

    private final int sectionId;
    private final String capturedAt;
    private final int seatCapacity;
    private final int enrolledCount;
    private final int openSeats;
    private final int waitlistCount;

    public EnrollmentSnapshot(int sectionId, String capturedAt, int seatCapacity,
            int enrolledCount, int openSeats, int waitlistCount) {
        this.sectionId = sectionId;
        this.capturedAt = capturedAt;
        this.seatCapacity = seatCapacity;
        this.enrolledCount = enrolledCount;
        this.openSeats = openSeats;
        this.waitlistCount = waitlistCount;
    }

    public int getSectionId() {
        return sectionId;
    }

    public String getCapturedAt() {
        return capturedAt;
    }

    public int getSeatCapacity() {
        return seatCapacity;
    }

    public int getEnrolledCount() {
        return enrolledCount;
    }

    public int getOpenSeats() {
        return openSeats;
    }

    public int getWaitlistCount() {
        return waitlistCount;
    }
}
package com.coursecraft.model;

// active section of a course with its latest enrollment snapshot, for the course page
public class CourseSection {

	private final int sectionId;
	private final int sessionId;
	private final int termId;
	private final String sectionCode;
	private final String termLabel;
	private final String seatCapacity;
	private final String openSeats;
	private final String waitlistCount;

	// seat numbers are null when the section has no snapshot yet
	public CourseSection(int sectionId, int sessionId, int termId, String sectionCode, String termLabel,
			String seatCapacity, String openSeats, String waitlistCount) {
		this.sectionId = sectionId;
		this.sessionId = sessionId;
		this.termId = termId;
		this.sectionCode = sectionCode;
		this.termLabel = termLabel;
		this.seatCapacity = seatCapacity;
		this.openSeats = openSeats;
		this.waitlistCount = waitlistCount;
	}

	public int getSectionId() {
		return sectionId;
	}

	public int getSessionId() {
		return sessionId;
	}

	public int getTermId() {
		return termId;
	}

	public String getSectionCode() {
		return sectionCode;
	}

	// e.g. "Fall 2026"
	public String getTermLabel() {
		return termLabel;
	}

	public String getSeatCapacity() {
		return seatCapacity;
	}

	public String getOpenSeats() {
		return openSeats;
	}

	public String getWaitlistCount() {
		return waitlistCount;
	}
}

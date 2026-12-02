package com.coursecraft.model;

// one course with its GE area name, for the course page
public class CourseDetail {

	private final int courseId;
	private final String subject;
	private final String courseNumber;
	private final String title;
	private final String units;
	private final String description;
	private final String geAreaCode;
	private final String geName;

	// units is the text MySQL gives, so the page shows it as before
	public CourseDetail(int courseId, String subject, String courseNumber, String title, String units,
			String description, String geAreaCode, String geName) {
		this.courseId = courseId;
		this.subject = subject;
		this.courseNumber = courseNumber;
		this.title = title;
		this.units = units;
		this.description = description;
		this.geAreaCode = geAreaCode;
		this.geName = geName;
	}

	public int getCourseId() {
		return courseId;
	}

	public String getSubject() {
		return subject;
	}

	public String getCourseNumber() {
		return courseNumber;
	}

	// e.g. "CS 146"
	public String getCode() {
		return subject + " " + courseNumber;
	}

	public String getTitle() {
		return title;
	}

	public String getUnits() {
		return units;
	}

	// null when the catalog has none
	public String getDescription() {
		return description;
	}

	// null when the course meets no GE area
	public String getGeAreaCode() {
		return geAreaCode;
	}

	public String getGeName() {
		return geName;
	}
}

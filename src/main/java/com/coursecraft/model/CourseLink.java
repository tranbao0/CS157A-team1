package com.coursecraft.model;

// course shown as a link on the course page, e.g. a prerequisite option or a dependent course
public class CourseLink {

	private final int courseId;
	private final String subject;
	private final String courseNumber;

	public CourseLink(int courseId, String subject, String courseNumber) {
		this.courseId = courseId;
		this.subject = subject;
		this.courseNumber = courseNumber;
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

	// e.g. "CS 46A"
	public String getCode() {
		return subject + " " + courseNumber;
	}
}

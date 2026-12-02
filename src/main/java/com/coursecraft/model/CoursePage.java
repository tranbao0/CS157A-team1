package com.coursecraft.model;

import java.util.List;

// everything the course page shows for one course, CourseServlet puts it on the request
public class CoursePage {

	private final CourseDetail course;
	private final List<CoursePrerequisiteGroup> prerequisiteGroups;
	private final boolean upperDivisionGe;
	private final List<CourseLink> dependents;
	private final List<CourseLink> closedBy;
	private final CourseSection section;
	private final String riskLevel;
	private final String riskReason;
	private final boolean completed;

	public CoursePage(CourseDetail course, List<CoursePrerequisiteGroup> prerequisiteGroups, boolean upperDivisionGe,
			List<CourseLink> dependents, List<CourseLink> closedBy, CourseSection section, String riskLevel,
			String riskReason, boolean completed) {
		this.course = course;
		this.prerequisiteGroups = prerequisiteGroups;
		this.upperDivisionGe = upperDivisionGe;
		this.dependents = dependents;
		this.closedBy = closedBy;
		this.section = section;
		this.riskLevel = riskLevel;
		this.riskReason = riskReason;
		this.completed = completed;
	}

	public CourseDetail getCourse() {
		return course;
	}

	// groups use "and", options inside each group use "or"
	public List<CoursePrerequisiteGroup> getPrerequisiteGroups() {
		return prerequisiteGroups;
	}

	// UD GE courses and CS 100W also need core GE and upper division standing, see UpperDivisionGeRule
	public boolean isUpperDivisionGe() {
		return upperDivisionGe;
	}

	public List<CourseLink> getDependents() {
		return dependents;
	}

	// courses whose completion closes this one, like ENGL 1B for ENGL 2
	public List<CourseLink> getClosedBy() {
		return closedBy;
	}

	// section the catalog linked to, else the first active one, null when there is none
	public CourseSection getSection() {
		return section;
	}

	// risk for the section's term, null when not scored
	public String getRiskLevel() {
		return riskLevel;
	}

	// reason for the section's term risk level, null when not scored
	public String getRiskReason() {
		return riskReason;
	}

	// passed by the signed-in student, false for a visitor
	public boolean isCompleted() {
		return completed;
	}
}

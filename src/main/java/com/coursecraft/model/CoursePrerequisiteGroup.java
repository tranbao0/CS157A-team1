package com.coursecraft.model;

import java.util.List;

/*
 * One prerequisite group as the course page shows it: any one of its courses or placements is enough.
 * Either list can be empty, a group with neither prints nothing.
 */
public class CoursePrerequisiteGroup {

	private final List<CourseLink> courses;
	private final List<String> placements;

	public CoursePrerequisiteGroup(List<CourseLink> courses, List<String> placements) {
		this.courses = courses;
		this.placements = placements;
	}

	public List<CourseLink> getCourses() {
		return courses;
	}

	// placement category codes, e.g. "M-I"
	public List<String> getPlacements() {
		return placements;
	}

	public boolean isEmpty() {
		return courses.isEmpty() && placements.isEmpty();
	}
}

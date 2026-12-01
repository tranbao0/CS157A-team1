package com.coursecraft.model;

import java.util.Set;

// holds one ge_sequences row: courses that meet GE areas only when every one of them is passed
public class GeSequence {

	private final int sequenceId;
	private final String name;
	private final Set<Integer> courseIds;
	private final Set<String> areas;

	public GeSequence(int sequenceId, String name, Set<Integer> courseIds, Set<String> areas) {
		this.sequenceId = sequenceId;
		this.name = name;
		this.courseIds = courseIds;
		this.areas = areas;
	}

	public int getSequenceId() {
		return sequenceId;
	}

	// like "CMPE senior design sequence", GE audit shows it as "Met by ..."
	public String getName() {
		return name;
	}

	public Set<Integer> getCourseIds() {
		return courseIds;
	}

	public Set<String> getAreas() {
		return areas;
	}
}

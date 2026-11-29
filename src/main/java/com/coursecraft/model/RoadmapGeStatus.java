package com.coursecraft.model;

import java.util.List;

// holds one required GE area from requires_ge_area with how it was met (course code, placement, or null if remaining)
public class RoadmapGeStatus {

	private final String code;
	private final String name;
	private final String fulfilledByCode;
	private final boolean hasCourses;
	// Area 4 needs 2 courses, every other area 1
	private final int coursesNeeded;
	// passed courses counted so far when area is not met yet, like [HIST 15] for Area 4
	private final List<String> partialCodes;

	public RoadmapGeStatus(String code, String name, String fulfilledByCode, boolean hasCourses,
			int coursesNeeded, List<String> partialCodes) {
		this.code = code;
		this.name = name;
		this.fulfilledByCode = fulfilledByCode;
		this.hasCourses = hasCourses;
		this.coursesNeeded = coursesNeeded;
		this.partialCodes = partialCodes;
	}

	// short form for tests: area needs one course, nothing counted yet
	public RoadmapGeStatus(String code, String name, String fulfilledByCode, boolean hasCourses) {
		this(code, name, fulfilledByCode, hasCourses, 1, List.of());
	}

	public String getCode() {
		return code;
	}

	public String getName() {
		return name;
	}

	// passed course codes (e.g. "ENGL 1A", or "HIST 15, POLS 15" for Area 4), placement label
	// (e.g. "Placement (W-I)"), GE sequence name, or null if unfulfilled
	public String getFulfilledByCode() {
		return fulfilledByCode;
	}

	public boolean isFulfilled() {
		return fulfilledByCode != null;
	}

	// false when no course in courses table has this GE area
	public boolean isHasCourses() {
		return hasCourses;
	}

	public int getCoursesNeeded() {
		return coursesNeeded;
	}

	public List<String> getPartialCodes() {
		return partialCodes;
	}

	// "1 of 2 courses (HIST 15)" for area started but not met, empty otherwise
	public String getProgressText() {
		if (isFulfilled() || partialCodes.isEmpty()) {
			return "";
		}
		return partialCodes.size() + " of " + coursesNeeded + " courses (" + String.join(", ", partialCodes) + ")";
	}
}

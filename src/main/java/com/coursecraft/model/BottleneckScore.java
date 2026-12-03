package com.coursecraft.model;

// holds the current bottleneck score and the numbers behind its risk label
public class BottleneckScore {

	private final String riskLevel;
	private final int waitlistCount;
	private final int totalCapacity;
	private final int sectionCount;
	private final int dependentCourseCount;

	public BottleneckScore(String riskLevel, int waitlistCount, int totalCapacity,
			int sectionCount, int dependentCourseCount) {
		this.riskLevel = riskLevel;
		this.waitlistCount = waitlistCount;
		this.totalCapacity = totalCapacity;
		this.sectionCount = sectionCount;
		this.dependentCourseCount = dependentCourseCount;
	}

	public String getRiskLevel() {
		return riskLevel;
	}

	public int getWaitlistCount() {
		return waitlistCount;
	}

	public int getTotalCapacity() {
		return totalCapacity;
	}

	public int getSectionCount() {
		return sectionCount;
	}

	public int getDependentCourseCount() {
		return dependentCourseCount;
	}

	// plain-English explanation of the numbers behind the risk label
	public String getReason() {
		return getReason(dependentCourseCount);
	}

	// plain-English explanation using the dependent count for the viewer's catalog year
	public String getReason(int visibleDependentCount) {
		String seatPart;
		String seatWord = "seats";
		if (totalCapacity == 1) {
			seatWord = "seat";
		}
		if (totalCapacity > 0) {
			if (waitlistCount > 0) {
				int percent = (int) Math.round(waitlistCount * 100.0 / totalCapacity);
				if (percent == 0) {
					seatPart = waitlistCount + " waitlisted across " + totalCapacity + " " + seatWord + " (<1%)";
				} else {
					seatPart = waitlistCount + " waitlisted across " + totalCapacity + " " + seatWord
							+ " (" + percent + "%)";
				}
			} else {
				seatPart = "0 waitlisted across " + totalCapacity + " " + seatWord;
			}
		} else {
			seatPart = waitlistCount + " waitlisted, 0 total seats";
		}

		String courseWord = "courses";
		if (dependentCourseCount == 1) {
			courseWord = "course";
		}
		String depPart = "prerequisite for " + dependentCourseCount + " " + courseWord;
		if (visibleDependentCount != dependentCourseCount) {
			depPart = depPart + " (current catalog)";
		}
		return seatPart + " · " + depPart;
	}
}
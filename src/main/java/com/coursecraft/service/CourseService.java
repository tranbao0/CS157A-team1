package com.coursecraft.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;

import com.coursecraft.dao.BottleneckScoreDao;
import com.coursecraft.dao.CompletedDao;
import com.coursecraft.dao.CourseDao;
import com.coursecraft.dao.CourseExclusionDao;
import com.coursecraft.dao.PrerequisiteDao;
import com.coursecraft.dao.SectionDao;
import com.coursecraft.dao.StudentDao;
import com.coursecraft.model.BottleneckScore;
import com.coursecraft.model.CourseDetail;
import com.coursecraft.model.CourseLink;
import com.coursecraft.model.CoursePage;
import com.coursecraft.model.CourseSection;
import com.coursecraft.util.Db;

// course page rules live here, CourseServlet only reads the request and picks the page
public class CourseService {

	/*
	 * Everything the course page shows, null when no course has this ID.
	 * studentId is null for a visitor, who gets the newest prerequisite rules and no completed tick.
	 * wantedSectionId is the section the catalog linked to; when it is missing or not active, the first one is used.
	 */
	public CoursePage load(int courseId, Integer studentId, String wantedSectionId) throws SQLException {
		// one connection for every query, closes on failure too
		try (Connection connection = Db.getConnection()) {
			CourseDetail course = new CourseDao().findDetail(connection, courseId);
			if (course == null) {
				return null;
			}

			// prerequisites use newest year at or before student's catalog year, or newest for a visitor
			Integer studentYear = studentId == null ? null : new StudentDao().findCatalogYear(connection, studentId);
			int catalogYear = PrerequisiteDao.yearOrNewest(studentYear);
			PrerequisiteDao prerequisites = new PrerequisiteDao();

			boolean upperDivisionGe = (course.getGeAreaCode() != null && course.getGeAreaCode().startsWith("UD"))
					|| UpperDivisionGeRule.OTHER_COURSES.contains(course.getCode());

			List<CourseLink> dependents = prerequisites.findDependents(connection, courseId, catalogYear);
			CourseSection section = pickSection(new SectionDao().findActiveForCourse(connection, courseId),
					wantedSectionId);
			BottleneckScore score = null;
			if (section != null) {
				score = new BottleneckScoreDao().findCurrentScore(connection, courseId, section.getTermId());
			}
			String riskLevel = null;
			String riskReason = null;
			if (score != null) {
				riskLevel = score.getRiskLevel();
				riskReason = score.getReason(dependents.size());
			}
			boolean completed = studentId != null && new CompletedDao().hasPassed(connection, studentId, courseId);

			return new CoursePage(course,
					prerequisites.findGroupsForCoursePage(connection, courseId, catalogYear), upperDivisionGe,
					dependents,
					new CourseExclusionDao().findClosedBy(connection, courseId),
					section, riskLevel, riskReason, completed);
		}
	}

	/*
	 * Completed checkbox on the course page: ticked marks the course passed, unticked removes only a passed row.
	 * Same rule as the transcript's checkboxes (CompletedDao.saveChecked), so a failed attempt is kept
	 * and an ID with no course is skipped.
	 */
	public void setCompleted(int studentId, int courseId, boolean completed) throws SQLException {
		try (Connection connection = Db.getConnection()) {
			new CompletedDao().saveChecked(connection, studentId, List.of(courseId),
					completed ? Set.of(courseId) : Set.of());
		}
	}

	// section the catalog linked to, else the first active one (a prerequisite link has none), null when none
	static CourseSection pickSection(List<CourseSection> sections, String wantedSectionId) {
		for (CourseSection section : sections) {
			if (String.valueOf(section.getSectionId()).equals(wantedSectionId)) {
				return section;
			}
		}
		return sections.isEmpty() ? null : sections.get(0);
	}
}

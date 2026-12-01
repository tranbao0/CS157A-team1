package com.coursecraft.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.coursecraft.model.Roadmap;
import com.coursecraft.model.StudentProfile;
import com.coursecraft.service.ProfileService;
import com.coursecraft.util.Db;

class RoadmapDaoTest {

	private final ProfileService service = new ProfileService();
	private final Set<Integer> completeIds = new HashSet<>();
	private Integer incompleteId;

	@BeforeEach
	void readRoadmapRequirements() throws SQLException {
		String sql = "SELECT r.roadmap_id, COUNT(DISTINCT c.course_id) AS courses, "
				+ "COUNT(DISTINCT g.ge_area_code) AS ge_areas FROM roadmaps r "
				+ "LEFT JOIN requires_course c ON c.roadmap_id = r.roadmap_id "
				+ "LEFT JOIN requires_ge_area g ON g.roadmap_id = r.roadmap_id "
				+ "GROUP BY r.roadmap_id ORDER BY r.roadmap_id";
		try (Connection connection = Db.getConnection();
				PreparedStatement statement = connection.prepareStatement(sql);
				ResultSet rows = statement.executeQuery()) {
			while (rows.next()) {
				int roadmapId = rows.getInt("roadmap_id");
				if (rows.getInt("courses") > 0 && rows.getInt("ge_areas") > 0) {
					completeIds.add(roadmapId);
				} else if (incompleteId == null) {
					incompleteId = roadmapId;
				}
			}
		}
	}

	@Test
	void listsOnlyRoadmapsWithCoursesAndGeAreas() throws SQLException {
		try (Connection connection = Db.getConnection()) {
			assertEquals(completeIds, ids(new RoadmapDao().findForProfile(connection, null)));
		}
	}

	@Test
	void keepsTheSavedRoadmapInTheList() throws SQLException {
		assumeTrue(incompleteId != null);
		Set<Integer> expected = new HashSet<>(completeIds);
		expected.add(incompleteId);
		assertEquals(expected, ids(service.listRoadmaps(incompleteId)));
	}

	@Test
	void refusesAnIncompleteRoadmapWhenItIsNotSaved() throws SQLException {
		assumeTrue(incompleteId != null);
		assertEquals("Pick your major from the list.", service.check(profile(incompleteId), null, null));
	}

	@Test
	void acceptsTheSavedIncompleteRoadmap() throws SQLException {
		assumeTrue(incompleteId != null);
		assertNull(service.check(profile(incompleteId), null, incompleteId));
	}

	@Test
	void acceptsEveryCompleteRoadmap() throws SQLException {
		for (int roadmapId : completeIds) {
			assertNull(service.check(profile(roadmapId), null, null));
		}
	}

	private Set<Integer> ids(List<Roadmap> roadmaps) {
		Set<Integer> ids = new HashSet<>();
		for (Roadmap roadmap : roadmaps) {
			ids.add(roadmap.getRoadmapId());
		}
		assertEquals(ids.size(), roadmaps.size());
		return ids;
	}

	private StudentProfile profile(int roadmapId) {
		return new StudentProfile(roadmapId, null, null, null, null);
	}
}

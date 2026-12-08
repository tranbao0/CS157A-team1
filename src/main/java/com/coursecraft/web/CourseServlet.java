package com.coursecraft.web;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

import com.coursecraft.model.CoursePage;
import com.coursecraft.service.CourseService;
import com.coursecraft.service.PlanAvailability;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/*
 * Course detail page. Open to visitors, a signed-in student also gets the Completed checkbox.
 * Mapped to exactly /course.jsp: an exact servlet mapping wins over the *.jsp mapping,
 * so every existing link, sign-in "next" and plan "returnTo" to /course.jsp?id=... keeps working.
 */
@WebServlet("/course.jsp")
public class CourseServlet extends HttpServlet {

	private static final long serialVersionUID = 1L;
	private static final String VIEW = "/WEB-INF/course.jsp";

	@Override
	protected void doGet(HttpServletRequest request, HttpServletResponse response)
			throws ServletException, IOException {
		Integer courseId = courseId(request);
		if (courseId == null) {
			show(request, response, null, HttpServletResponse.SC_BAD_REQUEST, "No course selected.");
			return;
		}

		Integer studentId = (Integer) request.getSession().getAttribute("studentId");
		CoursePage page;
		try {
			page = new CourseService().load(courseId, studentId, request.getParameter("section"));
		} catch (SQLException e) {
			getServletContext().log("Course detail query failed", e);
			show(request, response, null, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
					"Could not read the course. Check that MySQL is running.");
			return;
		}
		if (page == null) {
			show(request, response, null, HttpServletResponse.SC_NOT_FOUND, "That course does not exist.");
			return;
		}
		show(request, response, page, HttpServletResponse.SC_OK, null);
	}

	/*
	 * The Completed checkbox posts here. Ticked sends "completed", unticked sends nothing.
	 * Then back to the same course and section, so a refresh does not repeat the POST.
	 */
	@Override
	protected void doPost(HttpServletRequest request, HttpServletResponse response)
			throws ServletException, IOException {
		Integer courseId = courseId(request);
		if (courseId == null) {
			show(request, response, null, HttpServletResponse.SC_BAD_REQUEST, "No course selected.");
			return;
		}

		Integer studentId = (Integer) request.getSession().getAttribute("studentId");
		if (studentId != null) {
			try {
				new CourseService().setCompleted(studentId, courseId, request.getParameter("completed") != null);
			} catch (SQLException e) {
				getServletContext().log("Course detail query failed", e);
				show(request, response, null, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
						"Could not read the course. Check that MySQL is running.");
				return;
			}
		}

		String back = request.getContextPath() + "/course.jsp?id=" + courseId;
		String section = request.getParameter("section");
		if (section != null && section.matches("\\d+")) {
			back += "&section=" + section;
		}
		response.sendRedirect(back + fromParam(request) + placeParams(request));
	}

	// page the student came from, empty for catalog, only known names pass so Back never leaves the app
	private static String fromParam(HttpServletRequest request) {
		String from = request.getParameter("from");
		if ("plan".equals(from) || "transcript".equals(from)) {
			return "&from=" + from;
		}
		return "";
	}

	// term, filter, side tab and search of that page, each one starts with &
	private static String placeParams(HttpServletRequest request) {
		String params = "";
		String term = request.getParameter("term");
		if (term != null && term.matches("\\d{1,9}")) {
			params += "&term=" + term;
		}
		if ("1".equals(request.getParameter("open"))) {
			params += "&open=1";
		}
		if ("completed".equals(request.getParameter("rail"))) {
			params += "&rail=completed";
		}
		for (String name : new String[] { "q", "area" }) {
			String value = request.getParameter(name);
			if (value != null && !value.isBlank()) {
				params += "&" + name + "=" + URLEncoder.encode(value.trim(), StandardCharsets.UTF_8);
			}
		}
		return params;
	}

	// address for Back button
	private static String backHref(HttpServletRequest request) {
		String path = switch (fromParam(request)) {
			case "&from=plan" -> "/plan";
			case "&from=transcript" -> "/transcript";
			default -> "/catalog.jsp";
		};
		String place = placeParams(request);
		String href = request.getContextPath() + path + (place.isEmpty() ? "" : "?" + place.substring(1));
		// on phones side card sits below the table, so Back scrolls to it like other Completed courses links
		if (path.equals("/catalog.jsp") && "completed".equals(request.getParameter("rail"))) {
			href += "#catalog-rail";
		}
		// student was searching in Add completed courses, so Back scrolls to it like its Search button
		if (path.equals("/transcript") && (place.contains("&q=") || place.contains("&area="))) {
			href += "#tx-search-title";
		}
		return href;
	}

	// course ID from ?id=, null when missing or not a number
	private static Integer courseId(HttpServletRequest request) {
		try {
			return Integer.valueOf(request.getParameter("id"));
		} catch (NumberFormatException e) {
			return null;
		}
	}

	// page is null when loadError is set, the page then shows only the error
	private void show(HttpServletRequest request, HttpServletResponse response, CoursePage page, int status,
			String loadError) throws ServletException, IOException {
		HttpSession session = request.getSession();
		String email = (String) session.getAttribute("email");
		Integer studentId = (Integer) session.getAttribute("studentId");
		boolean signedIn = email != null;

		// visitor sign-in links use this, next brings student back to same course and section
		String nextPath = "/course.jsp";
		if (request.getQueryString() != null) {
			nextPath = nextPath + "?" + request.getQueryString();
		}

		PlanAvailability availability = null;
		if (signedIn && page != null) {
			try {
				availability = PlanAvailability.read(studentId == null ? 0 : studentId);
			} catch (SQLException e) {
				getServletContext().log("Could not check plan prerequisites.", e);
			}
		}

		// Enrollment card says each thing once: Completed checkbox already shows a passed course,
		// and "No active section" already explains why there is nothing to plan
		boolean showPlanAction = page != null && !page.isCompleted()
				&& !(page.getSection() == null && availability != null
						&& availability.isOnlyMissingSession(page.getCourse().getCourseId(), 0));

		request.setAttribute("coursePage", page);
		request.setAttribute("showPlanAction", showPlanAction);
		request.setAttribute("loadError", loadError);
		request.setAttribute("signedIn", signedIn);
		request.setAttribute("canEdit", studentId != null);
		request.setAttribute("email", email);
		request.setAttribute("nextPath", nextPath);
		request.setAttribute("backHref", backHref(request));
		// links to other courses and Completed form pass these on, so Back still works after them
		request.setAttribute("courseParams", fromParam(request) + placeParams(request));
		request.setAttribute("signInHref",
				request.getContextPath() + "/login?next=" + URLEncoder.encode(nextPath, StandardCharsets.UTF_8));
		request.setAttribute("planAvailability", availability);
		if (status != HttpServletResponse.SC_OK) {
			response.setStatus(status);
		}
		request.getRequestDispatcher(VIEW).forward(request, response);
	}
}

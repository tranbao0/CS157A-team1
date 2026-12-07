<%@ page import="com.coursecraft.service.PlanAvailability" %>
<%@ page import="com.coursecraft.model.TranscriptCourse" %>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page import="java.sql.Connection, java.sql.PreparedStatement, java.sql.ResultSet, java.sql.SQLException" %>
<%@ page import="java.net.URLEncoder, java.nio.charset.StandardCharsets" %>
<%@ page import="java.util.ArrayList, java.util.List" %>
<%@ page import="com.coursecraft.util.Db" %>
<%@ page import="com.coursecraft.dao.TermDao" %>
<%@ page import="com.coursecraft.model.Term" %>
<%@ page import="com.coursecraft.service.TranscriptService" %>
<%@ page import="com.coursecraft.service.PlanService" %>
<%@ taglib prefix="cc" tagdir="/WEB-INF/tags" %>
<%@ page import="com.coursecraft.service.ProfileService" %>
<%@ page import="com.coursecraft.model.StudentProfile" %>
<%@ page import="com.coursecraft.web.RegisterServlet" %>
<%-- Catalog. Browser, Tomcat, MySQL. --%>
<%-- TODO: move query to a servlet --%>
<%!
	// Escapes HTML.
	private static String esc(String value) {
		if (value == null) return "";
		StringBuilder out = new StringBuilder(value.length());
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			switch (c) {
				case '&':  out.append("&amp;");  break;
				case '<':  out.append("&lt;");   break;
				case '>':  out.append("&gt;");   break;
				case '"':  out.append("&quot;"); break;
				case '\'': out.append("&#39;");  break;
				default:   out.append(c);
			}
		}
		return out.toString();
	}

	// checked term, open filter and encoded search text, course links carry them too
	private static String catalogParams(int termId, boolean openOnly, String query) {
		String params = "term=" + termId;
		if (openOnly) {
			params += "&open=1";
		}
		if (!query.isEmpty()) {
			params += "&q=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
		}
		return params;
	}

	private static String catalogHref(String context, int termId, boolean openOnly, String query) {
		return context + "/catalog.jsp?" + catalogParams(termId, openOnly, query);
	}
%>
<%
	String context = request.getContextPath();
	String email = (String) session.getAttribute("email");
	boolean signedIn = email != null;

	// Guests have no student ID.
	int studentId = 0;
	if (signedIn) {
		Integer sessionStudent = (Integer) session.getAttribute("studentId");
		if (sessionStudent != null) {
			studentId = sessionStudent;
		}
	}

	// visitor + Plan links go to sign-in, next brings student back to this exact page and filters
	String nextPath = "/catalog.jsp";
	if (request.getQueryString() != null) {
		nextPath = nextPath + "?" + request.getQueryString();
	}
	String signInHref = context + "/login?next=" + URLEncoder.encode(nextPath, StandardCharsets.UTF_8);

	String query = request.getParameter("q");
	query = query == null ? "" : query.trim();

	boolean openOnly = "1".equals(request.getParameter("open"));
    boolean completedTab = "completed".equals(request.getParameter("rail"));
    String railValue = "plan";
    if (completedTab) {
        railValue = "completed";
    }
    String openValue = "0";
    if (openOnly) {
        openValue = "1";
    }

	String loadError = null;
	// terms not over yet that have active section, in time order, first one is default
	List<Term> terms = new ArrayList<>();
	try (Connection connection = Db.getConnection()) {
		terms = new TermDao().findWithSections(connection);
	} catch (SQLException e) {
		getServletContext().log("Catalog terms query failed", e);
		loadError = "Could not read the catalog. Check that MySQL is running and that "
				+ "schema.sql and seed.sql have both been loaded.";
	}

	// ?term= has to match term from list, anything else gets first term
	String requestedTerm = request.getParameter("term");
	Term chosenTerm = null;
	for (Term term : terms) {
		if (String.valueOf(term.getTermId()).equals(requestedTerm)) {
			chosenTerm = term;
			break;
		}
	}
	if (chosenTerm == null && !terms.isEmpty()) {
		chosenTerm = terms.get(0);
	}
	// no term at all leaves ID 0, page then skips catalog query
	int termId = 0;
	String termLabel = "";
	if (chosenTerm != null) {
		termId = chosenTerm.getTermId();
		termLabel = chosenTerm.getLabel();
	}

	// course page builds its Back link from these
	String courseParams = "&" + catalogParams(termId, openOnly, query);
	// completedCourses.tag reads this one, its links sit in Completed courses tab, so Back opens that tab
	request.setAttribute("courseParams", courseParams + "&rail=completed");

	// Filters are fixed text. User input is bound, never concatenated.
	StringBuilder sql = new StringBuilder(
		"SELECT c.course_id, s.section_id, s.session_id, s.class_number, c.subject, c.course_number, s.section_code, "
		+ "       c.title, c.units, s.mode_of_instruction, s.type, "
		+ "       (SELECT e.open_seats FROM enrollment_snapshots e "
		+ "        WHERE e.section_id = s.section_id "
		+ "        ORDER BY e.captured_at DESC LIMIT 1) AS open_seats, "
		+ "       (SELECT b.risk_level FROM bottleneck_scores b "
		+ "        WHERE b.course_id = c.course_id AND b.term_id = se.term_id "
		+ "          AND EXISTS (SELECT 1 FROM sections s2 "
		+ "                      JOIN sessions se2 ON se2.session_id = s2.session_id "
		+ "                      JOIN enrollment_snapshots es2 ON es2.section_id = s2.section_id "
		+ "                      WHERE s2.course_id = b.course_id "
		+ "                        AND se2.term_id = b.term_id "
		+ "                        AND s2.status = 'Active') "
		+ "        ORDER BY b.computed_at DESC, b.score_id DESC LIMIT 1) AS risk_level "
		+ "FROM courses c "
		+ "JOIN sections s ON c.course_id = s.course_id "
		+ "JOIN sessions se ON se.session_id = s.session_id "
		+ "WHERE se.term_id = ? AND se.end_date >= CURDATE() AND s.status = 'Active'");

	// Parameters include the numeric term ID and the search text.
	List<Object> params = new ArrayList<>();
	params.add(termId);

	if (!query.isEmpty()) {
		sql.append(" AND (CONCAT(c.subject, ' ', c.course_number) LIKE ?"
				+ " OR c.title LIKE ?)");
		String like = "%" + query + "%";
		params.add(like);
		params.add(like);
	}

	if (openOnly) {
		sql.append(" HAVING open_seats > 0");
	}

	sql.append(" ORDER BY c.subject, CAST(c.course_number AS UNSIGNED), c.course_number, s.section_code");
%>
<%
	// runs before HTML, site header shows row count
	List<String[]> rows = new ArrayList<>();

	if (termId != 0) {
		// Closes on failure too.
		try (Connection connection = Db.getConnection();
				PreparedStatement statement = connection.prepareStatement(sql.toString())) {

			for (int i = 0; i < params.size(); i++) {
				statement.setObject(i + 1, params.get(i));
			}

			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					rows.add(new String[] {
						result.getString("subject") + " " + result.getString("course_number"),
						result.getString("section_code"),
						String.valueOf(result.getInt("class_number")),
						result.getString("title"),
						String.valueOf(result.getDouble("units")),
						result.getString("mode_of_instruction"),
						result.getString("type"),
						result.getString("open_seats"), // null if no snapshot yet
						String.valueOf(result.getInt("course_id")),
						String.valueOf(result.getInt("section_id")),
						result.getString("risk_level"), // null if course is not scored
						String.valueOf(result.getInt("session_id")) // + Plan button sends this with course_id
					});
				}
			}
		} catch (SQLException e) {
			getServletContext().log("Catalog query failed", e);
			if (loadError == null) {
				loadError = "Could not read the catalog. Check that MySQL is running and that "
						+ "schema.sql and seed.sql have both been loaded.";
			}
		}
	}
%>
<%
    PlanAvailability planAvailability = null;
    if (signedIn) {
        try {
            planAvailability = PlanAvailability.read(studentId);
        } catch (SQLException e) {
            getServletContext().log("Could not check plan prerequisites.", e);
        }
    }
%>
<!DOCTYPE html>
<html lang="en">
<head>
	<meta charset="UTF-8">
	<meta name="viewport" content="width=device-width, initial-scale=1">
	<title>Course catalog - CourseCraft</title>
	<%@ include file="/WEB-INF/jspf/head.jspf" %>
</head>
<body>

<a class="skip-link" href="#catalog">Skip to catalog</a>

<%-- Navigation stays available while the catalog controls scroll with the page. --%>
<% request.setAttribute("navPage", "catalog"); %>
<header class="site-header">
<%@ include file="/WEB-INF/jspf/topbar.jspf" %>
</header>
<% String planMessage = (String) session.getAttribute("planMessage");
   session.removeAttribute("planMessage");
   if (planMessage != null) { %>
<p class="banner" role="status"><%= esc(planMessage) %></p>
<% } %>

	<div class="pagehead">
		<div class="pagehead__text">
			<h1 id="catalog-title" data-term="<%= termId %>" class="pagehead__title"><% if (termId != 0) { %><span class="pagehead__term"><%= esc(termLabel) %></span> course catalog<% } else { %>Course catalog<% } %></h1>
			<%-- TODO: show scrape date --%>
			<p id="catalog-count" class="pagehead__meta" aria-live="polite"><%= rows.size() %> section<% if (rows.size() != 1) { %>s<% } %> &middot; sample data</p>
            <div id="catalog-planning"><% if (termId != 0) { %><p class="pagehead__meta">Planning for <strong><%= esc(termLabel) %></strong>. + Plan adds the course's listed session in this term.</p><% } %></div>
		</div>
		<div class="filterbar">
<% if (!terms.isEmpty()) { %>
			<%-- one term picker; catalog-filter.js swaps the table on change, without JavaScript Show sends the form --%>
			<form id="catalog-term-form" class="filterbar__term" method="get" action="<%= context %>/catalog.jsp">
				<label class="visually-hidden" for="catalog-term">Planning term</label>
				<select class="search-input field__select" data-menu id="catalog-term" name="term">
<% for (Term term : terms) { %>
					<option value="<%= term.getTermId() %>"<% if (term.getTermId() == termId) { %> selected<% } %>><%= esc(term.getLabel()) %></option>
<% } %>
				</select>
				<input type="hidden" id="catalog-term-open" data-catalog-sync="value disabled" name="open" value="1"<% if (!openOnly) { %> disabled<% } %>>
				<input type="hidden" id="catalog-term-q" data-catalog-sync="value disabled" name="q" value="<%= esc(query) %>"<% if (query.isEmpty()) { %> disabled<% } %>>
				<noscript><button class="btn" type="submit">Show</button></noscript>
			</form>
<% } %>
<% if (termId != 0) { %>
			<%-- filter reads as a checkbox, so it never looks like a term choice --%>
			<a id="catalog-open" data-catalog-filter data-catalog-sync="href class aria-current" class="filter-check<% if (openOnly) { %> is-on<% } %>"
			   href="<%= esc(catalogHref(context, termId, !openOnly, query)) %>"<% if (openOnly) { %> aria-current="true"<% } %>>Open seats only</a>
<% } %>
            <a id="catalog-completed" data-catalog-sync="href" class="chip catalog-completed-link" data-open-completed href="<%= esc(catalogHref(context, termId, openOnly, query)) %>&amp;rail=completed#catalog-rail">Completed courses</a>
			<form id="catalog-search" class="search-form" role="search" method="get" action="<%= context %>/catalog.jsp">
				<label class="visually-hidden" for="q">Search courses</label>
				<input class="search-input" id="q" name="q" type="search"
				       placeholder="Search course or title"
				       value="<%= esc(query) %>">
				<input type="hidden" id="catalog-search-term" data-catalog-sync="value disabled" name="term" value="<%= termId %>"<% if (termId == 0) { %> disabled<% } %>>
				<input type="hidden" id="catalog-search-open" data-catalog-sync="value disabled" name="open" value="1"<% if (!openOnly) { %> disabled<% } %>>
				<input type="hidden" id="catalog-search-rail" data-catalog-sync="value" name="rail" value="<%= railValue %>">
				<button class="btn" type="submit">Search</button>
			</form>
		</div>
	</div>

<main class="layout" id="catalog">
	<div id="catalog-results" class="catalog-wrap" data-signed-in="<%= signedIn %>">
<% if (loadError != null) { %>
		<div class="banner banner--error" role="alert"><%= esc(loadError) %></div>
<% } else if (terms.isEmpty()) { %>
		<div class="state">
			<h2 class="state__title">No sections listed yet</h2>
			<p class="state__body">No term has a class schedule right now.</p>
		</div>
<% } else if (rows.isEmpty()) { %>
		<div class="state">
			<h2 class="state__title">No sections match your search</h2>
			<p class="state__body">Try a course code like CS 146, or clear your filters.</p>
		</div>
<% } else { %>
		<table role="table" class="catalog">
			<thead role="rowgroup">
				<tr role="row">
					<th role="columnheader" class="col-section" scope="col">Section</th>
					<th role="columnheader" class="col-title" scope="col">Course title</th>
					<th role="columnheader" class="col-when" scope="col">Mode</th>
					<th role="columnheader" class="col-instructor" scope="col">Type</th>
					<th role="columnheader" class="col-seats" scope="col">Seats</th>
					<th role="columnheader" class="col-risk" scope="col">Risk</th>
					<th role="columnheader" class="col-action" scope="col"><span class="visually-hidden">Add</span></th>
				</tr>
			</thead>
			<tbody role="rowgroup">
<%
		for (String[] row : rows) {
			boolean full = "0".equals(row[7]);
%>
				<tr role="row">
					<td role="cell" class="col-section">
						<a class="course-link" href="<%= context %>/course.jsp?id=<%= esc(row[8]) %>&amp;section=<%= esc(row[9]) %><%= esc(courseParams) %>">
							<span class="section-code"><%= esc(row[0]) %> (<%= esc(row[1]) %>)</span>
						</a>
						<span class="section-num"><%= esc(row[2]) %></span>
					</td>
					<td role="cell" class="col-title">
						<a class="course-link" href="<%= context %>/course.jsp?id=<%= esc(row[8]) %>&amp;section=<%= esc(row[9]) %><%= esc(courseParams) %>">
							<span class="course-title"><%= esc(row[3]) %></span>
						</a>
						<span class="course-meta"><%= esc(row[4]) %> units</span>
					</td>
					<td role="cell" class="col-when cell-muted"><%= esc(row[5]) %></td>
					<td role="cell" class="col-instructor cell-muted"><%= esc(row[6]) %></td>
					<td role="cell" class="col-seats">
						<span class="seats<%= full ? " seats--none" : "" %>"><%= esc(row[7]) %></span>
					</td>
					<td role="cell" class="col-risk">
						<div class="risk-cell">
<% if (row[10] == null) { %>
							<span class="cell-muted">Not scored</span>
<% } else { %>
							<span class="risk risk--<%= esc(row[10].toLowerCase()) %>"><%= esc(row[10]) %> risk</span>
<% } %>
						</div>
					</td>
					<td role="cell" class="col-action">
<cc:planAction buttonClass="btn btn--sm" courseId="<%= row[8] %>" sessionId="<%= row[11] %>"
                            actionId='<%= "plan-section-" + row[9] %>' signedIn="<%= signedIn %>"
                            signInHref="<%= signInHref %>" returnTo="<%= nextPath %>" availability="<%= planAvailability %>"/>
					</td>
				</tr>
<%
		}
%>
			</tbody>
		</table>
<% } %>
	</div>

	<aside class="rail">
		<%-- stack keeps cards and art together, so they center as one group in right column --%>
		<div class="rail__stack">
<%@ include file="/WEB-INF/jspf/rail-art.jspf" %>
		<div class="rail__cards">
        <section class="card catalog-rail" id="catalog-rail" aria-label="Catalog tools">
            <nav class="catalog-rail-tabs" aria-label="Catalog tools">
                <a id="rail-tab-plan" data-catalog-sync="href" href="<%= esc(catalogHref(context, termId, openOnly, query)) %>#catalog-rail" data-rail-tab="plan" aria-controls="rail-plan"<% if (!completedTab) { %> aria-current="page"<% } %>>Plan</a>
                <a id="rail-tab-completed" data-catalog-sync="href" href="<%= esc(catalogHref(context, termId, openOnly, query)) %>&amp;rail=completed#catalog-rail" data-rail-tab="completed" aria-controls="rail-completed"<% if (completedTab) { %> aria-current="page"<% } %>>Completed courses</a>
            </nav>
            <div id="rail-plan" aria-labelledby="rail-tab-plan"<% if (completedTab) { %> hidden<% } %>>
<% if (signedIn) {
    boolean planLoaded = false;
    if (loadError == null && planAvailability != null && planAvailability.hasStudent()) {
        try {
            request.setAttribute("planTerms", new PlanService().summarize(studentId));
            planLoaded = true;
        } catch (SQLException e) {
            getServletContext().log("Could not load plan.", e);
        }
    }
%>
                <div class="plan-summary" id="plan-summary">
<% if (planLoaded) { %>
                    <jsp:include page="/WEB-INF/plan-summary.jsp"/>
<% } else { %>
                    <p class="card__body">Could not load your plan. Try reloading the page.</p>
<% } %>
                </div>
<% } else { %>
                <cc:railEmpty title="Start your plan"
                    text="Sign in to add courses from the catalog. Your saved courses appear here by term."
                    linkId="catalog-plan-sign-in" href="<%= signInHref %>" action="Sign in"/>
<% } %>
            </div>
            <div class="completed-panel" id="rail-completed" aria-labelledby="rail-tab-completed"<% if (!completedTab) { %> hidden<% } %>>
<% if (signedIn) {
    boolean completedLoaded = false;
    boolean hasCompletedCourses = false;
    if (loadError == null) {
        try {
            List<TranscriptCourse> completedCourses = new TranscriptService().listCourses(studentId);
            request.setAttribute("completedCourses", completedCourses);
            for (TranscriptCourse course : completedCourses) {
                if (course.isPassed()) { hasCompletedCourses = true; }
            }
            completedLoaded = true;
        } catch (SQLException e) {
            getServletContext().log("Could not load completed courses.", e);
        }
    }
    if (completedLoaded && !hasCompletedCourses) {
%>
            <cc:railEmpty title="Add your completed courses"
                text="No completed courses yet. Upload a transcript or add courses on My transcript to check your prerequisites."
                href='<%= context + "/transcript" %>' action="Open my transcript"/>
<% } else if (completedLoaded) { %>
            <form id="transcript-form" method="post" action="<%= context %>/transcript">
                <input type="hidden" name="returnTo" value="catalog">
                <input type="hidden" id="catalog-transcript-term" data-catalog-sync="value" name="term" value="<%= termId %>">
                <input type="hidden" id="catalog-transcript-open" data-catalog-sync="value" name="open" value="<%= openValue %>">
                <input type="hidden" id="catalog-transcript-q" data-catalog-sync="value" name="q" value="<%= esc(query) %>">
            </form>
            <cc:completedCourses courses="${completedCourses}"/>
            <div class="completed-actions">
                <button class="btn btn--ghost" type="button" id="progress-edit" aria-pressed="false" hidden>Edit completed courses</button>
                <p class="tx-group__note" id="progress-edit-help">Clear a tick to remove a completion.</p>
                <button class="btn" type="submit" form="transcript-form" id="progress-save">Save changes</button>
            </div>
            <a class="btn btn--block" href="<%= context %>/transcript#completed-courses">Open my transcript</a>
            <a class="course-link completed-upload" href="<%= context %>/transcript">Upload transcript or add courses</a>
<% } else { %>
            <p class="card__body">Could not load completed courses. Try reloading the page.</p>
<% } %>
<% } else { %>
            <cc:railEmpty title="Add your completed courses"
                text="Sign in to upload a transcript or add completed courses on My transcript."
                linkId="catalog-completed-sign-in" href='<%= context + "/login?next=" + URLEncoder.encode(catalogHref("", termId, openOnly, query) + "&rail=completed#catalog-rail", StandardCharsets.UTF_8) %>' action="Sign in"/>
<% } %>
            </div>
        </section>
		</div>
		</div>
	</aside>
</main>
<%@ include file="/WEB-INF/jspf/footer.jspf" %>
<% if (signedIn) {
    request.setAttribute("toastText", session.getAttribute("transcriptSaved"));
    session.removeAttribute("transcriptSaved");
} %>
<%@ include file="/WEB-INF/jspf/toast.jspf" %>


<%
	// sign-up leaves flag once, so dialog shows only on first catalog visit after new account
	boolean getStarted = false;
	// with database down flag stays, so dialog shows on next catalog visit that works
	if (signedIn && loadError == null && session.getAttribute(RegisterServlet.GET_STARTED_FLAG) != null) {
		// profile form needs same lists /profile loads, ProfileService does SQL
		ProfileService profileService = new ProfileService();
		try {
			StudentProfile startProfile = profileService.load(studentId);
			request.setAttribute("profile", startProfile);
			request.setAttribute("roadmaps", profileService.listRoadmaps(startProfile.getRoadmapId()));
			request.setAttribute("terms", profileService.listTerms(startProfile.getGradTermId()));
			request.setAttribute("categories", profileService.listCategories());
			// every list loaded, so dialog shows now and flag is used up
			session.removeAttribute(RegisterServlet.GET_STARTED_FLAG);
			getStarted = true;
		} catch (SQLException e) {
			getServletContext().log("Could not load profile form.", e);
		}
		request.setAttribute("profileReturnTo", "catalog");
	}
%>
<% if (getStarted) { %>
<%-- get-started.js opens dialog as modal, Esc or Skip for now closes it, Profile page has same form later --%>
<dialog class="get-started" id="get-started" aria-labelledby="get-started-title">
	<%-- Skip sits next to title, so student sees way out as soon as dialog opens, even on short screens --%>
	<div class="get-started__head">
		<h2 class="get-started__title" id="get-started-title">Welcome to CourseCraft</h2>
		<%-- method="dialog" closes dialog without sending anything to server --%>
		<form method="dialog" class="get-started__skip">
			<button type="submit" class="btn btn--sm btn--ghost">Skip for now</button>
		</form>
	</div>
	<p class="get-started__lede">Tell us your major, graduation term and SJSU placement. CourseCraft uses them to check prerequisites and build your plan. You can change them any time on Profile.</p>
<%@ include file="/WEB-INF/jspf/profile-form.jspf" %>
</dialog>
<script src="<%= context %>/js/get-started.js" defer></script>
<% } %>

<script src="<%= context %>/js/toast.js" defer></script>
<script src="<%= context %>/js/header.js" defer></script>
<script src="<%= context %>/js/plan-add.js" defer></script>
<script src="<%= context %>/js/progress.js" defer></script>
<script src="<%= context %>/js/catalog-rail.js" defer></script>
<script src="<%= context %>/js/select-menu.js" defer></script>
<script src="<%= context %>/js/catalog-filter.js" defer></script>
<script src="<%= context %>/js/plan-summary.js" defer></script>
</body>
</html>

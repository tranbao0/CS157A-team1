<%@ taglib prefix="cc" tagdir="/WEB-INF/tags" %>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page import="java.util.List" %>
<%@ page import="com.coursecraft.model.CourseDetail, com.coursecraft.model.CourseLink, com.coursecraft.model.CoursePage" %>
<%@ page import="com.coursecraft.model.CoursePrerequisiteGroup, com.coursecraft.model.CourseSection" %>
<%@ page import="com.coursecraft.service.PlanAvailability" %>
<%-- Course detail. CourseServlet loads the data (see CourseService), this page only shows it. --%>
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

	// en dash for value that has no snapshot yet
	private static String orDash(String value) {
		if (value == null) {
			return "–";
		}
		return esc(value);
	}
%>
<%
	String context = request.getContextPath();

	// set by CourseServlet
	CoursePage coursePage = (CoursePage) request.getAttribute("coursePage");
	String loadError = (String) request.getAttribute("loadError");
	String email = (String) request.getAttribute("email");
	boolean signedIn = (Boolean) request.getAttribute("signedIn");
	boolean canEdit = (Boolean) request.getAttribute("canEdit");
	String nextPath = (String) request.getAttribute("nextPath");
	String signInHref = (String) request.getAttribute("signInHref");
	String backHref = (String) request.getAttribute("backHref");
	String courseParams = (String) request.getAttribute("courseParams");
	PlanAvailability planAvailability = (PlanAvailability) request.getAttribute("planAvailability");
	boolean showPlanAction = (Boolean) request.getAttribute("showPlanAction");

	CourseDetail course = coursePage == null ? null : coursePage.getCourse();
	CourseSection section = coursePage == null ? null : coursePage.getSection();
	String riskLevel = coursePage == null ? null : coursePage.getRiskLevel();
	String riskReason = coursePage == null ? null : coursePage.getRiskReason();

	// CS 146 Sec-01 Data Structures and Algorithms. Code gets the marker, like the term on the catalog.
	String code = "Course";
	String rest = "";
	if (course != null) {
		code = course.getCode();
		rest = (section == null ? "" : " Sec-" + section.getSectionCode()) + " " + course.getTitle();
	}
%>
<!DOCTYPE html>
<html lang="en">
<head>
	<meta charset="UTF-8">
	<meta name="viewport" content="width=device-width, initial-scale=1">
	<title><%= esc(code + rest) %> - CourseCraft</title>
	<%@ include file="/WEB-INF/jspf/head.jspf" %>
</head>
<body>

<a class="skip-link" href="#main">Skip to main content</a>

<%-- page uses shared top bar like catalog, so nav and sign-in links match every other page --%>
<% request.setAttribute("navPage", "catalog"); %>
<header class="site-header">
<%@ include file="/WEB-INF/jspf/topbar.jspf" %>
</header>
<% String planMessage = (String) session.getAttribute("planMessage");
   session.removeAttribute("planMessage");
   if (planMessage != null) { %>
<p class="banner" role="status"><%= esc(planMessage) %></p>
<% } %>


<%-- page head and detail columns share one main element, so skip link lands on course title --%>
<main id="main">
<div class="pagehead">
	<div class="pagehead__text">
		<p class="pagehead__back"><a class="btn btn--sm" href="<%= esc(backHref) %>">&larr; Back</a></p>
<% if (loadError == null) { %>
		<div class="titlerow">
			<h1 class="pagehead__title"><span class="pagehead__term"><%= esc(code) %></span><%= esc(rest) %></h1>
<% if (riskLevel == null) { %>
			<span class="cell-muted">Not scored</span>
<% } else { %>
			<span class="risk risk--<%= esc(riskLevel.toLowerCase()) %>"><%= esc(riskLevel) %> risk</span>
			<span class="titlerow__note"><%= esc(riskReason) %> &middot; Sample data</span>
<% } %>
		</div>
		<p class="detail-desc"><%= course.getDescription() == null ? "No description available." : esc(course.getDescription()) %></p>
<% } else { %>
		<h1 class="pagehead__title">Course</h1>
<% } %>
	</div>
</div>

<div class="layout layout--detail">
<% if (loadError != null) { %>
	<div class="detail">
		<div class="banner banner--error" role="alert"><%= esc(loadError) %></div>
	</div>
<% } else { %>
	<div class="detail">
		<dl class="detail-facts">
			<dt>Units</dt>
			<dd><%= esc(course.getUnits()) %></dd>

			<dt>Fulfills</dt>
			<dd><%= course.getGeAreaCode() == null ? "None"
				: "Area " + esc(course.getGeAreaCode()) + " - " + esc(course.getGeName()) %></dd>

			<dt>Prerequisite(s)</dt>
			<dd>
<% // every UD GE course, and CS 100W, needs core GE and upper division standing, see UpperDivisionGeRule
   List<CoursePrerequisiteGroup> groups = coursePage.getPrerequisiteGroups();
   boolean udGe = coursePage.isUpperDivisionGe();
   if (udGe) { %>
				Completion of core GE and upper division standing (60 units)<% if (!groups.isEmpty()) { %>, <em>and</em> <% } %>
<% } %>
<% if (groups.isEmpty()) { %>
<%   if (!udGe) { %>
				None
<%   } %>
<% } else { %>
<%
// group with no option at all prints nothing, shownGroups keeps "and" only between groups that print
int shownGroups = 0;
for (CoursePrerequisiteGroup group : groups) {
	if (group.isEmpty()) {
		continue;
	}
	shownGroups++; %>
				<% if (shownGroups > 1) { %> <em>and</em> <% } %><%
	List<CourseLink> options = group.getCourses();
	for (int i = 0; i < options.size(); i++) {
		CourseLink pre = options.get(i); %><% if (i > 0) { %> <em>or</em> <% } %><a class="course-link" href="<%= context %>/course.jsp?id=<%= pre.getCourseId() %><%= esc(courseParams) %>"><%= esc(pre.getSubject()) %> <%= esc(pre.getCourseNumber()) %></a><%
	}
	if (!group.getPlacements().isEmpty()) {
		if (!options.isEmpty()) { %> <em>or</em> <% }
		%>placement <%= esc(String.join(", ", group.getPlacements())) %><%
	} %>
<% } %>
<% } %>
			</dd>

<% List<CourseLink> closedBy = coursePage.getClosedBy();
   if (!closedBy.isEmpty()) { %>
			<dt>Not open to students who completed</dt>
			<dd>
<%   for (int i = 0; i < closedBy.size(); i++) {
		CourseLink other = closedBy.get(i); %><% if (i > 0) { %> <em>or</em> <% } %><a class="course-link" href="<%= context %>/course.jsp?id=<%= other.getCourseId() %><%= esc(courseParams) %>"><%= esc(other.getSubject()) %> <%= esc(other.getCourseNumber()) %></a><%
	} %>
			</dd>
<% } %>

			<dt>Is a prerequisite for</dt>
			<dd>
<% List<CourseLink> dependents = coursePage.getDependents();
   if (dependents.isEmpty()) { %>
				None
<% } else { %>
<% for (int i = 0; i < dependents.size(); i++) {
	CourseLink dep = dependents.get(i); %><%= i > 0 ? ", " : "" %><a class="course-link" href="<%= context %>/course.jsp?id=<%= dep.getCourseId() %><%= esc(courseParams) %>"><%= esc(dep.getSubject()) %> <%= esc(dep.getCourseNumber()) %></a><%
} %>
<% } %>
			</dd>
		</dl>
	</div>

	<aside class="rail">
		<div class="card">
			<h2 class="card__title">Enrollment<% if (section != null) { %> <span class="card__term"><%= esc(section.getTermLabel()) %></span><% } %></h2>
<% if (section == null) { %>
			<p class="card__body">No active section for this course.</p>
<% } else { %>
			<div class="card__row"><span>Class capacity</span><span><%= orDash(section.getSeatCapacity()) %></span></div>
			<div class="card__row"><span>Available seats</span><span><%= orDash(section.getOpenSeats()) %></span></div>
			<div class="card__row"><span>Waitlist</span><span><%= orDash(section.getWaitlistCount()) %></span></div>
<% } %>
			<%-- actions sit under seat numbers, so student sees seats right where they decide to plan --%>
			<form class="detail-actions" method="post"
			      action="<%= context %>/course.jsp?id=<%= course.getCourseId() %><%= section == null ? "" : "&amp;section=" + section.getSectionId() %><%= esc(courseParams) %>">
<% if (!signedIn) { %>
				<%-- visitor gets sign-in link here, checkbox below stays out since visitor cannot use it --%>
				<a class="detail-actions__hint" href="<%= esc(signInHref) %>">Sign in to mark courses completed</a>
<% } else if (!canEdit) { %>
				<span class="detail-actions__hint">No student account for <%= esc(email) %></span>
<% } %>
<% if (signedIn) { %>
				<label class="check<%= canEdit ? "" : " is-disabled" %>">
					<%-- Ticking or unticking saves right away. The button is for browsers without JavaScript. --%>
					<input type="checkbox" name="completed" value="1"<%= coursePage.isCompleted() ? " checked" : "" %><%= canEdit ? "" : " disabled" %>
					       onchange="this.form.submit()">
					<span>Completed</span>
				</label>
				<noscript><button class="btn" type="submit">Save</button></noscript>
<% } %>
            </form>
<% if (showPlanAction) { %>
            <cc:planAction buttonClass="btn btn--primary" courseId='<%= String.valueOf(course.getCourseId()) %>'
                sessionId='<%= section == null ? "0" : String.valueOf(section.getSessionId()) %>'
                actionId="plan-course" signedIn="<%= signedIn %>" signInHref="<%= signInHref %>"
                returnTo="<%= nextPath %>" availability="<%= planAvailability %>"/>
<% } %>
		</div>
	</aside>
<% } %>
</div>
</main>
<%@ include file="/WEB-INF/jspf/footer.jspf" %>
<%@ include file="/WEB-INF/jspf/toast.jspf" %>



<script src="<%= context %>/js/toast.js" defer></script>
<script src="<%= context %>/js/header.js" defer></script>
<script src="<%= context %>/js/plan-add.js" defer></script>

</body>
</html>

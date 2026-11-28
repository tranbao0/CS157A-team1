<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!DOCTYPE html>
<html lang="en">
<head>
	<meta charset="UTF-8">
	<meta name="viewport" content="width=device-width, initial-scale=1">
	<title>Edit Section - CourseCraft</title>
	<%@ include file="/WEB-INF/jspf/head.jspf" %>
	<script src="${pageContext.request.contextPath}/js/header.js" defer></script>
	<style>
		.admin-wrap { max-width: 64rem; margin: 2rem auto 4rem; padding: 0 1.25rem; }
		.admin-bar { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 1rem; margin-bottom: 1.25rem; }
		.admin-card { background: var(--surface, #fff); border: 1px solid var(--line, #d8dee8); border-radius: var(--r-md, 10px); padding: 1.25rem; margin-bottom: 1.5rem; }
		.admin-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(11rem, 1fr)); gap: .85rem; }
		.admin-table-wrap { overflow-x: auto; }
		.admin-table { width: 100%; border-collapse: collapse; font-size: .95rem; }
		.admin-table th, .admin-table td { text-align: left; padding: .55rem .5rem; border-bottom: 1px solid var(--line, #e2e8f0); vertical-align: middle; }
		.admin-actions { display: flex; flex-wrap: wrap; gap: .4rem; align-items: center; }
		.admin-num { width: 5.5rem; }
		.admin-muted { color: var(--ink-3, #5f6b7a); font-size: .85rem; }
	</style>
</head>
<body>

<a class="skip-link" href="#main">Skip to main content</a>

<% request.setAttribute("navPage", "admin"); %>
<header class="site-header">
<%@ include file="/WEB-INF/jspf/topbar.jspf" %>
</header>

<main class="admin-wrap" id="main">
	<div class="admin-bar">
		<div>
			<h1><c:out value="${section.courseCode}"/> &mdash; Section <c:out value="${section.sectionCode}"/></h1>
			<p class="admin-muted">
				<c:out value="${section.courseTitle}"/> &middot;
				<c:out value="${section.sessionLabel}"/> &middot;
				Status: <strong><c:out value="${section.status}"/></strong>
			</p>
		</div>

		<div class="admin-actions">
			<a class="btn" href="${pageContext.request.contextPath}/admin/sections?termId=${section.termId}">&larr; Back to term</a>
			<form method="post" action="${pageContext.request.contextPath}/admin/sections">
				<input type="hidden" name="sectionId" value="${section.sectionId}">
				<input type="hidden" name="returnTo" value="detail">
				<c:choose>
					<c:when test="${section.active}">
						<input type="hidden" name="action" value="cancelSection">
						<button type="submit" class="btn">Cancel section</button>
					</c:when>
					<c:otherwise>
						<input type="hidden" name="action" value="reactivateSection">
						<button type="submit" class="btn btn--primary">Reactivate section</button>
					</c:otherwise>
				</c:choose>
			</form>
		</div>
	</div>

	<c:if test="${not empty adminMessage}">
		<div class="banner banner--ok" role="status"><c:out value="${adminMessage}"/></div>
	</c:if>
	<c:if test="${not empty adminError}">
		<div class="banner banner--error" role="alert"><c:out value="${adminError}"/></div>
	</c:if>

	<section class="admin-card">
		<h2>Section details</h2>
		<form method="post" action="${pageContext.request.contextPath}/admin/sections" class="stack">
			<input type="hidden" name="action" value="updateSection">
			<input type="hidden" name="sectionId" value="${section.sectionId}">

			<div class="admin-grid">
				<div class="field">
					<label class="field__label" for="edit-course">Course</label>
					<select class="field__input field__select" id="edit-course" name="courseId" required>
						<c:forEach var="course" items="${courses}">
							<option value="${course.courseId}"<c:if test="${course.courseId == section.courseId}"> selected</c:if>>
								<c:out value="${course.code}"/>
							</option>
						</c:forEach>
					</select>
				</div>

				<div class="field">
					<label class="field__label" for="edit-session">Session</label>
					<select class="field__input field__select" id="edit-session" name="sessionId" required>
						<c:forEach var="sess" items="${sessions}">
							<option value="${sess.sessionId}"<c:if test="${sess.sessionId == section.sessionId}"> selected</c:if>>
								<c:out value="${sess.label}"/>
							</option>
						</c:forEach>
					</select>
				</div>

				<div class="field">
					<label class="field__label" for="edit-class-num">Class number</label>
					<input class="field__input" type="number" id="edit-class-num" name="classNumber" min="1" value="${section.classNumber}" required>
				</div>

				<div class="field">
					<label class="field__label" for="edit-sec-code">Section code</label>
					<input class="field__input" type="text" id="edit-sec-code" name="sectionCode" maxlength="6" value="<c:out value='${section.sectionCode}'/>" required>
				</div>

				<div class="field">
					<label class="field__label" for="edit-mode">Mode</label>
					<input class="field__input" type="text" id="edit-mode" name="modeOfInstruction" maxlength="20" value="<c:out value='${section.modeOfInstruction}'/>">
				</div>

				<div class="field">
					<label class="field__label" for="edit-type">Type</label>
					<input class="field__input" type="text" id="edit-type" name="type" maxlength="10" value="<c:out value='${section.type}'/>" required>
				</div>
			</div>

			<div>
				<button type="submit" class="btn btn--primary">Save section</button>
			</div>
		</form>
	</section>

	<section class="admin-card">
		<h2>Add seat snapshot</h2>
		<form method="post" action="${pageContext.request.contextPath}/admin/sections" class="stack">
			<input type="hidden" name="action" value="addSnapshot">
			<input type="hidden" name="sectionId" value="${section.sectionId}">
			<div class="admin-grid">
				<div class="field">
					<label class="field__label" for="snap-cap">Seat capacity</label>
					<input class="field__input" type="number" id="snap-cap" name="seatCapacity" min="0" value="${section.seatCapacity != null ? section.seatCapacity : 40}" required>
				</div>
				<div class="field">
					<label class="field__label" for="snap-enr">Enrolled</label>
					<input class="field__input" type="number" id="snap-enr" name="enrolledCount" min="0" value="${section.enrolledCount != null ? section.enrolledCount : 0}" required>
				</div>
				<div class="field">
					<label class="field__label" for="snap-open">Open seats</label>
					<input class="field__input" type="number" id="snap-open" name="openSeats" min="0" value="${section.openSeats != null ? section.openSeats : 40}" required>
				</div>
				<div class="field">
					<label class="field__label" for="snap-wl">Waitlist</label>
					<input class="field__input" type="number" id="snap-wl" name="waitlistCount" min="0" value="${section.waitlistCount != null ? section.waitlistCount : 0}" required>
				</div>
			</div>
			<div>
				<button type="submit" class="btn btn--primary">Record snapshot</button>
			</div>
		</form>
	</section>

	<section class="admin-card">
		<h2>Seat snapshot history (${snapshots.size()})</h2>
		<c:choose>
			<c:when test="${empty snapshots}">
				<p class="admin-muted">No snapshots recorded for this section yet.</p>
			</c:when>
			<c:otherwise>
				<div class="admin-table-wrap">
					<table class="admin-table">
						<thead>
							<tr>
								<th>Captured at</th>
								<th>Capacity</th>
								<th>Enrolled</th>
								<th>Open</th>
								<th>Waitlist</th>
								<th>Actions</th>
							</tr>
						</thead>
						<tbody>
							<c:forEach var="snap" items="${snapshots}" varStatus="st">
								<tr>
									<td><c:out value="${snap.capturedAt}"/></td>
									<td>
										<input class="field__input admin-num" type="number" min="0" name="seatCapacity" value="${snap.seatCapacity}" form="edit-snap-${st.index}" required>
									</td>
									<td>
										<input class="field__input admin-num" type="number" min="0" name="enrolledCount" value="${snap.enrolledCount}" form="edit-snap-${st.index}" required>
									</td>
									<td>
										<input class="field__input admin-num" type="number" min="0" name="openSeats" value="${snap.openSeats}" form="edit-snap-${st.index}" required>
									</td>
									<td>
										<input class="field__input admin-num" type="number" min="0" name="waitlistCount" value="${snap.waitlistCount}" form="edit-snap-${st.index}" required>
									</td>
									<td>
										<div class="admin-actions">
											<form id="edit-snap-${st.index}" method="post" action="${pageContext.request.contextPath}/admin/sections">
												<input type="hidden" name="action" value="updateSnapshot">
												<input type="hidden" name="sectionId" value="${section.sectionId}">
												<input type="hidden" name="capturedAt" value="<c:out value='${snap.capturedAt}'/>">
												<button type="submit" class="btn">Save</button>
											</form>
											<form method="post" action="${pageContext.request.contextPath}/admin/sections">
												<input type="hidden" name="action" value="deleteSnapshot">
												<input type="hidden" name="sectionId" value="${section.sectionId}">
												<input type="hidden" name="capturedAt" value="<c:out value='${snap.capturedAt}'/>">
												<button type="submit" class="btn">Delete</button>
											</form>
										</div>
									</td>
								</tr>
							</c:forEach>
						</tbody>
					</table>
				</div>
			</c:otherwise>
		</c:choose>
	</section>
</main>

<%@ include file="/WEB-INF/jspf/footer.jspf" %>
</body>
</html>
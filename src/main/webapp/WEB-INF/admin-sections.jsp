<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!DOCTYPE html>
<html lang="en">
<head>
	<meta charset="UTF-8">
	<meta name="viewport" content="width=device-width, initial-scale=1">
	<title>Admin Sections - CourseCraft</title>
	<%@ include file="/WEB-INF/jspf/head.jspf" %>
	<script src="${pageContext.request.contextPath}/js/header.js" defer></script>
	<script src="${pageContext.request.contextPath}/js/select-menu.js" defer></script>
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
			<h1>Admin: Sections &amp; Seats</h1>
			<p class="admin-muted">Every section or seat snapshot change recomputes bottleneck scores for the term.</p>
		</div>

		<form method="get" action="${pageContext.request.contextPath}/admin/sections" class="admin-actions admin-term-form">
			<label class="field__label" for="term-filter">Term</label>
			<select class="field__input field__select" id="term-filter" name="termId" data-menu onchange="this.form.submit()">
				<c:forEach var="term" items="${terms}">
					<option value="${term.termId}"<c:if test="${term.termId == selectedTermId}"> selected</c:if>>
						<c:out value="${term.label}"/>
					</option>
				</c:forEach>
			</select>
			<noscript><button type="submit" class="btn btn--sm">Load</button></noscript>
		</form>
	</div>

	<c:if test="${not empty adminMessage}">
		<div class="banner banner--ok" role="status"><c:out value="${adminMessage}"/></div>
	</c:if>
	<c:if test="${not empty adminError}">
		<div class="banner banner--error" role="alert"><c:out value="${adminError}"/></div>
	</c:if>

	<section class="admin-card">
		<h2>Add section</h2>
		<form method="post" action="${pageContext.request.contextPath}/admin/sections" class="stack">
			<input type="hidden" name="action" value="addSection">
			<div class="admin-grid admin-grid--3x2">
				<div class="field">
					<label class="field__label" for="add-course">Course</label>
					<select class="field__input field__select" id="add-course" name="courseId" data-menu required>
						<c:forEach var="course" items="${courses}">
							<option value="${course.courseId}"><c:out value="${course.code}"/></option>
						</c:forEach>
					</select>
				</div>

				<div class="field">
					<label class="field__label" for="add-session">Session</label>
					<select class="field__input field__select" id="add-session" name="sessionId" data-menu required>
						<c:forEach var="sess" items="${sessions}">
							<option value="${sess.sessionId}"<c:if test="${sess.termId == selectedTermId}"> selected</c:if>>
								<c:out value="${sess.label}"/>
							</option>
						</c:forEach>
					</select>
				</div>

				<div class="field">
					<label class="field__label" for="add-class-num">Class number</label>
					<input class="field__input" type="number" id="add-class-num" name="classNumber" min="1" required>
				</div>

				<div class="field">
					<label class="field__label" for="add-sec-code">Section code</label>
					<input class="field__input" type="text" id="add-sec-code" name="sectionCode" maxlength="6" placeholder="01" required>
				</div>

				<div class="field">
					<label class="field__label" for="add-mode">Mode</label>
					<select class="field__input field__select" id="add-mode" name="modeOfInstruction" data-menu required>
						<option value="In Person">In Person</option>
						<option value="Hybrid">Hybrid</option>
						<option value="Online">Online</option>
					</select>
				</div>

				<div class="field">
					<label class="field__label" for="add-type">Type</label>
					<select class="field__input field__select" id="add-type" name="type" data-menu required>
						<option value="LEC">LEC</option>
						<option value="LAB">LAB</option>
						<option value="SEM">SEM</option>
						<option value="ACT">ACT</option>
					</select>
				</div>
			</div>
			<div>
				<button type="submit" class="btn btn--primary">Add section</button>
			</div>
		</form>
	</section>

	<section class="admin-card">
		<h2>Sections (${sections.size()})</h2>
		<c:choose>
			<c:when test="${empty sections}">
				<p class="admin-muted">No sections found for this term.</p>
			</c:when>
			<c:otherwise>
				<div class="admin-table-wrap">
					<table class="admin-table">
						<thead>
							<tr>
								<th>Course</th>
								<th>Session</th>
								<th>Class #</th>
								<th>Sec</th>
								<th>Type</th>
								<th>Mode</th>
								<th>Status</th>
								<th>Latest Seats (Cap / Enr / Open / WL)</th>
								<th>Actions</th>
							</tr>
						</thead>
						<tbody>
							<c:forEach var="sec" items="${sections}">
								<tr>
									<td>
										<strong><c:out value="${sec.courseCode}"/></strong><br>
										<span class="admin-muted"><c:out value="${sec.courseTitle}"/></span>
									</td>
									<td class="admin-nowrap"><c:out value="${sec.sessionLabel}"/></td>
									<td class="admin-nowrap"><c:out value="${sec.classNumber}"/></td>
									<td class="admin-nowrap"><c:out value="${sec.sectionCode}"/></td>
									<td class="admin-nowrap"><c:out value="${sec.type}"/></td>
									<td class="admin-nowrap"><c:out value="${sec.modeOfInstruction}"/></td>
									<td>
											<span class="admin-badge <c:choose><c:when test='${sec.active}'>admin-badge--active</c:when><c:otherwise>admin-badge--cancelled</c:otherwise></c:choose>">
											<c:out value="${sec.status}"/>
										</span>
									</td>
									<td>
										<c:choose>
											<c:when test="${sec.seatCapacity != null}">
												<c:out value="${sec.seatCapacity}"/> /
												<c:out value="${sec.enrolledCount}"/> /
												<c:out value="${sec.openSeats}"/> /
												<c:out value="${sec.waitlistCount}"/>
												<br><span class="admin-muted"><c:out value="${sec.latestCapturedAt}"/></span>
											</c:when>
											<c:otherwise>
												<span class="admin-muted">No snapshots</span>
											</c:otherwise>
										</c:choose>
									</td>
									<td>
										<div class="admin-actions admin-actions--table">
											<a class="btn btn--sm" href="${pageContext.request.contextPath}/admin/sections?sectionId=${sec.sectionId}">Edit / Seats</a>
											<form method="post" action="${pageContext.request.contextPath}/admin/sections">
												<input type="hidden" name="sectionId" value="${sec.sectionId}">
												<input type="hidden" name="termId" value="${selectedTermId}">
												<c:choose>
													<c:when test="${sec.active}">
														<input type="hidden" name="action" value="cancelSection">
														<button type="submit" class="btn btn--sm">Cancel</button>
													</c:when>
													<c:otherwise>
														<input type="hidden" name="action" value="reactivateSection">
														<button type="submit" class="btn btn--sm">Reactivate</button>
													</c:otherwise>
												</c:choose>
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
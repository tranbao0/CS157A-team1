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
	<style>
		.admin-wrap { max-width: 72rem; margin: 2rem auto 4rem; padding: 0 1.25rem; }
		.admin-bar { display: flex; flex-wrap: wrap; align-items: end; justify-content: space-between; gap: 1rem; margin-bottom: 1.25rem; }
		.admin-card { background: var(--surface, #fff); border: 1px solid var(--line, #d8dee8); border-radius: var(--r-md, 10px); padding: 1.25rem; margin-bottom: 1.5rem; }
		.admin-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(11rem, 1fr)); gap: .85rem; }
		.admin-table-wrap { overflow-x: auto; }
		.admin-table { width: 100%; border-collapse: collapse; font-size: .95rem; }
		.admin-table th, .admin-table td { text-align: left; padding: .6rem .55rem; border-bottom: 1px solid var(--line, #e2e8f0); vertical-align: middle; }
		.admin-table th { font-weight: 700; white-space: nowrap; }
		.admin-actions { display: flex; flex-wrap: wrap; gap: .4rem; align-items: center; }
		.admin-badge { display: inline-block; padding: .15rem .5rem; border-radius: 999px; font-size: .8rem; font-weight: 600; }
		.admin-badge--active { background: #e6f4ea; color: #137333; }
		.admin-badge--cancelled { background: #fce8e6; color: #a50e0e; }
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
			<h1>Admin: Sections &amp; Seats</h1>
			<p class="admin-muted">Every section or seat snapshot change recomputes bottleneck scores for the term.</p>
		</div>

		<form method="get" action="${pageContext.request.contextPath}/admin/sections" class="admin-actions">
			<label class="field__label" for="term-filter">Term</label>
			<select class="field__input field__select" id="term-filter" name="termId" onchange="this.form.submit()">
				<c:forEach var="term" items="${terms}">
					<option value="${term.termId}"<c:if test="${term.termId == selectedTermId}"> selected</c:if>>
						<c:out value="${term.label}"/>
					</option>
				</c:forEach>
			</select>
			<button type="submit" class="btn">Load</button>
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
			<div class="admin-grid">
				<div class="field">
					<label class="field__label" for="add-course">Course</label>
					<select class="field__input field__select" id="add-course" name="courseId" required>
						<c:forEach var="course" items="${courses}">
							<option value="${course.courseId}"><c:out value="${course.code}"/></option>
						</c:forEach>
					</select>
				</div>

				<div class="field">
					<label class="field__label" for="add-session">Session</label>
					<select class="field__input field__select" id="add-session" name="sessionId" required>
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
					<input class="field__input" type="text" id="add-mode" name="modeOfInstruction" maxlength="20" placeholder="In Person">
				</div>

				<div class="field">
					<label class="field__label" for="add-type">Type</label>
					<select class="field__input field__select" id="add-type" name="type" required>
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
									<td><c:out value="${sec.sessionLabel}"/></td>
									<td><c:out value="${sec.classNumber}"/></td>
									<td><c:out value="${sec.sectionCode}"/></td>
									<td><c:out value="${sec.type}"/></td>
									<td><c:out value="${sec.modeOfInstruction}"/></td>
									<td>
										<span class="admin-badge ${sec.active ? 'admin-badge--active' : 'admin-badge--cancelled'}">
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
										<div class="admin-actions">
											<a class="btn" href="${pageContext.request.contextPath}/admin/sections?sectionId=${sec.sectionId}">Edit / Seats</a>
											<form method="post" action="${pageContext.request.contextPath}/admin/sections">
												<input type="hidden" name="sectionId" value="${sec.sectionId}">
												<input type="hidden" name="termId" value="${selectedTermId}">
												<c:choose>
													<c:when test="${sec.active}">
														<input type="hidden" name="action" value="cancelSection">
														<button type="submit" class="btn">Cancel</button>
													</c:when>
													<c:otherwise>
														<input type="hidden" name="action" value="reactivateSection">
														<button type="submit" class="btn">Reactivate</button>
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
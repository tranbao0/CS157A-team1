package com.coursecraft.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

import com.coursecraft.model.AdminSection;
import com.coursecraft.model.SessionInfo;
import com.coursecraft.model.Term;
import com.coursecraft.service.AdminSectionService;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@WebServlet("/admin/sections")
public class AdminSectionsServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final int DEFAULT_TERM_ID = 7;

    private final AdminSectionService service = new AdminSectionService();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        moveFlashToRequest(req);

        String sectionIdParam = req.getParameter("sectionId");
        try {
            if (sectionIdParam != null && !sectionIdParam.trim().isEmpty()) {
                int sectionId = Integer.parseInt(sectionIdParam.trim());
                AdminSection section = service.findSection(sectionId);
                if (section == null) {
                    setFlash(req, "adminError", "Section not found.");
                    resp.sendRedirect(req.getContextPath() + "/admin/sections");
                    return;
                }
                req.setAttribute("section", section);
                req.setAttribute("snapshots", service.listSnapshots(sectionId));
                req.setAttribute("courses", service.listCourses());
                req.setAttribute("sessions", service.listSessions());
                req.getRequestDispatcher("/WEB-INF/admin-section-detail.jsp").forward(req, resp);
                return;
            }

            List<Term> terms = service.listTerms();
            int selectedTermId = resolveTermId(req.getParameter("termId"), terms);

            req.setAttribute("terms", terms);
            req.setAttribute("selectedTermId", selectedTermId);
            req.setAttribute("sections", service.listSectionsByTerm(selectedTermId));
            req.setAttribute("courses", service.listCourses());
            req.setAttribute("sessions", service.listSessions());
            req.getRequestDispatcher("/WEB-INF/admin-sections.jsp").forward(req, resp);
        } catch (NumberFormatException e) {
            setFlash(req, "adminError", "Invalid ID.");
            resp.sendRedirect(req.getContextPath() + "/admin/sections");
        } catch (SQLException e) {
            throw new ServletException("Database error loading admin sections", e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        String action = req.getParameter("action");
        if (action == null) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing action.");
            return;
        }

        String redirectUrl = req.getContextPath() + "/admin/sections";
        try {
            if ("addSection".equals(action)) {
                int courseId = parseInt(req.getParameter("courseId"), "Course");
                int sessionId = parseInt(req.getParameter("sessionId"), "Session");
                int classNumber = parseInt(req.getParameter("classNumber"), "Class number");
                String sectionCode = req.getParameter("sectionCode");
                String mode = req.getParameter("modeOfInstruction");
                String type = req.getParameter("type");

                service.addSection(courseId, sessionId, classNumber, sectionCode, mode, type);
                int termId = findTermIdForSession(sessionId);
                redirectUrl = req.getContextPath() + "/admin/sections?termId=" + termId;
                setFlash(req, "adminMessage", "Section added and bottleneck scores recomputed.");

            } else if ("updateSection".equals(action)) {
                int sectionId = parseInt(req.getParameter("sectionId"), "Section");
                redirectUrl = req.getContextPath() + "/admin/sections?sectionId=" + sectionId;
                int courseId = parseInt(req.getParameter("courseId"), "Course");
                int sessionId = parseInt(req.getParameter("sessionId"), "Session");
                int classNumber = parseInt(req.getParameter("classNumber"), "Class number");
                String sectionCode = req.getParameter("sectionCode");
                String mode = req.getParameter("modeOfInstruction");
                String type = req.getParameter("type");

                service.updateSection(sectionId, courseId, sessionId, classNumber, sectionCode, mode, type);
                setFlash(req, "adminMessage", "Section updated and bottleneck scores recomputed.");

            } else if ("cancelSection".equals(action) || "reactivateSection".equals(action)) {
                int sectionId = parseInt(req.getParameter("sectionId"), "Section");
                String returnTo = req.getParameter("returnTo");
                String termIdParam = req.getParameter("termId");
                Integer requestedTermId = null;
                if (termIdParam != null && !termIdParam.trim().isEmpty()) {
                    requestedTermId = parseInt(termIdParam, "Term");
                }
                if ("detail".equals(returnTo)) {
                    redirectUrl = req.getContextPath() + "/admin/sections?sectionId=" + sectionId;
                } else if (requestedTermId != null) {
                    redirectUrl = req.getContextPath() + "/admin/sections?termId=" + requestedTermId;
                }
                if (requestedTermId != null) {
                    AdminSection existing = service.findSection(sectionId);
                    if (existing == null) {
                        throw new IllegalArgumentException("Section not found.");
                    }
                    if (existing.getTermId() != requestedTermId) {
                        throw new IllegalArgumentException("Section does not belong to the selected term.");
                    }
                }
                String newStatus = "Active";
                if ("cancelSection".equals(action)) {
                    newStatus = "Cancelled";
                }
                service.setSectionStatus(sectionId, newStatus);
                setFlash(req, "adminMessage", "Section marked " + newStatus + " and bottleneck scores recomputed.");

            } else if ("addSnapshot".equals(action)) {
                int sectionId = parseInt(req.getParameter("sectionId"), "Section");
                redirectUrl = req.getContextPath() + "/admin/sections?sectionId=" + sectionId;
                int capacity = parseInt(req.getParameter("seatCapacity"), "Seat capacity");
                int enrolled = parseInt(req.getParameter("enrolledCount"), "Enrolled count");
                int openSeats = parseInt(req.getParameter("openSeats"), "Open seats");
                int waitlist = parseInt(req.getParameter("waitlistCount"), "Waitlist count");

                service.addSnapshot(sectionId, capacity, enrolled, openSeats, waitlist);
                setFlash(req, "adminMessage", "Snapshot added and bottleneck scores recomputed.");

            } else if ("updateSnapshot".equals(action)) {
                int sectionId = parseInt(req.getParameter("sectionId"), "Section");
                redirectUrl = req.getContextPath() + "/admin/sections?sectionId=" + sectionId;
                String capturedAt = req.getParameter("capturedAt");
                int capacity = parseInt(req.getParameter("seatCapacity"), "Seat capacity");
                int enrolled = parseInt(req.getParameter("enrolledCount"), "Enrolled count");
                int openSeats = parseInt(req.getParameter("openSeats"), "Open seats");
                int waitlist = parseInt(req.getParameter("waitlistCount"), "Waitlist count");

                service.updateSnapshot(sectionId, capturedAt, capacity, enrolled, openSeats, waitlist);
                setFlash(req, "adminMessage", "Snapshot updated and bottleneck scores recomputed.");

            } else if ("deleteSnapshot".equals(action)) {
                int sectionId = parseInt(req.getParameter("sectionId"), "Section");
                redirectUrl = req.getContextPath() + "/admin/sections?sectionId=" + sectionId;
                String capturedAt = req.getParameter("capturedAt");

                service.deleteSnapshot(sectionId, capturedAt);
                setFlash(req, "adminMessage", "Snapshot deleted and bottleneck scores recomputed.");

            } else {
                resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "Unknown action.");
                return;
            }
        } catch (IllegalArgumentException e) {
            setFlash(req, "adminError", e.getMessage());
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062) {
                if ("addSnapshot".equals(action) || "updateSnapshot".equals(action)) {
                    setFlash(req, "adminError", "A snapshot with that timestamp already exists for this section.");
                } else {
                    setFlash(req, "adminError", "A section with that class number already exists in that session.");
                }
            } else {
                setFlash(req, "adminError", "Save failed: " + e.getMessage());
            }
        }

        resp.sendRedirect(redirectUrl);
    }

    private int resolveTermId(String termIdParam, List<Term> terms) {
        if (termIdParam != null && !termIdParam.trim().isEmpty()) {
            return Integer.parseInt(termIdParam.trim());
        }
        for (int i = 0; i < terms.size(); i++) {
            if (terms.get(i).getTermId() == DEFAULT_TERM_ID) {
                return DEFAULT_TERM_ID;
            }
        }
        if (terms.isEmpty()) {
            return DEFAULT_TERM_ID;
        }
        return terms.get(0).getTermId();
    }

    private int findTermIdForSession(int sessionId) throws SQLException {
        List<SessionInfo> sessions = service.listSessions();
        for (int i = 0; i < sessions.size(); i++) {
            if (sessions.get(i).getSessionId() == sessionId) {
                return sessions.get(i).getTermId();
            }
        }
        return DEFAULT_TERM_ID;
    }

    private int parseInt(String raw, String fieldName) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new IllegalArgumentException(fieldName + " is required.");
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(fieldName + " must be a whole number.");
        }
    }

    private void setFlash(HttpServletRequest req, String key, String value) {
        HttpSession session = req.getSession();
        session.setAttribute(key, value);
    }

    private void moveFlashToRequest(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        if (session == null) {
            return;
        }
        Object msg = session.getAttribute("adminMessage");
        if (msg != null) {
            req.setAttribute("adminMessage", msg);
            session.removeAttribute("adminMessage");
        }
        Object err = session.getAttribute("adminError");
        if (err != null) {
            req.setAttribute("adminError", err);
            session.removeAttribute("adminError");
        }
    }
}
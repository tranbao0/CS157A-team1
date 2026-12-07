package com.coursecraft.web;

import java.sql.SQLException;

import com.coursecraft.dao.StudentDao;
import com.coursecraft.model.Student;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

// every way of signing in (password, sign-up, Google later) ends here
public final class LoginSession {

	private LoginSession() {
	}

	// tells if request already has signed-in student, false so check never makes new session
	public static boolean isSignedIn(HttpServletRequest request) {
		HttpSession session = request.getSession(false);
		return session != null && session.getAttribute("studentId") != null;
	}

	public static void start(HttpServletRequest request, Student student) throws ServletException {
		boolean admin;
		try {
			admin = new StudentDao().isAdmin(student.getStudentId(), student.getEmail());
		} catch (SQLException e) {
			throw new ServletException("Could not check admin status.", e);
		}

		HttpSession oldSession = request.getSession(false);
		if (oldSession != null) {
			// fresh session so pre-login ID cant be reused
			oldSession.invalidate();
		}
		HttpSession session = request.getSession(true);
		session.setAttribute("studentId", student.getStudentId());
		session.setAttribute("email", student.getEmail());
		session.setAttribute("isAdmin", admin);
	}
}
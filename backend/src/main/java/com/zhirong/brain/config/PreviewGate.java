package com.zhirong.brain.config;

import com.zhirong.brain.system.service.AuthService;
import java.io.IOException;
import java.util.Set;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@ConditionalOnProperty(name = "app.cloud.enabled", havingValue = "true")
public class PreviewGate extends OncePerRequestFilter {
    private final AuthService auth;
    private static final Set<String> pages = Set.of("/", "/login", "/finance", "/financing", "/payment", "/ai", "/system");
    public PreviewGate(AuthService auth) { this.auth = auth; }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
        throws ServletException, IOException {
        String path = req.getRequestURI();
        res.setHeader("Cache-Control", "no-store");
        res.setHeader("X-Frame-Options", "DENY");
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("Referrer-Policy", "no-referrer");
        res.setHeader("X-Robots-Tag", "noindex, nofollow");
        if (path.equals("/ready")) { res.setStatus(200); return; }
        if (pages.contains(path) || path.matches("/business-process/[a-z-]+")) {
            req.getRequestDispatcher("/index.html").forward(req,res);
            return;
        }
        if (path.startsWith("/api/")) {
            if (!(path.equals("/api/auth/login") && req.getMethod().equals("POST"))) {
                try { auth.requireSession(req.getHeader("Authorization")); }
                catch (IllegalArgumentException e) {
                    res.setStatus(401);
                    res.setContentType("application/json;charset=UTF-8");
                    res.getWriter().print("{\"success\":false,\"message\":\"请先登录\"}");
                    return;
                }
            }
        } else if (!path.matches("/assets/[a-zA-Z0-9_-]+[.](css|js)") &&
                   !Set.of("/index.html","/mark.svg","/manrope.woff2","/manrope-LICENSE.txt").contains(path)) {
            res.setStatus(404);
            return;
        }
        chain.doFilter(req,res);
    }
}

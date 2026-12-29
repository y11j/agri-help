package cn.agri.controller;

import cn.agri.service.UserService;
import cn.agri.service.UploadService;
import org.springframework.web.multipart.MultipartFile;
import cn.agri.web.SessionUser;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.*;

import java.util.*;

import static cn.agri.common.Rules.*;

@RestController
@RequestMapping("/api")
public class AuthController {
    private final UserService users;
    private final SessionUser session;
    private final UploadService uploads;

    public AuthController(UserService u, SessionUser s, UploadService uploads) {
        users = u;
        session = s;
        this.uploads = uploads;
    }

    @PostMapping("/auth/register")
    public Object register(@RequestBody Map<String, Object> m) {
        return users.register(m);
    }

    @PostMapping("/auth/login")
    public Object login(@RequestBody Map<String, Object> m, HttpServletRequest r) {
        Map<String, Object> u = users.login(m);
        HttpSession old = r.getSession(false);
        if (old != null) old.invalidate();
        HttpSession current = r.getSession(true);
        current.setMaxInactiveInterval(7200);
        current.setAttribute("uid", u.get("id"));
        return u;
    }

    @PostMapping("/auth/logout")
    public Object logout(HttpServletRequest r) {
        HttpSession s = r.getSession(false);
        if (s != null) s.invalidate();
        return params("ok", true);
    }

    @GetMapping("/auth/me")
    public Object me(HttpServletRequest r) {
        Map<String, Object> u = session.get(r, false);
        return u == null ? params("guest", true) : users.sessionView(u);
    }

    @PutMapping("/profile")
    public Object profile(@RequestBody Map<String, Object> m, HttpServletRequest r) {
        return users.profile(session.require(r), m);
    }

    @PostMapping("/profile/avatar")
    public Object avatar(@RequestParam("file") MultipartFile file, HttpServletRequest r) throws java.io.IOException {
        var actor = session.require(r);
        return users.avatar(actor, uploads.saveAvatar(actor, file));
    }
}

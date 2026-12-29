package cn.agri.service;

import cn.agri.Passwords;
import cn.agri.mapper.UserMapper;
import cn.agri.common.BusinessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

import static cn.agri.common.Rules.*;

@Service
public class UserService {
    private final UserMapper users;
    private final MarketplaceProfiles profiles;

    public UserService(UserMapper users, MarketplaceProfiles profiles) {
        this.users = users;
        this.profiles = profiles;
    }

    public Map<String, Object> find(long id) {
        return found(users.findById(params("id", id)));
    }

    public Map<String, Object> current(long id) {
        Map<String, Object> u = find(id);
        if (id(u, "enabled") != 1) throw new BusinessException(401, "账号已禁用");
        return u;
    }

    @Transactional
    public Map<String, Object> register(Map<String, Object> input) {
        Map<String, Object> m = new LinkedHashMap<>();
        String username = text(input, "username", 40), password = text(input, "password", 100), role = text(input, "role", 20);
        check(username.matches("[A-Za-z0-9_]{3,40}"), "用户名须为3至40位字母、数字或下划线");
        check(password.length() >= 8, "密码至少8位");
        check(List.of("FARMER", "BUYER").contains(role), "仅可注册农户或采购方");
        profiles.validateTags(role, input);
        m.putAll(params("username", username, "password", Passwords.hash(password), "name", text(input, "name", 60), "phone", phone(input), "role", role));
        users.insert(m);
        long uid = id(m, "id");
        profiles.save(uid, role, input);
        return sessionView(find(uid));
    }

    public Map<String, Object> login(Map<String, Object> input) {
        Map<String, Object> u = users.findByUsername(params("username", text(input, "username", 40)));
        String p = text(input, "password", 100);
        if (u == null || !Passwords.matches(p, u.get("password").toString()))
            throw new BusinessException(401, "账号或密码错误");
        return sessionView(current(id(u, "id")));
    }

    @Transactional
    public Map<String, Object> profile(Map<String, Object> actor, Map<String, Object> input) {
        long uid = id(actor, "id");
        users.updateProfile(params("id", uid, "name", text(input, "name", 60), "phone", phone(input)));
        profiles.save(uid, actor.get("role").toString(), input);
        return sessionView(find(uid));
    }

    @Transactional
    public Map<String, Object> avatar(Map<String, Object> actor, String url) {
        profiles.avatar(id(actor, "id"), url);
        return sessionView(find(id(actor, "id")));
    }

    public Map<String, Object> sessionView(Map<String, Object> user) {
        Map<String, Object> result = safe(user);
        result.putAll(profiles.get(id(user, "id")));
        return result;
    }

    public List<Map<String, Object>> list(Map<String, Object> actor, String keyword) {
        role(actor, "ADMIN");
        return users.list(params("keyword", keyword));
    }

    public void updateUser(Map<String, Object> actor, long uid, Map<String, Object> input) {
        role(actor, "ADMIN");
        Map<String, Object> target = find(uid);
        if (input.containsKey("enabled")) {
            check(!target.get("role").equals("ADMIN"), "不能禁用管理员");
            int enabled = Integer.parseInt(input.get("enabled").toString());
            check(enabled == 0 || enabled == 1, "账号状态无效");
            users.updateEnabled(params("id", uid, "enabled", enabled));
        } else {
            users.updateProfile(params("id", uid, "name", text(input, "name", 60), "phone", phone(input)));
        }
    }
}

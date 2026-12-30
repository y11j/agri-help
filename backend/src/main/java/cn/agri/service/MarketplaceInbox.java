package cn.agri.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class MarketplaceInbox {
    private final JdbcTemplate db;

    public MarketplaceInbox(JdbcTemplate db) {
        this.db = db;
    }

    public void send(long recipient, String kind, long target, String message) {
        db.update("""
                INSERT INTO marketplace_inbox(recipient_id,kind,target_id,message) VALUES (?,?,?,?)
                """, recipient, kind, target, message);
    }

    public void sendToAdmins(String kind, long target, String message) {
        db.update("""
                INSERT INTO marketplace_inbox(recipient_id,kind,target_id,message)
                SELECT id,?,?,? FROM users WHERE role='ADMIN' AND enabled=1
                """, kind, target, message);
    }

    public void notifyBuyers(long productId, String name, String category) {
        List<Map<String, Object>> buyers = db.queryForList("""
                SELECT u.id, profile.tags FROM users u
                JOIN marketplace_profiles profile ON profile.user_id=u.id
                WHERE u.role='BUYER' AND u.enabled=1 AND profile.tags<>''
                """);
        String searchable = (name + " " + category).toLowerCase(java.util.Locale.ROOT);
        for (Map<String, Object> buyer : buyers) {
            if (MarketplaceProfiles.expandTerms(buyer.get("tags")).stream().anyMatch(searchable::contains)) {
                send(((Number) buyer.get("id")).longValue(), "PRODUCT", productId, "可能适合你的农产品已上架：" + name);
            }
        }
    }

    public List<Map<String, Object>> list(long recipient, long before) {
        return db.queryForList("""
                SELECT id,kind,target_id,message,created_at,read_at FROM marketplace_inbox
                WHERE recipient_id=? AND kind<>'CHAT' AND id<? ORDER BY id DESC LIMIT 50
                """, recipient, before);
    }

    public long unread(long recipient) {
        return db.queryForObject("SELECT COUNT(*) FROM marketplace_inbox WHERE recipient_id=? AND kind<>'CHAT' AND read_at IS NULL", Long.class, recipient);
    }

    public void read(long recipient, long id) {
        db.update("UPDATE marketplace_inbox SET read_at=CURRENT_TIMESTAMP WHERE recipient_id=? AND id=? AND read_at IS NULL",
                recipient, id);
    }

    public void readAll(long recipient) {
        db.update("UPDATE marketplace_inbox SET read_at=CURRENT_TIMESTAMP WHERE recipient_id=? AND kind<>'CHAT' AND read_at IS NULL", recipient);
    }
}

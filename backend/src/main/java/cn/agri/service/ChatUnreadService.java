package cn.agri.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.Map;
import static cn.agri.common.Rules.*;

@Service
public class ChatUnreadService {
    private final JdbcTemplate db;
    public ChatUnreadService(JdbcTemplate db,MarketplaceProfiles schema) { this.db=db; }
    private long uid(Map<String,Object> actor) {
        allowed(java.util.List.of("BUYER","FARMER").contains(actor.get("role")));
        return id(actor,"id");
    }
    public Object unread(Map<String,Object> actor) {
        long uid=uid(actor);
        var peers=db.queryForList("""
            SELECT m.sender_id peer_id,COUNT(*) unread FROM marketplace_messages m
            JOIN users u ON u.id=m.sender_id AND u.enabled=1
            LEFT JOIN marketplace_chat_reads r ON r.user_id=m.recipient_id AND r.peer_id=m.sender_id
            WHERE m.recipient_id=? AND m.id>COALESCE(r.last_read_id,0) GROUP BY m.sender_id
            """,uid);
        return params("total",peers.stream().mapToLong(p->id(p,"unread")).sum(),"peers",peers);
    }
    public void read(Map<String,Object> actor,long peer,long through) {
        long uid=uid(actor);
        check(db.queryForObject("SELECT COUNT(*) FROM marketplace_messages WHERE id=? AND ((sender_id=? AND recipient_id=?) OR (sender_id=? AND recipient_id=?))",Integer.class,through,uid,peer,peer,uid)==1,"消息不属于当前会话");
        db.update("INSERT INTO marketplace_chat_reads(user_id,peer_id,last_read_id) VALUES (?,?,?) ON DUPLICATE KEY UPDATE last_read_id=GREATEST(last_read_id,VALUES(last_read_id))",uid,peer,through);
    }
}

package cn.agri.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.agri.common.Rules.*;

@Service
public class FavoriteService {
    private final JdbcTemplate db;
    private final ProductService products;
    public FavoriteService(JdbcTemplate db, ProductService products) { this.db=db; this.products=products; }
    public Map<String,Object> list(Map<String,Object> actor) {
        role(actor,"BUYER");
        long uid=id(actor,"id");
        return params("ids",db.queryForList("SELECT product_id FROM marketplace_favorites WHERE user_id=? ORDER BY created_at DESC,product_id DESC",Long.class,uid),
            "items",db.queryForList("""
                SELECT p.*,c.name category_name,u.name owner_name,u.username owner_username
                FROM marketplace_favorites f JOIN products p ON p.id=f.product_id
                JOIN users u ON u.id=p.owner_id JOIN categories c ON c.id=p.category_id
                WHERE f.user_id=? AND p.status='APPROVED' AND p.quantity>0 AND p.supply_date>=CURRENT_DATE
                  AND u.enabled=1 AND c.enabled=1 ORDER BY f.created_at DESC,f.product_id DESC
                """,uid));
    }
    @Transactional
    public void add(Map<String,Object> actor,long product) {
        role(actor,"BUYER");
        products.checkPublic(products.detail(product,actor));
        db.update("INSERT INTO marketplace_favorites(user_id,product_id) VALUES (?,?) ON DUPLICATE KEY UPDATE product_id=VALUES(product_id)",id(actor,"id"),product);
    }
    public void remove(Map<String,Object> actor,long product) {
        role(actor,"BUYER");
        db.update("DELETE FROM marketplace_favorites WHERE user_id=? AND product_id=?",id(actor,"id"),product);
    }
}

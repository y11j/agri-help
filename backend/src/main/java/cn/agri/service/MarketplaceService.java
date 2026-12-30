package cn.agri.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Statement;
import java.time.LocalDate;
import java.util.*;

import static cn.agri.common.Rules.*;

@Service
public class MarketplaceService {
    private final JdbcTemplate db;
    private final UserService users;
    private final ProductService products;
    private final MarketplaceProfiles profiles;
    private final MarketplaceInbox inbox;
    private final AiReviewService ai;
    private final org.springframework.context.ApplicationEventPublisher events;

    public MarketplaceService(JdbcTemplate db, UserService users, ProductService products,
                              MarketplaceProfiles profiles, MarketplaceInbox inbox, org.springframework.context.ApplicationEventPublisher events, AiReviewService ai) {
        this.db = db;
        this.users = users;
        this.products = products;
        this.profiles = profiles;
        this.inbox = inbox;
        this.ai = ai;
        this.events = events;
    }

    public Map<String, Object> average(String name, String unit, Long exclude) {
        check(!name.isBlank() && name.length() <= 100 && !unit.isBlank() && unit.length() <= 10,
                "请填写有效商品名称和计量单位");
        return db.queryForMap("""
                SELECT ROUND(AVG(p.price),2) average,COUNT(*) samples
                FROM products p JOIN users u ON u.id=p.owner_id JOIN categories c ON c.id=p.category_id
                WHERE p.name=? AND p.unit=? AND p.id<>? AND p.status='APPROVED'
                  AND p.supply_date>=CURRENT_DATE AND u.enabled=1 AND c.enabled=1
                """, name.trim(), unit.trim(), exclude == null ? 0L : exclude);
    }

    public Map<String, Object> farmer(long farmerId) {
        Map<String, Object> user = users.current(farmerId);
        check(user.get("role").equals("FARMER"), "该账号不是农户");
        Map<String, Object> result = params("id", farmerId, "name", user.get("name"), "username", user.get("username"));
        result.putAll(profiles.get(farmerId));
        result.put("products", db.queryForList("""
                SELECT p.id,p.owner_id,p.category_id,p.name,p.origin,p.quantity,p.unit,p.price,p.image,
                  p.status,p.supply_start,p.supply_date,p.created_at,c.name category_name,u.name owner_name,
                  u.username owner_username,COALESCE(mp.avatar,'') owner_avatar
                FROM products p JOIN categories c ON c.id=p.category_id JOIN users u ON u.id=p.owner_id
                  LEFT JOIN marketplace_profiles mp ON mp.user_id=u.id
                WHERE p.owner_id=? AND p.status='APPROVED' AND p.quantity>0
                  AND p.supply_start<=CURRENT_DATE AND p.supply_date>=CURRENT_DATE
                  AND c.enabled=1 AND u.enabled=1
                ORDER BY p.created_at DESC,p.id DESC
                """, farmerId));
        result.put("posts", db.queryForList("""
                SELECT id,body,images,created_at FROM marketplace_posts WHERE farmer_id=? ORDER BY id DESC LIMIT 50
                """, farmerId).stream().map(post->{
                    String images=Objects.toString(post.get("images"),"");
                    post.put("images",images.isBlank()?List.of():List.of(images.split(",")));
                    return post;
                }).toList());
        return result;
    }

    public void post(Map<String, Object> actor, Map<String,Object> input) {
        role(actor, "FARMER");
        String body=Objects.toString(input.get("body"),"").trim();
        check(body.length()<=1500,"动态正文不能超过1500字");
        Object raw=input.getOrDefault("images",List.of());
        check(raw instanceof List<?>,"图片列表格式不正确");
        List<?> images=(List<?>)raw;
        check(images.size()<=9,"每条动态最多9张图片");
        List<String> paths=new ArrayList<>();
        for(Object image:images){
            check(image instanceof String,"图片地址格式不正确");
            String path=(String)image;
            check(path.matches("/uploads/[a-f0-9-]+\\.(png|jpg)"),"请上传有效图片");
            check(java.nio.file.Files.isRegularFile(java.nio.file.Path.of(path.substring(1))),"图片不存在，请重新上传");
            if(!paths.contains(path))paths.add(path);
        }
        check(!body.isBlank()||!paths.isEmpty(),"请填写动态内容或上传图片");
        db.update("INSERT INTO marketplace_posts(farmer_id,body,images) VALUES (?,?,?)",
                id(actor, "id"), body,String.join(",",paths));
    }

    public List<Map<String, Object>> demands(Map<String, Object> actor, String scope, long before, String keyword,
                                              long categoryId, String deliveryRegion, String since, String status) {
        check(keyword.length() <= 100, "搜索词不能超过100字");
        String select = """
                SELECT d.id,d.buyer_id,d.category_id,d.name,d.quantity,d.unit,d.deadline,d.description,d.status,d.delivery_region,d.updated_at,d.closed_at,
                       d.created_at,u.username,u.name buyer_name,(SELECT avatar FROM marketplace_profiles WHERE user_id=u.id) buyer_avatar,c.name category_name,%s review_comment,%s buyer_phone FROM marketplace_demands d
                JOIN users u ON u.id=d.buyer_id JOIN categories c ON c.id=d.category_id
                WHERE d.id<? AND (?='' OR LOCATE(?,d.name)>0 OR LOCATE(?,d.description)>0)
                """;
        String tail = " ORDER BY d.id DESC LIMIT 30";
        return switch (scope) {
            case "mine" -> {
                role(actor, "BUYER");
                yield db.queryForList(select.formatted("d.review_comment", "u.phone") + " AND d.buyer_id=?" + tail,
                        before, keyword, keyword, keyword, id(actor, "id"));
            }
            case "review" -> {
                role(actor, "ADMIN");
                check(categoryId >= 0 && deliveryRegion.length() <= 120 &&
                        List.of("", "PENDING", "APPROVED", "REJECTED", "CLOSED").contains(status), "需求筛选条件无效");
                String dateFrom = since.isBlank() ? "" : date(since).toString();
                yield db.queryForList(select.formatted("d.review_comment", "u.phone") + """
                         AND (?='' OR d.status=?) AND (?=0 OR d.category_id=?)
                         AND (?='' OR LOCATE(?,d.delivery_region)>0)
                         AND (?='' OR d.created_at>=?)
                        """ + tail, before, keyword, keyword, keyword, status, status,
                        categoryId, categoryId, deliveryRegion, deliveryRegion, dateFrom, dateFrom);
            }
            default -> db.queryForList(select.formatted("''", "''") + """
                    AND d.status='APPROVED' AND d.deadline>=CURRENT_DATE AND u.enabled=1 AND c.enabled=1
                    """ + tail, before, keyword, keyword, keyword);
        };
    }

    public Map<String, Object> demandDetail(Map<String, Object> actor, long demandId) {
        Map<String, Object> demand = db.queryForList("""
                SELECT d.*,u.username,u.name buyer_name,(SELECT avatar FROM marketplace_profiles WHERE user_id=u.id) buyer_avatar,c.name category_name,
                       CASE WHEN d.status='APPROVED' AND d.deadline>=CURRENT_DATE AND u.enabled=1 AND c.enabled=1
                            THEN 1 ELSE 0 END publicly_visible
                FROM marketplace_demands d JOIN users u ON u.id=d.buyer_id
                JOIN categories c ON c.id=d.category_id WHERE d.id=?
                """, demandId).stream().findFirst().orElse(null);
        found(demand);
        boolean privileged = actor != null && ("ADMIN".equals(actor.get("role")) || id(actor, "id") == id(demand, "buyer_id"));
        allowed(privileged || id(demand, "publicly_visible") == 1);
        demand.remove("publicly_visible");
        if (!privileged) demand.remove("review_comment");
        return demand;
    }

    private Map<String,Object> demandInput(Map<String,Object> input) {
        Map<String,Object> values=params("name",text(input,"name",100),"unit",text(input,"unit",10),
            "description",text(input,"description",1500),"delivery_region",text(input,"delivery_region",120),
            "quantity",number(input,"quantity",false),"deadline",date(text(input,"deadline",10)));
        check(!((LocalDate)values.get("deadline")).isBefore(LocalDate.now()),"采购截止日期不能早于今天");
        long category=positiveId(input,"category_id");
        check(db.queryForObject("SELECT COUNT(*) FROM categories WHERE id=? AND enabled=1",Integer.class,category)==1,"分类不存在或已停用");
        values.put("category_id",category);
        return values;
    }

    @Transactional
    public void editDemand(Map<String,Object> actor,long demandId,Map<String,Object> input) {
        role(actor,"BUYER");
        var old=found(db.queryForList("SELECT * FROM marketplace_demands WHERE id=? FOR UPDATE",demandId).stream().findFirst().orElse(null));
        allowed(id(old,"buyer_id")==id(actor,"id"));
        check(!"CLOSED".equals(old.get("status")),"已关闭的需求不能修改，请发布新需求");
        var values=demandInput(input);
        db.update("""
            UPDATE marketplace_demands SET name=?,category_id=?,quantity=?,unit=?,deadline=?,description=?,delivery_region=?,
                status='PENDING',review_comment='',updated_at=CURRENT_TIMESTAMP WHERE id=?
            """,values.get("name"),values.get("category_id"),values.get("quantity"),values.get("unit"),values.get("deadline"),values.get("description"),values.get("delivery_region"),demandId);
        ai.enqueue("DEMAND",demandId);
        inbox.sendToAdmins("DEMAND",demandId,"采购需求修改待审核："+values.get("name"));
    }

    @Transactional
    public void closeDemand(Map<String,Object> actor,long demandId) {
        role(actor,"BUYER");
        var old=found(db.queryForList("SELECT * FROM marketplace_demands WHERE id=? FOR UPDATE",demandId).stream().findFirst().orElse(null));
        allowed(id(old,"buyer_id")==id(actor,"id"));
        check(!"CLOSED".equals(old.get("status")),"该采购需求已关闭");
        db.update("UPDATE marketplace_demands SET status='CLOSED',closed_at=CURRENT_TIMESTAMP,updated_at=CURRENT_TIMESTAMP WHERE id=?",demandId);
        ai.invalidate("DEMAND",demandId);
    }

    public List<Map<String, Object>> shareableProducts(Map<String, Object> actor, long peer, String name) {
        long uid = chatUser(actor);
        chatPeer(actor, peer);
        long farmer = actor.get("role").equals("FARMER") ? uid : peer;
        check(name.length() <= 100, "商品名称过长");
        return db.queryForList("""
                SELECT p.id,p.name,p.image,p.origin,p.price,p.unit,p.quantity,p.supply_start,p.supply_date,p.created_at,u.name owner_name,p.owner_id
                FROM products p JOIN categories c ON c.id=p.category_id JOIN users u ON u.id=p.owner_id
                WHERE p.owner_id=? AND p.status='APPROVED' AND p.supply_date>=CURRENT_DATE
                AND p.quantity>0 AND u.enabled=1 AND c.enabled=1 AND (?='' OR LOCATE(?,p.name)>0) ORDER BY p.id DESC LIMIT 50
                """, farmer, name.trim(), name.trim());
    }

    @Transactional
    public long demand(Map<String, Object> actor, Map<String, Object> input) {
        role(actor, "BUYER");
        var fields=demandInput(input);
        String name=fields.get("name").toString();
        Object[] values = {id(actor,"id"),fields.get("category_id"),name,fields.get("quantity"),fields.get("unit"),fields.get("deadline"),fields.get("description"),fields.get("delivery_region")};
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        db.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO marketplace_demands(buyer_id,category_id,name,quantity,unit,deadline,description,delivery_region)
                    VALUES (?,?,?,?,?,?,?,?)
                    """, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            return statement;
        }, key);
        long demandId = Objects.requireNonNull(key.getKey()).longValue();
        ai.enqueue("DEMAND",demandId);
        inbox.sendToAdmins("DEMAND", demandId, "待审核采购需求：" + name);
        return demandId;
    }

    @Transactional
    public void reviewDemand(Map<String, Object> actor, long demandId, Map<String, Object> input) {
        role(actor, "ADMIN");
        String result = text(input, "result", 20);
        check(List.of("APPROVED", "REJECTED").contains(result), "审核结果无效");
        String comment = reviewComment(input, result);
        int updated = db.update("""
                UPDATE marketplace_demands SET status=?,review_comment=? WHERE id=? AND status='PENDING'
                """, result, comment, demandId);
        check(updated == 1, "需求不存在或已审核");
        ai.invalidate("DEMAND",demandId);
        Map<String, Object> demand = db.queryForMap("SELECT buyer_id,name FROM marketplace_demands WHERE id=?", demandId);
        inbox.send(id(demand, "buyer_id"), "DEMAND", demandId,
                (result.equals("APPROVED") ? "采购需求审核通过：" : "采购需求审核驳回：") + demand.get("name"));
    }

    public List<Map<String, Object>> conversations(Map<String, Object> actor) {
        long uid = chatUser(actor);
        return db.queryForList("""
                SELECT u.id,u.name,u.username,profile.avatar,MAX(m.id) last_message
                FROM marketplace_messages m JOIN users u ON u.id=CASE WHEN m.sender_id=? THEN m.recipient_id ELSE m.sender_id END
                LEFT JOIN marketplace_profiles profile ON profile.user_id=u.id
                WHERE (m.sender_id=? OR m.recipient_id=?) AND u.enabled=1
                GROUP BY u.id,u.name,u.username,profile.avatar ORDER BY last_message DESC
                """, uid, uid, uid);
    }

    public List<Map<String, Object>> messages(Map<String, Object> actor, long peer, long before) {
        long uid = chatUser(actor);
        chatPeer(actor, peer);
        return db.queryForList("""
                SELECT recent.*,p.name product_name,p.image product_image,p.origin product_origin,p.price,p.unit,p.owner_id,f.name owner_name FROM (
                  SELECT id,sender_id,recipient_id,body,product_id,created_at FROM marketplace_messages
                  WHERE id<? AND ((sender_id=? AND recipient_id=?) OR (sender_id=? AND recipient_id=?))
                  ORDER BY id DESC LIMIT 50
                ) recent LEFT JOIN products p ON p.id=recent.product_id LEFT JOIN users f ON f.id=p.owner_id ORDER BY recent.id
                """, before, uid, peer, peer, uid);
    }

    @Transactional
    public Map<String,Object> message(Map<String, Object> actor, long peer, Map<String, Object> input) {
        long uid = chatUser(actor);
        Map<String, Object> other = chatPeer(actor, peer);
        String body = Objects.toString(input.get("body"), "").trim();
        Long productId = input.get("product_id") == null ? null : positiveId(input, "product_id");
        check(body.length() <= 1000 && (!body.isEmpty() || productId != null), "请填写消息或添加商品链接");
        if (productId != null) {
            Map<String, Object> product = products.detail(productId, actor);
            products.checkPublic(product);
            long farmer = actor.get("role").equals("FARMER") ? uid : id(other, "id");
            allowed(id(product, "owner_id") == farmer);
        }
        GeneratedKeyHolder key=new GeneratedKeyHolder();
        db.update(connection -> {
            var statement=connection.prepareStatement("INSERT INTO marketplace_messages(sender_id,recipient_id,body,product_id) VALUES (?,?,?,?)",Statement.RETURN_GENERATED_KEYS);
            statement.setObject(1,uid);statement.setObject(2,peer);statement.setObject(3,body);statement.setObject(4,productId);
            return statement;
        },key);
        Map<String,Object> saved=db.queryForMap("SELECT m.*,p.name product_name,p.image product_image,p.origin product_origin,p.price,p.unit,p.owner_id,f.name owner_name FROM marketplace_messages m LEFT JOIN products p ON p.id=m.product_id LEFT JOIN users f ON f.id=p.owner_id WHERE m.id=?",Objects.requireNonNull(key.getKey()).longValue());
        events.publishEvent(new cn.agri.web.ChatMessageEvent(saved));
        return saved;
    }

    public List<Map<String,Object>> syncMessages(Map<String,Object> actor,long after) {
        long uid=chatUser(actor);
        check(after>=0,"消息游标无效");
        return db.queryForList("""
            SELECT m.*,p.name product_name,p.image product_image,p.origin product_origin,p.price,p.unit,p.owner_id,f.name owner_name FROM marketplace_messages m LEFT JOIN products p ON p.id=m.product_id LEFT JOIN users f ON f.id=p.owner_id
            JOIN users sender ON sender.id=m.sender_id JOIN users recipient ON recipient.id=m.recipient_id
            WHERE m.id>? AND (m.sender_id=? OR m.recipient_id=?) AND sender.enabled=1 AND recipient.enabled=1
            ORDER BY m.id LIMIT 200
            """,after,uid,uid);
    }

    private Map<String, Object> chatPeer(Map<String, Object> actor, long peer) {
        Map<String, Object> other = users.current(peer);
        String expected = actor.get("role").equals("FARMER") ? "BUYER" : "FARMER";
        allowed(expected.equals(other.get("role")));
        return other;
    }

    private static long chatUser(Map<String, Object> actor) {
        allowed(List.of("FARMER", "BUYER").contains(actor.get("role")));
        return id(actor, "id");
    }

    private static long positiveId(Map<String, Object> input, String field) {
        try {
            long value = Long.parseLong(text(input, field, 19));
            check(value > 0, "记录编号无效");
            return value;
        } catch (NumberFormatException e) {
            throw new cn.agri.common.BusinessException(400, "记录编号无效");
        }
    }
}

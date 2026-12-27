package cn.agri.service;

import cn.agri.mapper.ConnectionMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.*;

import java.util.*;
import java.math.BigDecimal;

import static cn.agri.common.Rules.*;

@Service
public class ConnectionService {
    private final ConnectionMapper connections;
    private final ProductService products;
    private final MarketplaceInbox inbox;
    private static final Logger log = LoggerFactory.getLogger(ConnectionService.class);

    public ConnectionService(ConnectionMapper c, ProductService p, MarketplaceInbox inbox) {
        connections = c;
        products = p;
        this.inbox = inbox;
    }

    @Transactional
    public long apply(Map<String, Object> actor, long pid, Map<String, Object> input) {
        role(actor, "BUYER");
        Map<String, Object> locked = products.lock(pid);
        Map<String, Object> p = products.detail(pid, actor);
        products.checkPublic(p);
        check(connections.countActive(params("product_id", pid, "buyer_id", id(actor, "id"))) == 0, "已有进行中的申请，请勿重复提交");
        BigDecimal qty = number(input, "quantity", false);
        check(qty.compareTo(products.availableQuantity(locked)) <= 0, "购买数量超过当前可售库存，请刷新后重试");
        Map<String, Object> m = params("product_id", pid, "buyer_id", id(actor, "id"), "quantity", qty, "note", text(input, "note", 1000), "phone", phone(input));
        connections.insert(m);
        inbox.send(id(p, "owner_id"), "APPLICATION", id(m, "id"), "待确认对接申请：" + p.get("name"));
        log.info("Connection created id={} buyer={}", m.get("id"), actor.get("id"));
        return id(m, "id");
    }

    public List<Map<String, Object>> list(Map<String, Object> actor) {
        Map<String, Object> q = params();
        switch (actor.get("role").toString()) {
            case "FARMER" -> q.put("owner_id", id(actor, "id"));
            case "BUYER" -> q.put("buyer_id", id(actor, "id"));
            case "ADMIN" -> {
            }
            default -> throw new cn.agri.common.BusinessException(403, "角色无效");
        }
        return connections.list(q);
    }

    @Transactional
    public void status(Map<String, Object> actor, long aid, String next) {
        Map<String, Object> hint = found(connections.findById(params("id", aid)));
        Map<String, Object> product = products.lock(id(hint, "product_id"));
        Map<String, Object> a = found(connections.lock(params("id", aid)));
        boolean owner = id(actor, "id") == id(a, "owner_id"), buyer = id(actor, "id") == id(a, "buyer_id");
        allowed(owner || buyer);
        String prev = a.get("status").toString();
        boolean valid = switch (prev) {
            case "PENDING" -> (owner && List.of("WAITING_PAYMENT", "REJECTED").contains(next))
                    || (buyer && next.equals("CANCELLED"));
            case "ACCEPTED", "WAITING_PAYMENT" -> (buyer && next.equals("WAITING_SHIPMENT"))
                    || next.equals("CANCELLED");
            case "WAITING_SHIPMENT" -> owner && next.equals("WAITING_RECEIPT");
            case "WAITING_RECEIPT" -> buyer && next.equals("COMPLETED");
            default -> false;
        };
        check(valid, "不允许该状态转换；已结束申请不能重复处理");
        if (next.equals("WAITING_PAYMENT")) {
            products.checkPublic(products.detail(id(product, "id"), actor));
            check(new BigDecimal(a.get("quantity").toString()).compareTo(products.availableQuantity(product)) <= 0,
                    "当前可售库存不足，无法接受该申请");
        }
        if (next.equals("COMPLETED"))
            products.deductStock(id(product, "id"), new BigDecimal(a.get("quantity").toString()));
        connections.updateStatus(params("id", aid, "status", next));
        String message = switch (next) {
            case "WAITING_PAYMENT" -> "农户已接受申请，待付款";
            case "WAITING_SHIPMENT" -> "采购方已标记付款，待发货";
            case "WAITING_RECEIPT" -> "农户已标记发货，待确认收货";
            case "COMPLETED" -> "采购方已确认收货，对接完成";
            case "REJECTED" -> "农户已拒绝申请";
            default -> "对接申请已取消";
        };
        inbox.send(id(a, owner ? "buyer_id" : "owner_id"), "APPLICATION", aid, message + " #" + aid);
        log.info("Connection updated id={} status={} actor={}", aid, next, actor.get("id"));
    }
}

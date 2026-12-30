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
        String recipient=Objects.toString(input.get("recipient_name"),"").trim();
        String address=Objects.toString(input.get("shipping_address"),"").trim();
        check(!recipient.isEmpty() && recipient.length()<=60,"请填写收货人，最多60字");
        check(!address.isEmpty() && address.length()<=300,"请填写完整收货地址，最多300字");
        Map<String, Object> m = params("product_id", pid, "buyer_id", id(actor, "id"), "quantity", qty, "note", text(input, "note", 1000), "phone", phone(input),
                "recipient_name",recipient,"shipping_address",address);
        m.putAll(params("snapshot_name",p.get("name"),"snapshot_image",p.get("image"),"snapshot_origin",p.get("origin"),
            "snapshot_unit",p.get("unit"),"snapshot_price",p.get("price"),"snapshot_farmer",p.get("owner_name"),"snapshot_buyer",actor.get("name")));
        connections.insert(m);
        connections.insertEvent(params("application_id", id(m,"id"), "from_status", null, "to_status", "PENDING", "actor_id", id(actor,"id")));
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

    @Transactional(readOnly = true)
    public Map<String,Object> progress(Map<String,Object> actor,long aid) {
        Map<String,Object> order=found(connections.findById(params("id",aid)));
        allowed("ADMIN".equals(actor.get("role")) || id(actor,"id")==id(order,"buyer_id") || id(actor,"id")==id(order,"owner_id"));
        List<Map<String,Object>> events=connections.events(params("application_id",aid));
        String previous=null;
        boolean incomplete=events.isEmpty();
        for(var event:events) {
            if(!Objects.equals(previous,event.get("from_status"))) incomplete=true;
            previous=event.get("to_status").toString();
        }
        if(!Objects.equals(previous,order.get("status"))) incomplete=true;
        List<Map<String,Object>> actions=transitions(actor,order).stream()
            .map(status->params("status",status,"label",actionLabel(status),"primary",!List.of("CANCELLED","REJECTED").contains(status))).toList();
        return params("order",order,"events",events,"actions",actions,"legacy_history",incomplete);
    }

    private List<String> transitions(Map<String,Object> actor,Map<String,Object> order) {
        boolean owner=id(actor,"id")==id(order,"owner_id"), buyer=id(actor,"id")==id(order,"buyer_id");
        return switch(order.get("status").toString()) {
            case "PENDING" -> owner ? List.of("WAITING_PAYMENT","REJECTED") : buyer ? List.of("CANCELLED") : List.of();
            case "ACCEPTED", "WAITING_PAYMENT" -> buyer ? List.of("WAITING_SHIPMENT","CANCELLED") : owner ? List.of("CANCELLED") : List.of();
            case "WAITING_SHIPMENT" -> owner ? List.of("WAITING_RECEIPT") : List.of();
            case "WAITING_RECEIPT" -> buyer ? List.of("COMPLETED") : List.of();
            default -> List.of();
        };
    }

    private String actionLabel(String status) {
        return switch(status) {
            case "WAITING_PAYMENT" -> "接受申请";
            case "WAITING_SHIPMENT" -> "标记已付款";
            case "WAITING_RECEIPT" -> "标记已发货";
            case "COMPLETED" -> "确认收货";
            case "REJECTED" -> "拒绝申请";
            default -> "取消申请";
        };
    }

    @Transactional
    public void status(Map<String, Object> actor, long aid, String next, String rejectionReason) {
        Map<String, Object> hint = found(connections.findById(params("id", aid)));
        Map<String, Object> product = products.lock(id(hint, "product_id"));
        Map<String, Object> a = found(connections.lock(params("id", aid)));
        boolean owner = id(actor, "id") == id(a, "owner_id"), buyer = id(actor, "id") == id(a, "buyer_id");
        allowed(owner || buyer);
        String prev = a.get("status").toString();
        boolean valid = transitions(actor,a).contains(next);
        check(valid, "不允许该状态转换；已结束申请不能重复处理");
        String reason=rejectionReason.trim();
        if(next.equals("REJECTED"))check(!reason.isEmpty() && reason.length()<=500,"请填写拒绝理由，最多500字");
        if (next.equals("WAITING_PAYMENT")) {
            products.checkPublic(products.detail(id(product, "id"), actor));
            check(new BigDecimal(a.get("quantity").toString()).compareTo(products.availableQuantity(product)) <= 0,
                    "当前可售库存不足，无法接受该申请");
        }
        if (next.equals("COMPLETED"))
            products.deductStock(id(product, "id"), new BigDecimal(a.get("quantity").toString()));
        Map<String,Object> update=params("id", aid, "status", next);
        if(next.equals("REJECTED"))update.put("rejection_reason",reason);
        connections.updateStatus(update);
        connections.insertEvent(params("application_id",aid,"from_status",prev,"to_status",next,"actor_id",id(actor,"id")));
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

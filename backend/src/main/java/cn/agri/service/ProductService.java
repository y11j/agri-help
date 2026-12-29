package cn.agri.service;

import cn.agri.mapper.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.*;

import java.util.*;
import java.time.LocalDate;
import java.math.BigDecimal;

import static cn.agri.common.Rules.*;

@Service
public class ProductService {
    private static final Logger log = LoggerFactory.getLogger(ProductService.class);
    private final ProductMapper products;
    private final CategoryMapper categories;
    private final ReviewMapper reviews;
    private final ConnectionMapper connections;
    private final MarketplaceProfiles profiles;
    private final MarketplaceInbox inbox;
    private final RecommendationService recommendations;
    private final AiReviewService ai;

    public ProductService(ProductMapper p, CategoryMapper c, ReviewMapper r, ConnectionMapper a,
                          MarketplaceProfiles profiles, MarketplaceInbox inbox, RecommendationService recommendations, AiReviewService ai) {
        products = p;
        categories = c;
        reviews = r;
        connections = a;
        this.profiles = profiles;
        this.inbox = inbox;
        this.recommendations = recommendations;
        this.ai = ai;
    }

    public List<Map<String, Object>> categories() {
        return categories.list(params());
    }

    public Map<String, Object> lock(long pid) {
        return found(products.lock(params("id", pid)));
    }

    public Map<String, Object> detail(long pid, Map<String, Object> actor) {
        Map<String, Object> p = found(products.findById(params("id", pid)));
        boolean privileged = actor != null && (actor.get("role").equals("ADMIN") || id(actor, "id") == id(p, "owner_id"));
        if (!privileged) checkPublic(p);
        p.put("available_quantity", availableQuantity(p));
        List<Map<String,Object>> history=new ArrayList<>();
        if(privileged){history.addAll(reviews.listByProduct(params("product_id",pid)));history.addAll(ai.history(pid));history.sort(Comparator.comparing((Map<String,Object> row)->Objects.toString(row.get("created_at"),"").replace('T',' ')).reversed());}
        p.put("reviews",history);
        if(privileged) p.put("active_applications",connections.countActive(params("product_id",pid)));
        return p;
    }

    public void checkPublic(Map<String, Object> p) {
        check(new BigDecimal(p.get("quantity").toString()).signum() > 0 && p.get("status").equals("APPROVED") && !date(p.get("supply_date").toString()).isBefore(LocalDate.now()) && id(p, "owner_enabled") == 1 && id(p, "category_enabled") == 1, "信息未公开、已过期或已失效");
    }

    public Map<String, Object> list(Map<String, String> query, Map<String, Object> actor) {
        Map<String, Object> q = new LinkedHashMap<>(query);
        String scope = query.getOrDefault("scope", "public");
        check(List.of("public", "mine", "admin").contains(scope), "查询范围无效");
        q.remove("owner_id");
        q.remove("publicOnly");
        q.remove("recommendationTerms");
        q.remove("exclude_id");
        q.remove("recommendationScores");
        q.remove("recommendationIds");
        Map<Long,RecommendationService.Rank> ranking = Map.of();
        if (scope.equals("mine")) {
            role(actor, "FARMER");
            q.put("owner_id", id(actor, "id"));
        } else if (scope.equals("admin")) role(actor, "ADMIN");
        else {
            q.put("publicOnly", true);
            String mode = query.getOrDefault("sort", "recommended");
            String selection = query.getOrDefault("selection", "");
            check(List.of("", "popular", "seasonal", "presale").contains(selection), "商品标签无效");
            ranking = recommendations.rank(actor, selection.equals("popular") && mode.equals("recommended") ? "popular" : mode);
            Map<Long,Double> scores = new LinkedHashMap<>();
            ranking.forEach((pid,rank) -> scores.put(pid,rank.score()));
            q.put("recommendationScores", scores);
            if (List.of("seasonal", "presale").contains(mode)) q.put("recommendationIds", new ArrayList<>(scores.keySet()));
            if (!selection.isEmpty()) {
                var selected = recommendations.rank(actor, selection);
                var ids = selected.entrySet().stream()
                    .filter(entry -> !selection.equals("popular") || entry.getValue().popularity() > 0)
                    .map(Map.Entry::getKey).toList();
                q.put("recommendationIds", ids);
            }
        }
        String publication=query.getOrDefault("publication", "");
        check(List.of("","pending","published","rejected","ended","expiring","expired").contains(publication),"发布管理筛选无效");
        check(publication.isEmpty() || scope.equals("mine"),"发布管理筛选仅供农户本人使用");
        int page = Integer.parseInt(query.getOrDefault("page", "1"));
        check(page >= 1 && page <= 1000000, "页码无效");
        for (String key : List.of("min_price", "max_price"))
            if (q.containsKey(key) && !q.get(key).toString().isBlank()) q.put(key, number(q, key, true));
        if (q.containsKey("since") && !q.get("since").toString().isBlank())
            q.put("since", date(q.get("since").toString()).toString());
        q.put("size", 9);
        q.put("offset", (page - 1) * 9);
        List<Map<String,Object>> items=products.list(q);
        for(var item:items) {
            var rank=ranking.get(id(item,"id"));
            if(rank!=null) item.putAll(params("recommendation_reason",rank.reason(),"collaborative_score",rank.collaborative(),"is_seasonal",rank.seasonal(),"is_presale",rank.presale()));
        }
        return params("items", items, "total", products.countFiltered(q), "page", page);
    }

    @Transactional
    public long save(Map<String, Object> actor, Long pid, Map<String, Object> input) {
        role(actor, "FARMER");
        if (pid != null) {
            Map<String, Object> old = lock(pid);
            allowed(id(old, "owner_id") == id(actor, "id"));
            check(!old.get("status").equals("SOLD"), "已售出记录不能修改");
            noActive(pid);
        }
        Map<String, Object> m = params("owner_id", id(actor, "id"), "name", text(input, "name", 100), "origin", text(input, "origin", 120), "quantity", number(input, "quantity", false), "unit", text(input, "unit", 10), "price", number(input, "price", true), "reason", text(input, "reason", 1500), "phone", phone(input));
        long cid = Long.parseLong(text(input, "category_id", 20));
        Map<String, Object> c = found(categories.findById(params("id", cid)));
        check(id(c, "enabled") == 1, "分类已停用");
        m.put("category_id", cid);
        String day = text(input, "supply_date", 10), start = text(input, "supply_start", 10);
        check(!date(day).isBefore(LocalDate.now()), "供应截止日期不能早于今天");
        check(!date(start).isAfter(date(day)), "供应开始日期不能晚于截止日期");
        m.put("supply_date", day);
        m.put("supply_start", start);
        String image = text(input, "image", 200);
        check(image.matches("/uploads/[a-f0-9-]+\\.(png|jpg)") || List.of("/demo/fruit.svg", "/demo/vegetable.svg", "/demo/grain.svg").contains(image), "请先上传产品图片");
        if (image.startsWith("/uploads/"))
            check(java.nio.file.Files.isRegularFile(java.nio.file.Paths.get(image.substring(1))), "产品图片不存在，请重新上传");
        m.put("image", image);
        if (pid == null) products.insert(m);
        else {
            m.put("id", pid);
            products.update(m);
        }
        ai.enqueue("PRODUCT",id(m,"id"));
        log.info("Product submitted id={} actor={}", m.get("id"), actor.get("id"));
        inbox.sendToAdmins("PRODUCT", id(m, "id"), "待审核农产品：" + m.get("name"));
        return id(m, "id");
    }

    // All stock-changing operations lock the product before locking its orders.
    public BigDecimal availableQuantity(Map<String, Object> product) {
        return new BigDecimal(product.get("quantity").toString())
                .subtract(connections.reservedQuantity(params("product_id", id(product, "id")))).max(BigDecimal.ZERO);
    }

    public void deductStock(long pid, BigDecimal quantity) {
        check(products.deductStock(params("id", pid, "quantity", quantity)) == 1,
                "库存不足，无法扣减，请刷新后重试");
    }

    @Transactional
    public void recordSale(Map<String, Object> actor, long pid, Map<String, Object> input) {
        role(actor, "FARMER");
        Map<String, Object> product = lock(pid);
        allowed(id(actor, "id") == id(product, "owner_id"));
        check(!product.get("status").equals("SOLD"), "该商品已售罄");
        BigDecimal quantity = number(input, "quantity", false);
        check(quantity.compareTo(availableQuantity(product)) <= 0, "售出数量不能超过可售库存（已扣除进行中订单的预留数量）");
        deductStock(pid, quantity);
        ai.invalidate("PRODUCT",pid);
        log.info("Manual sale product={} quantity={} actor={}", pid, quantity, actor.get("id"));
    }

    public void noActive(long pid) {
        check(connections.countActive(params("product_id", pid)) == 0, "请先处理该登记所有进行中的申请");
    }

    @Transactional
    public int reviewBatch(Map<String, Object> actor, List<Long> ids, Map<String, Object> input) {
        role(actor, "ADMIN");
        check(ids != null && !ids.isEmpty() && ids.size() <= 100, "请选择1至100件商品");
        check(ids.stream().allMatch(id -> id != null && id > 0), "商品编号无效");
        check(new HashSet<>(ids).size() == ids.size(), "不能重复选择同一商品");
        String result = text(input, "result", 20);
        check(List.of("APPROVED", "REJECTED").contains(result), "审核结果无效");
        reviewComment(input, result);
        List<Long> ordered = ids.stream().sorted().toList();
        // Lock in a fixed order and validate every row before changing any of them.
        for (long pid : ordered)
            check(lock(pid).get("status").equals("PENDING"), "所选商品已被处理，请刷新后重新选择");
        for (long pid : ordered) review(actor, pid, input);
        return ordered.size();
    }

    @Transactional
    public void review(Map<String, Object> actor, long pid, Map<String, Object> input) {
        role(actor, "ADMIN");
        Map<String, Object> p = lock(pid);
        check(p.get("status").equals("PENDING"), "仅待审核记录可以审核");
        String result = text(input, "result", 20);
        check(List.of("APPROVED", "REJECTED").contains(result), "审核结果无效");
        String comment = reviewComment(input, result);
        products.updateStatus(params("id", pid, "status", result));
        ai.invalidate("PRODUCT",pid);
        reviews.insert(params("product_id", pid, "admin_id", id(actor, "id"), "result", result, "comment", comment));
        boolean approved = result.equals("APPROVED");
        inbox.send(id(p, "owner_id"), "PRODUCT", pid,
                (approved ? "农产品审核通过：" : "农产品审核驳回：") + p.get("name"));
        if (approved && !date(p.get("supply_date").toString()).isBefore(LocalDate.now())) {
            Map<String, Object> published = found(products.findById(params("id", pid)));
            if (id(published, "owner_enabled") == 1 && id(published, "category_enabled") == 1)
                inbox.notifyBuyers(pid, published.get("name").toString(), published.get("category_name").toString());
        }
        log.info("Product reviewed id={} result={} admin={}", pid, result, actor.get("id"));
    }

    @Transactional
    public void status(Map<String, Object> actor, long pid, String next) {
        Map<String, Object> p = lock(pid);
        allowed(actor.get("role").equals("ADMIN") || id(actor, "id") == id(p, "owner_id"));
        check(List.of("WITHDRAWN", "SOLD").contains(next), "登记状态无效");
        check(!List.of("WITHDRAWN", "SOLD").contains(p.get("status")), "登记已结束");
        noActive(pid);
        if (next.equals("SOLD")) deductStock(pid, new BigDecimal(p.get("quantity").toString()));
        else products.updateStatus(params("id", pid, "status", next));
        ai.invalidate("PRODUCT",pid);
    }
}

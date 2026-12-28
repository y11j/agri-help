package cn.agri.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.time.LocalDate;
import java.util.*;
import static cn.agri.common.Rules.*;

/** User-based collaborative filtering with implicit purchase/favorite feedback. */
@Service
public class RecommendationService {
    private final JdbcTemplate db;
    private final MarketplaceProfiles profiles;
    private static final List<List<String>> SEASONS = List.of(
        List.of("橘","橙","柚","苹果","梨","白菜","萝卜","红薯"),
        List.of("橘","橙","草莓","白菜","萝卜","菠菜"),
        List.of("草莓","枇杷","菠菜","莴笋","春笋"),
        List.of("草莓","枇杷","樱桃","春笋","豌豆"),
        List.of("樱桃","枇杷","荔枝","黄瓜","蚕豆"),
        List.of("荔枝","桃","西瓜","杨梅","黄瓜","西红柿"),
        List.of("桃","西瓜","葡萄","甜瓜","西红柿","茄子"),
        List.of("葡萄","西瓜","桃","梨","玉米","南瓜"),
        List.of("苹果","梨","葡萄","猕猴桃","玉米","花生"),
        List.of("苹果","橘","柿","猕猴桃","稻米","红薯"),
        List.of("苹果","橘","橙","柚","白菜","萝卜"),
        List.of("苹果","橘","橙","柚","白菜","萝卜","土豆"));
    public record Rank(double score,String reason,double collaborative,double popularity,boolean seasonal,boolean presale) {}
    public RecommendationService(JdbcTemplate db,MarketplaceProfiles profiles) { this.db=db;this.profiles=profiles; }

    public Map<Long,Rank> rank(Map<String,Object> actor,String mode) {
        long uid=actor!=null && "BUYER".equals(actor.get("role")) ? id(actor,"id") : 0;
        List<String> terms=uid==0 ? List.of() : profiles.recommendationTerms(uid);
        // Aggregate repeated orders so creating many orders cannot grow a signal without limit.
        Map<Long,Map<Long,Double>> vectors=new HashMap<>();
        for(var row:db.queryForList("""
            SELECT feedback.user_id,feedback.product_id,MAX(feedback.weight) weight FROM (
              SELECT f.user_id,f.product_id,2.0 weight FROM marketplace_favorites f
              UNION ALL SELECT a.buyer_id,a.product_id,
                CASE WHEN a.status='COMPLETED' THEN 5.0 ELSE 3.0 END
                FROM applications a WHERE a.status IN ('COMPLETED','WAITING_SHIPMENT','WAITING_RECEIPT')
            ) feedback JOIN users u ON u.id=feedback.user_id AND u.enabled=1 AND u.role='BUYER'
            GROUP BY feedback.user_id,feedback.product_id
            """)) {
            vectors.computeIfAbsent(id(row,"user_id"),key->new HashMap<>()).put(id(row,"product_id"),((Number)row.get("weight")).doubleValue());
        }
        Map<Long,Double> target=vectors.getOrDefault(uid,Map.of());
        Map<Long,Double> collaborative=new HashMap<>(),popular=new HashMap<>();
        vectors.values().forEach(v->v.forEach((p,w)->popular.merge(p,w,Double::sum)));
        var neighbors=vectors.entrySet().stream().filter(e->e.getKey()!=uid)
            .map(e->Map.entry(e.getValue(),similarity(target,e.getValue())))
            .filter(e->e.getValue()>0).sorted(Map.Entry.<Map<Long,Double>,Double>comparingByValue().reversed()).limit(30).toList();
        double totalSimilarity=neighbors.stream().mapToDouble(Map.Entry::getValue).sum();
        if(totalSimilarity>0) for(var neighbor:neighbors) neighbor.getKey().forEach((pid,w)->{
            if(!target.containsKey(pid)) collaborative.merge(pid,neighbor.getValue()*w/5/totalSimilarity,Double::sum);
        });
        Map<Long,Rank> result=new LinkedHashMap<>();
        LocalDate today=LocalDate.now();
        for(var p:db.queryForList("""
            SELECT p.id,p.name,p.supply_start,c.name category_name FROM products p
            JOIN users u ON u.id=p.owner_id JOIN categories c ON c.id=p.category_id
            WHERE p.status='APPROVED' AND p.quantity>0 AND p.supply_date>=CURRENT_DATE AND u.enabled=1 AND c.enabled=1
            """)) {
            long pid=id(p,"id");String name=p.get("name").toString();String category=p.get("category_name").toString();
            double tags=tagScore(terms,name,category),cf=collaborative.getOrDefault(pid,0.0),hot=Math.log1p(popular.getOrDefault(pid,0.0));
            boolean seasonal=isSeasonal(name,today),presale=LocalDate.parse(p.get("supply_start").toString()).isAfter(today);
            if(terms.contains("当季鲜品") && seasonal && !presale) tags+=2;
            if(terms.contains("预售采购") && presale) tags+=2;
            if(mode.equals("seasonal") && (!seasonal || presale) || mode.equals("presale") && !presale) continue;
            double score=switch(mode) {
                case "popular" -> hot;
                case "seasonal" -> 1+hot*.2+tags*.1;
                case "presale" -> 1+hot*.2+tags*.1;
                default -> cf*8+tags+hot*.4+(seasonal&&!presale ? .8:0)+(presale?.2:0);
            };
            String reason=mode.equals("presale") ? "预售好物" : mode.equals("seasonal") ? "当季鲜品" : mode.equals("popular") && hot>0 ? "热门采购" : cf>0 ? "相似采购商也喜欢" : tags>0 ? "符合采购标签" : hot>0 ? "热门采购" : seasonal&&!presale ? "当季鲜品" : presale ? "预售好物" : "发现产地好物";
            result.put(pid,new Rank(score,reason,cf,hot,seasonal,presale));
        }
        return result;
    }
    public static double similarity(Map<Long,Double> a,Map<Long,Double> b) {
        if(a.isEmpty()||b.isEmpty())return 0;
        double dot=0;int shared=0;
        for(var e:a.entrySet())if(b.containsKey(e.getKey())) { dot+=e.getValue()*b.get(e.getKey());shared++; }
        double na=Math.sqrt(a.values().stream().mapToDouble(v->v*v).sum());
        double nb=Math.sqrt(b.values().stream().mapToDouble(v->v*v).sum());
        return na==0||nb==0?0:dot/(na*nb)*shared/(shared+2.0);
    }
    public static boolean isSeasonal(String name,LocalDate date) { return SEASONS.get(date.getMonthValue()-1).stream().anyMatch(name::contains); }
    private static double tagScore(List<String> terms,String name,String category) {
        return terms.stream().mapToDouble(term->name.equals(term)?5:name.contains(term)?3:category.contains(term)?2:0).sum();
    }
}

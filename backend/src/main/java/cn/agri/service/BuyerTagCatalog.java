package cn.agri.service;

import org.springframework.stereotype.Component;
import java.util.*;
import static cn.agri.common.Rules.*;

@Component
public class BuyerTagCatalog {
    private static final Map<String, List<String>> GROUPS = new LinkedHashMap<>();
    static {
        GROUPS.put("经营行业", List.of("餐饮", "食堂", "酒店", "生鲜超市", "社区团购", "水果批发", "蔬菜批发", "干货批发", "粮食加工", "烘焙", "鲜榨", "果汁", "健康食品", "电商零售", "农贸市场", "食品加工"));
        GROUPS.put("采购品类", List.of("水果", "蔬菜", "粮油", "蛋", "米面", "杂粮", "豆类", "薯类", "菌菇", "坚果", "干果", "蜂蜜", "茶叶", "调味农产"));
        GROUPS.put("常购农产", List.of("苹果", "鲜橙", "蜜橘", "梨", "桃", "葡萄", "草莓", "西瓜", "香蕉", "猕猴桃", "西红柿", "土豆", "白菜", "萝卜", "红薯", "黄瓜", "辣椒", "南瓜", "玉米", "稻米", "小麦", "大豆", "鸡蛋", "香菇", "木耳", "花生", "核桃"));
        GROUPS.put("采购偏好", List.of("产地直采", "当季鲜品", "预售采购", "长期供货", "批量采购", "小批量试采", "本地供应", "助农采购"));
    }
    public List<Map<String, Object>> groups() {
        return GROUPS.entrySet().stream().map(e -> params("name", e.getKey(), "tags", e.getValue())).toList();
    }
    public String validate(Object value) {
        String raw = Objects.toString(value, "").trim();
        check(raw.length() <= 240, "标签总长度不能超过240字");
        List<String> selected = MarketplaceProfiles.tags(raw);
        Set<String> allowed = new HashSet<>();
        GROUPS.values().forEach(allowed::addAll);
        check(selected.size() <= 12, "最多选择12个采购标签");
        check(selected.stream().allMatch(allowed::contains), "请从提供的采购标签中选择");
        return String.join(",", selected);
    }
}

package cn.agri.service;

import org.springframework.stereotype.Component;
import java.util.*;
import static cn.agri.common.Rules.*;

@Component
public class FarmerTagCatalog {
    private static final Map<String,List<String>> GROUPS = new LinkedHashMap<>();
    static {
        GROUPS.put("水果", List.of("苹果","鲜橙","蜜橘","柚子","梨","桃","葡萄","草莓","西瓜","香蕉","猕猴桃","柠檬","芒果","荔枝","龙眼","蓝莓","樱桃","枣"));
        GROUPS.put("蔬菜", List.of("西红柿","土豆","白菜","萝卜","红薯","黄瓜","辣椒","南瓜","茄子","莲藕","大蒜","生姜","洋葱","芹菜","菠菜","西兰花","生菜","冬瓜","丝瓜","豆角"));
        GROUPS.put("粮油豆类", List.of("稻米","小麦","玉米","大豆","绿豆","红豆","高粱","小米","燕麦","荞麦","花生","油菜","芝麻","油茶"));
        GROUPS.put("菌菇", List.of("香菇","木耳","平菇","金针菇","银耳","羊肚菌"));
        GROUPS.put("其他农产", List.of("核桃","板栗","杏仁","鸡蛋","鸭蛋","蜂蜜","茶叶","竹笋","莲子","百合"));
    }
    public List<Map<String,Object>> groups() {
        return GROUPS.entrySet().stream().map(e -> params("name",e.getKey(),"tags",e.getValue())).toList();
    }
    public String validate(Object value) {
        String raw=Objects.toString(value,"").trim();
        check(raw.length()<=240,"标签总长度不能超过240字");
        List<String> selected=MarketplaceProfiles.tags(raw);
        Set<String> allowed=new HashSet<>();GROUPS.values().forEach(allowed::addAll);
        check(selected.size()<=12,"最多选择12个农产标签");
        check(selected.stream().allMatch(allowed::contains),"请从提供的农产标签中选择");
        return String.join(",",selected);
    }
}

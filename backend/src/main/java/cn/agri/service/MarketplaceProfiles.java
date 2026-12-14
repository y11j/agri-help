package cn.agri.service;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

import static cn.agri.common.Rules.*;

@Service
public class MarketplaceProfiles {
    private static final Map<String, List<String>> INDUSTRY_TERMS = Map.of(
            "餐饮", List.of("蔬菜", "粮油", "蛋"),
            "食堂", List.of("蔬菜", "粮油", "蛋"),
            "鲜榨", List.of("水果", "橘", "梨"),
            "果汁", List.of("水果", "橘", "梨"),
            "烘焙", List.of("蛋", "小麦", "红薯"),
            "粮食加工", List.of("粮油", "稻米", "玉米"));
    private final JdbcTemplate db;

    public MarketplaceProfiles(JdbcTemplate db) {
        this.db = db;
        new ResourceDatabasePopulator(new ClassPathResource("marketplace-schema.sql"))
                .execute(Objects.requireNonNull(db.getDataSource()));
    }

    public Map<String, Object> get(long userId) {
        return db.queryForList("SELECT tags, city_code FROM marketplace_profiles WHERE user_id=?", userId)
                .stream().findFirst().orElseGet(() -> params("tags", "", "city_code", ""));
    }

    public void save(long userId, String role, Map<String, Object> input) {
        Map<String, Object> previous = get(userId);
        String tags = Objects.toString(input.getOrDefault("tags", previous.get("tags")), "").trim();
        String city = role.equals("FARMER")
                ? Objects.toString(input.getOrDefault("city_code", previous.get("city_code")), "").trim() : "";
        check(tags.length() <= 240, "标签总长度不能超过240字");
        check(city.isEmpty() || city.matches("[0-9]{6}"), "请选择有效城市");
        db.update("""
                INSERT INTO marketplace_profiles(user_id,tags,city_code) VALUES (?,?,?)
                ON DUPLICATE KEY UPDATE tags=VALUES(tags), city_code=VALUES(city_code)
                """, userId, tags, city);
    }

    public static List<String> tags(Object value) {
        return Arrays.stream(Objects.toString(value, "").toLowerCase(Locale.ROOT).split("[,，、；;\\s]+"))
                .filter(tag -> !tag.isBlank()).distinct().limit(16).toList();
    }

    public List<String> recommendationTerms(long userId) {
        return expandTerms(get(userId).get("tags"));
    }

    public static List<String> expandTerms(Object value) {
        List<String> tags = tags(value);
        Set<String> terms = new LinkedHashSet<>(tags);
        INDUSTRY_TERMS.forEach((industry, matches) -> {
            if (tags.stream().anyMatch(tag -> tag.contains(industry))) terms.addAll(matches);
        });
        return List.copyOf(terms);
    }

    public List<Map<String, Object>> distribution() {
        Map<String, List<Map<String, Object>>> cities = db.queryForList("""
                SELECT p.city_code,p.tags FROM marketplace_profiles p JOIN users u ON u.id=p.user_id
                WHERE p.city_code<>'' AND u.role='FARMER' AND u.enabled=1
                """).stream().collect(Collectors.groupingBy(row -> row.get("city_code").toString(), TreeMap::new, Collectors.toList()));
        return cities.entrySet().stream().map(entry -> {
            Map<String, Long> crops = entry.getValue().stream().flatMap(row -> tags(row.get("tags")).stream())
                    .collect(Collectors.groupingBy(tag -> tag, Collectors.counting()));
            List<String> mainCrops = crops.entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                    .limit(6).map(Map.Entry::getKey).toList();
            return params("city_code", entry.getKey(), "count", entry.getValue().size(), "crops", mainCrops);
        }).toList();
    }
}

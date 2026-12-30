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
            "粮食加工", List.of("粮油", "稻米", "玉米"),
            "米面", List.of("稻米", "小麦"),
            "杂粮", List.of("玉米", "豆"),
            "薯类", List.of("土豆", "红薯"),
            "菌菇", List.of("香菇", "木耳"));
    private final JdbcTemplate db;
    private final BuyerTagCatalog catalog;
    private final FarmerTagCatalog farmerCatalog;

    public MarketplaceProfiles(JdbcTemplate db, BuyerTagCatalog catalog, FarmerTagCatalog farmerCatalog) {
        this.db = db;
        this.catalog = catalog;
        this.farmerCatalog = farmerCatalog;
        new ResourceDatabasePopulator(new ClassPathResource("marketplace-schema.sql"))
                .execute(Objects.requireNonNull(db.getDataSource()));
        Integer avatarColumn = db.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='marketplace_profiles' AND COLUMN_NAME='avatar'", Integer.class);
        if (avatarColumn != null && avatarColumn == 0)
            db.execute("ALTER TABLE marketplace_profiles ADD COLUMN avatar VARCHAR(200) NOT NULL DEFAULT ''");
        // Additive migration for existing MySQL 5.7/8 installations.
        Map<String,String> demandColumns=Map.of("delivery_region","VARCHAR(120) NOT NULL DEFAULT ''",
            "updated_at","TIMESTAMP NULL DEFAULT NULL","closed_at","TIMESTAMP NULL DEFAULT NULL");
        demandColumns.forEach((column,definition)->{
            Integer count=db.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='marketplace_demands' AND COLUMN_NAME=?",Integer.class,column);
            if(count!=null && count==0) db.execute("ALTER TABLE marketplace_demands ADD COLUMN "+column+" "+definition);
        });
        Integer postImages=db.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='marketplace_posts' AND COLUMN_NAME='images'",Integer.class);
        if(postImages!=null && postImages==0) db.execute("ALTER TABLE marketplace_posts ADD COLUMN images VARCHAR(2000) NOT NULL DEFAULT ''");
        Map<String,String> snapshotColumns=Map.of(
            "snapshot_name","VARCHAR(100) NULL", "snapshot_image","VARCHAR(200) NULL",
            "snapshot_origin","VARCHAR(120) NULL", "snapshot_unit","VARCHAR(10) NULL",
            "snapshot_price","DECIMAL(12,2) NULL", "snapshot_farmer","VARCHAR(60) NULL",
            "snapshot_buyer","VARCHAR(60) NULL", "snapshot_version","INT NOT NULL DEFAULT 0",
            "recipient_name","VARCHAR(60) NOT NULL DEFAULT ''", "shipping_address","VARCHAR(300) NOT NULL DEFAULT ''");
        snapshotColumns.forEach((column,definition)->{
            Integer count=db.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='applications' AND COLUMN_NAME=?",Integer.class,column);
            if(count!=null && count==0) db.execute("ALTER TABLE applications ADD COLUMN "+column+" "+definition);
        });
        Integer rejectionColumn=db.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='applications' AND COLUMN_NAME='rejection_reason'",Integer.class);
        if(rejectionColumn!=null && rejectionColumn==0)db.execute("ALTER TABLE applications ADD COLUMN rejection_reason VARCHAR(500) NOT NULL DEFAULT ''");
    }

    public Map<String, Object> get(long userId) {
        return db.queryForList("SELECT tags, city_code, avatar FROM marketplace_profiles WHERE user_id=?", userId)
                .stream().findFirst().orElseGet(() -> params("tags", "", "city_code", "", "avatar", ""));
    }

    public void avatar(long userId, String url) {
        db.update("INSERT INTO marketplace_profiles(user_id,tags,city_code,avatar) VALUES (?,'','',?) ON DUPLICATE KEY UPDATE avatar=VALUES(avatar)", userId, url);
    }

    public void validateTags(String role, Map<String,Object> input) {
        if (role.equals("BUYER")) catalog.validate(input.get("tags"));
        if (role.equals("FARMER")) farmerCatalog.validate(input.get("tags"));
    }

    public void save(long userId, String role, Map<String, Object> input) {
        Map<String, Object> previous = get(userId);
        String tags = Objects.toString(input.getOrDefault("tags", previous.get("tags")), "").trim();
        String city = role.equals("FARMER")
                ? Objects.toString(input.getOrDefault("city_code", previous.get("city_code")), "").trim() : "";
        check(tags.length() <= 240, "标签总长度不能超过240字");
        if (role.equals("BUYER")) tags = catalog.validate(tags);
        if (role.equals("FARMER")) tags = farmerCatalog.validate(tags);
        check(city.isEmpty() || city.matches("[0-9]{6}"), "请选择有效城市");
        db.update("""
                INSERT INTO marketplace_profiles(user_id,tags,city_code) VALUES (?,?,?)
                ON DUPLICATE KEY UPDATE tags=VALUES(tags), city_code=VALUES(city_code)
                """, userId, tags, city);
    }

    public static List<String> tags(Object value) {
        return Arrays.stream(Objects.toString(value, "").toLowerCase(Locale.ROOT).split("[,，、；;\\s]+"))
                .filter(tag -> !tag.isBlank()).distinct().toList();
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

    public Map<String,Object> farmers(String province, String city, int page) {
        check(province.matches("[0-9]{2}") && (city.isEmpty() || city.matches("[0-9]{6}") && city.startsWith(province)), "地区无效");
        check(page >= 1 && page <= 1000000, "页码无效");
        String where=" FROM marketplace_profiles p JOIN users u ON u.id=p.user_id WHERE u.role='FARMER' AND u.enabled=1 AND LEFT(p.city_code,2)=? AND (?='' OR p.city_code=?)";
        Long total=db.queryForObject("SELECT COUNT(*)"+where,Long.class,province,city,city);
        var items=db.queryForList("SELECT u.id,u.name,u.username,p.city_code,p.tags,p.avatar"+where+" ORDER BY u.id DESC LIMIT 20 OFFSET ?",province,city,city,(page-1)*20);
        return params("items",items,"total",total,"page",page);
    }
}

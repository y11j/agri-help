-- 推荐算法答辩演示数据（MySQL 5.7+）。仅在演示库执行。
-- 依赖 sql/01-schema.sql，以及后端启动后创建的 marketplace_profiles / marketplace_favorites。
-- 可重复执行：账号按 username、商品按演示名称、收藏按主键去重；不修改已有业务数据。
USE agri_help;
START TRANSACTION;

-- 这组账号的密码为 Demo123456；密码哈希沿用 sql/02-seed.sql 的演示采购方哈希。
INSERT IGNORE INTO users(username,password,name,phone,role,enabled) VALUES
('recdemo_target','FL0XMwBGwHzkhLKmzT+Cgw==:xBzt7YIpyw1DARU5KGRxFRwMKsoD8AkS+XPnyGK9dAk=','推荐演示·有行为采购方','13900001001','BUYER',1),
('recdemo_cold','FL0XMwBGwHzkhLKmzT+Cgw==:xBzt7YIpyw1DARU5KGRxFRwMKsoD8AkS+XPnyGK9dAk=','推荐演示·新采购方','13900001002','BUYER',1),
('recdemo_peer1','FL0XMwBGwHzkhLKmzT+Cgw==:xBzt7YIpyw1DARU5KGRxFRwMKsoD8AkS+XPnyGK9dAk=','推荐演示·相似采购方甲','13900001003','BUYER',1),
('recdemo_peer2','FL0XMwBGwHzkhLKmzT+Cgw==:xBzt7YIpyw1DARU5KGRxFRwMKsoD8AkS+XPnyGK9dAk=','推荐演示·相似采购方乙','13900001004','BUYER',1),
('recdemo_peer3','FL0XMwBGwHzkhLKmzT+Cgw==:xBzt7YIpyw1DARU5KGRxFRwMKsoD8AkS+XPnyGK9dAk=','推荐演示·热门采购方丙','13900001005','BUYER',1),
('recdemo_peer4','FL0XMwBGwHzkhLKmzT+Cgw==:xBzt7YIpyw1DARU5KGRxFRwMKsoD8AkS+XPnyGK9dAk=','推荐演示·热门采购方丁','13900001006','BUYER',1),
('recdemo_peer5','FL0XMwBGwHzkhLKmzT+Cgw==:xBzt7YIpyw1DARU5KGRxFRwMKsoD8AkS+XPnyGK9dAk=','推荐演示·热门采购方戊','13900001007','BUYER',1),
('recdemo_peer6','FL0XMwBGwHzkhLKmzT+Cgw==:xBzt7YIpyw1DARU5KGRxFRwMKsoD8AkS+XPnyGK9dAk=','推荐演示·热门采购方己','13900001008','BUYER',1);

INSERT IGNORE INTO marketplace_profiles(user_id,tags,city_code)
SELECT id,CASE WHEN username='recdemo_cold' THEN '苹果,当季鲜品,预售采购' ELSE '' END,''
FROM users WHERE username IN ('recdemo_target','recdemo_cold');

-- 取现有的一个启用农户和已启用分类；先确认演示库里有这些基础数据。
SET @demo_farmer_id = (SELECT id FROM users WHERE role='FARMER' AND enabled=1 ORDER BY id LIMIT 1);
SET @demo_farmer_phone = (SELECT phone FROM users WHERE id=@demo_farmer_id);
SET @demo_fruit_id = (SELECT id FROM categories WHERE name='新鲜水果' AND enabled=1 LIMIT 1);
SET @demo_vegetable_id = (SELECT id FROM categories WHERE name='时令蔬菜' AND enabled=1 LIMIT 1);

INSERT INTO products(owner_id,category_id,name,origin,quantity,unit,price,supply_start,supply_date,reason,image,phone,status)
SELECT @demo_farmer_id,d.category_id,d.name,'【模拟产地】演示基地',1000,'斤',d.price,d.supply_start,d.supply_date,
       '【演示数据】仅用于推荐算法答辩，不代表真实货源。',d.image,@demo_farmer_phone,'APPROVED'
FROM (
  SELECT @demo_fruit_id category_id,'【推荐演示】苹果' name,3.20 price,CURRENT_DATE supply_start,DATE_ADD(CURRENT_DATE,INTERVAL 30 DAY) supply_date,'/demo/fruit.svg' image
  UNION ALL SELECT @demo_vegetable_id,'【推荐演示】白菜',2.10,CURRENT_DATE,DATE_ADD(CURRENT_DATE,INTERVAL 30 DAY),'/demo/vegetable.svg'
  UNION ALL SELECT @demo_vegetable_id,'【推荐演示】香菇',8.50,CURRENT_DATE,DATE_ADD(CURRENT_DATE,INTERVAL 30 DAY),'/demo/vegetable.svg'
  UNION ALL SELECT @demo_fruit_id,'【推荐演示】苹果礼盒',12.00,CURRENT_DATE,DATE_ADD(CURRENT_DATE,INTERVAL 30 DAY),'/demo/fruit.svg'
  UNION ALL SELECT @demo_fruit_id,'【推荐演示】鲜橙',4.20,CURRENT_DATE,DATE_ADD(CURRENT_DATE,INTERVAL 30 DAY),'/demo/fruit.svg'
  UNION ALL SELECT @demo_vegetable_id,'【推荐演示】预售西红柿',3.80,DATE_ADD(CURRENT_DATE,INTERVAL 5 DAY),DATE_ADD(CURRENT_DATE,INTERVAL 35 DAY),'/demo/vegetable.svg'
) d
WHERE @demo_farmer_id IS NOT NULL AND d.category_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM products p WHERE p.owner_id=@demo_farmer_id AND p.name=d.name);

-- 目标用户收藏苹果和白菜；两位相似用户也收藏这两件，并额外收藏香菇。
-- 另外四位用户只收藏鲜橙，让鲜橙形成独立的热门信号。
INSERT IGNORE INTO marketplace_favorites(user_id,product_id)
SELECT u.id,p.id FROM users u JOIN products p ON p.owner_id=@demo_farmer_id
WHERE (u.username='recdemo_target' AND p.name IN ('【推荐演示】苹果','【推荐演示】白菜'))
   OR (u.username IN ('recdemo_peer1','recdemo_peer2') AND p.name IN ('【推荐演示】苹果','【推荐演示】白菜','【推荐演示】香菇'))
   OR (u.username IN ('recdemo_peer3','recdemo_peer4','recdemo_peer5','recdemo_peer6') AND p.name='【推荐演示】鲜橙');
COMMIT;

-- 核对演示数据：应有 6 件商品、8 位采购方、12 条收藏。
SELECT p.id,p.name,p.status,p.supply_start,p.supply_date,COUNT(f.user_id) favorite_count
FROM products p LEFT JOIN marketplace_favorites f ON f.product_id=p.id
WHERE p.owner_id=@demo_farmer_id AND p.name LIKE '【推荐演示】%'
GROUP BY p.id,p.name,p.status,p.supply_start,p.supply_date ORDER BY p.id;
SELECT u.username,p.name,2 AS favorite_weight
FROM marketplace_favorites f JOIN users u ON u.id=f.user_id JOIN products p ON p.id=f.product_id
WHERE u.username LIKE 'recdemo_%' AND p.name LIKE '【推荐演示】%'
ORDER BY u.username,p.id;

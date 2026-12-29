CREATE TABLE IF NOT EXISTS marketplace_profiles (
 user_id BIGINT PRIMARY KEY, tags VARCHAR(240) NOT NULL, city_code VARCHAR(6) NOT NULL DEFAULT '', avatar VARCHAR(200) NOT NULL DEFAULT '',
 FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS marketplace_favorites (
 user_id BIGINT NOT NULL, product_id BIGINT NOT NULL, created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(user_id, product_id), INDEX favorite_product(product_id),
 FOREIGN KEY(user_id) REFERENCES users(id), FOREIGN KEY(product_id) REFERENCES products(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS application_events (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, application_id BIGINT NOT NULL,
 from_status VARCHAR(20) NULL, to_status VARCHAR(20) NOT NULL, actor_id BIGINT NOT NULL,
 created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 INDEX application_event_order(application_id,id),
 FOREIGN KEY(application_id) REFERENCES applications(id) ON DELETE CASCADE,
 FOREIGN KEY(actor_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS marketplace_inbox (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, recipient_id BIGINT NOT NULL,
 kind VARCHAR(24) NOT NULL, target_id BIGINT NOT NULL, message VARCHAR(300) NOT NULL,
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, read_at TIMESTAMP NULL DEFAULT NULL,
 INDEX inbox_recipient (recipient_id, id), FOREIGN KEY (recipient_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS marketplace_messages (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, sender_id BIGINT NOT NULL, recipient_id BIGINT NOT NULL,
 body VARCHAR(1000) NOT NULL, product_id BIGINT NULL, created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 INDEX chat_pair (sender_id, recipient_id, id),
 FOREIGN KEY (sender_id) REFERENCES users(id), FOREIGN KEY (recipient_id) REFERENCES users(id),
 FOREIGN KEY (product_id) REFERENCES products(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS marketplace_demands (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, buyer_id BIGINT NOT NULL, category_id BIGINT NOT NULL,
 name VARCHAR(100) NOT NULL, quantity DECIMAL(12,2) NOT NULL, unit VARCHAR(10) NOT NULL,
 deadline DATE NOT NULL, description VARCHAR(1500) NOT NULL, status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
 delivery_region VARCHAR(120) NOT NULL DEFAULT '', updated_at TIMESTAMP NULL DEFAULT NULL, closed_at TIMESTAMP NULL DEFAULT NULL,
 review_comment VARCHAR(500) NOT NULL DEFAULT '', created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 INDEX demand_status_deadline (status, deadline, id),
 FOREIGN KEY (buyer_id) REFERENCES users(id), FOREIGN KEY (category_id) REFERENCES categories(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS marketplace_posts (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, farmer_id BIGINT NOT NULL, body VARCHAR(1500) NOT NULL,
 images VARCHAR(2000) NOT NULL DEFAULT '',
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, INDEX post_farmer (farmer_id, id),
 FOREIGN KEY (farmer_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_review_jobs (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, kind VARCHAR(12) NOT NULL, target_id BIGINT NOT NULL,
 state VARCHAR(20) NOT NULL DEFAULT 'QUEUED', name VARCHAR(100) NOT NULL DEFAULT '',
 snapshot MEDIUMTEXT NOT NULL, model VARCHAR(80) NOT NULL DEFAULT '', policy_version VARCHAR(30) NOT NULL DEFAULT 'agri-v1',
 decision VARCHAR(12) NULL, confidence DECIMAL(5,4) NULL, reason VARCHAR(500) NOT NULL DEFAULT '',
 created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), started_at TIMESTAMP(3) NULL, finished_at TIMESTAMP(3) NULL,
 INDEX ai_queue(state,id), INDEX ai_target(kind,target_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

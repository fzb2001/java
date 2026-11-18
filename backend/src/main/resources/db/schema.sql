-- 建表脚本（手工执行一次）
-- mysql -uroot -p < backend/src/main/resources/db/schema.sql
--
-- 不交给 spring.sql.init 自动执行：脚本包含 CREATE DATABASE / USE，
-- 需要先于数据源连接生效，由 Spring 初始化反而容易踩「库还不存在」的坑。

CREATE DATABASE IF NOT EXISTS mini_agent DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE mini_agent;

CREATE TABLE IF NOT EXISTS agent (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID',
    name VARCHAR(100) NOT NULL COMMENT 'Agent名称',
    description TEXT DEFAULT NULL COMMENT 'Agent描述',
    system_prompt TEXT DEFAULT NULL COMMENT '系统提示词',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX idx_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Agent定义表';

CREATE TABLE IF NOT EXISTS conversation (
    id VARCHAR(64) NOT NULL COMMENT '会话ID（前端生成 UUID，首条消息时创建）',
    agent_id BIGINT DEFAULT NULL COMMENT 'Agent ID',
    user_id VARCHAR(64) DEFAULT NULL COMMENT '用户标识',
    title VARCHAR(200) DEFAULT NULL COMMENT '会话标题（当前取首条用户消息截断）',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后活跃时间',
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='会话表';

CREATE TABLE IF NOT EXISTS chat_message (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '消息ID',
    conversation_id VARCHAR(64) NOT NULL COMMENT '会话ID',
    role VARCHAR(16) NOT NULL COMMENT '角色：user / assistant / system',
    content MEDIUMTEXT NOT NULL COMMENT '消息内容',
    trace_id VARCHAR(64) DEFAULT NULL COMMENT '关联执行 traceId',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_conv_id (conversation_id, id),
    INDEX idx_trace (trace_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='会话消息表';
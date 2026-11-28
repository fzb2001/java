-- V3 用户模块迁移（已有数据库执行一次）
-- mysql -uroot -p < backend/src/main/resources/db/migration-v3-user-auth.sql
--
-- 为什么单独一个文件：schema.sql 的 CREATE TABLE IF NOT EXISTS 不会给已存在的表加列，
-- 老库直接重跑 schema.sql 得不到 owner_id / user_id，这里显式补。
-- 全部语句可重复执行（先查 information_schema 再决定是否 ALTER）。

USE mini_agent;

CREATE TABLE IF NOT EXISTS app_user (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID',
    username      VARCHAR(32)  NOT NULL COMMENT '登录名，全局唯一',
    password_hash VARCHAR(100) NOT NULL COMMENT 'BCrypt 哈希，永不存明文',
    nickname      VARCHAR(50)  DEFAULT NULL COMMENT '显示名，为空时用登录名',
    role          VARCHAR(16)  NOT NULL DEFAULT 'USER' COMMENT '角色：ADMIN / USER',
    status        TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
    last_login_time DATETIME   DEFAULT NULL COMMENT '最近登录时间',
    create_time   DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time   DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY uk_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='平台用户表';

SET @sql := (SELECT IF(
    (SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = 'mini_agent' AND TABLE_NAME = 'agent' AND COLUMN_NAME = 'owner_id') = 0,
    'ALTER TABLE agent ADD COLUMN owner_id BIGINT DEFAULT NULL COMMENT ''创建者；NULL 表示平台内置'' AFTER id',
    'SELECT 1'));
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql := (SELECT IF(
    (SELECT COUNT(*) FROM information_schema.STATISTICS
     WHERE TABLE_SCHEMA = 'mini_agent' AND TABLE_NAME = 'agent' AND INDEX_NAME = 'idx_owner') = 0,
    'ALTER TABLE agent ADD INDEX idx_owner (owner_id)',
    'SELECT 1'));
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql := (SELECT IF(
    (SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = 'mini_agent' AND TABLE_NAME = 'execution_trace' AND COLUMN_NAME = 'user_id') = 0,
    'ALTER TABLE execution_trace ADD COLUMN user_id VARCHAR(64) DEFAULT NULL COMMENT ''发起人ID'' AFTER chain_id',
    'SELECT 1'));
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql := (SELECT IF(
    (SELECT COUNT(*) FROM information_schema.STATISTICS
     WHERE TABLE_SCHEMA = 'mini_agent' AND TABLE_NAME = 'execution_trace' AND INDEX_NAME = 'idx_user_time') = 0,
    'ALTER TABLE execution_trace ADD INDEX idx_user_time (user_id, create_time)',
    'SELECT 1'));
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 历史漂移修正：早期建表时 system_prompt 是 NOT NULL 且无默认值，
-- 但 DTO 允许不填，插入时不带该列会被 MySQL 严格模式拒绝（Field doesn't have a default value）。
-- 与 schema.sql 的 TEXT DEFAULT NULL 对齐。
ALTER TABLE agent MODIFY COLUMN system_prompt TEXT NULL COMMENT '系统提示词';

-- 历史会话的 user_id 是前端传的任意字符串（可能是空），
-- 登录体系上线后这些记录没有归属人，统一置空，由「无归属 = 仅管理员可见」兜底。
UPDATE conversation SET user_id = NULL WHERE user_id IS NOT NULL AND user_id NOT REGEXP '^[0-9]+$';

-- 已有的 Agent 全部视为平台内置（owner_id 保持 NULL）：
-- 这样老用户升级后不会突然看不到自己昨天建的 Agent，新用户也能直接试用。

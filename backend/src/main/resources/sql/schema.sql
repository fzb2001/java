-- ============================================================
-- Mini Agent Platform Database Schema
-- 根据实体类自动生成
-- ============================================================

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ============================================================
-- 系统用户表
-- 对应实体：SystemUser
-- ============================================================
DROP TABLE IF EXISTS `system_user`;
CREATE TABLE `system_user` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID，自增',
    `username` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '用户名，用于登录',
    `nickname` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '用户昵称，用于显示',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统用户表';

-- ============================================================
-- Agent 表
-- 对应实体：Agent
-- ============================================================
DROP TABLE IF EXISTS `agent`;
CREATE TABLE `agent` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `name` VARCHAR(128) NOT NULL DEFAULT '' COMMENT 'Agent名称',
    `description` TEXT COMMENT 'Agent描述信息',
    `system_prompt` TEXT NOT NULL COMMENT '系统提示词，用于指导Agent的行为和角色设定',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    INDEX `idx_name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Agent定义表';

-- ============================================================
-- 插入初始化数据
-- ============================================================
INSERT INTO `system_user` (`id`, `username`, `nickname`) VALUES (1, 'admin', '管理员');

SET FOREIGN_KEY_CHECKS = 1;
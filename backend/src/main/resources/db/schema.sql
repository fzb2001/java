-- 建表脚本（手工执行一次）
-- mysql -uroot -p < backend/src/main/resources/db/schema.sql
--
-- 不交给 spring.sql.init 自动执行：脚本包含 CREATE DATABASE / USE，
-- 需要先于数据源连接生效，由 Spring 初始化反而容易踩「库还不存在」的坑。

CREATE DATABASE IF NOT EXISTS mini_agent DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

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

CREATE TABLE IF NOT EXISTS agent (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID',
    owner_id BIGINT DEFAULT NULL COMMENT '创建者；NULL 表示平台内置，所有人可见',
    name VARCHAR(100) NOT NULL COMMENT 'Agent名称',
    description TEXT DEFAULT NULL COMMENT 'Agent描述',
    system_prompt TEXT DEFAULT NULL COMMENT '系统提示词',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX idx_name (name),
    INDEX idx_owner (owner_id)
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

CREATE TABLE IF NOT EXISTS execution_trace (
    trace_id          VARCHAR(64)  NOT NULL COMMENT '执行链路ID',
    conversation_id   VARCHAR(64)  DEFAULT NULL COMMENT '会话ID',
    chain_id          VARCHAR(64)  DEFAULT NULL COMMENT '协作链ID（多 Agent 串行时共享）',
    user_id           VARCHAR(64)  DEFAULT NULL COMMENT '发起人ID（隔离查询依据）',
    agent_id          BIGINT       DEFAULT NULL COMMENT 'Agent ID',
    user_input        MEDIUMTEXT   COMMENT '本轮用户输入',
    plan_id           VARCHAR(64)  DEFAULT NULL COMMENT '计划ID',
    goal              TEXT         COMMENT '计划目标',
    status            VARCHAR(32)  DEFAULT NULL COMMENT 'PlanStatus 枚举 code',
    success           TINYINT      NOT NULL DEFAULT 0 COMMENT '是否成功',
    error_message     TEXT         COMMENT '失败原因',
    step_count        INT          DEFAULT 0 COMMENT '步骤数',
    duration_ms       BIGINT       DEFAULT 0 COMMENT '总耗时（毫秒）',
    model_name        VARCHAR(64)  DEFAULT NULL COMMENT '最后一次调用的模型',
    prompt_tokens     INT          DEFAULT NULL COMMENT '提示词 token（端点不返回时为空）',
    completion_tokens INT          DEFAULT NULL COMMENT '生成 token（端点不返回时为空）',
    create_time       DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (trace_id),
    INDEX idx_conv_time (conversation_id, create_time),
    INDEX idx_chain_time (chain_id, create_time),
    INDEX idx_user_time (user_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='执行轨迹（一次执行一行）';

CREATE TABLE IF NOT EXISTS execution_step (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID',
    trace_id         VARCHAR(64)  NOT NULL COMMENT '执行链路ID',
    step_index       INT          NOT NULL COMMENT '步骤下标，从 0 开始',
    step_id          VARCHAR(64)  DEFAULT NULL COMMENT 'PlanStep ID',
    name             VARCHAR(200) DEFAULT NULL COMMENT '步骤名称',
    action           VARCHAR(64)  DEFAULT NULL COMMENT '能力标识',
    tool_name        VARCHAR(128) DEFAULT NULL COMMENT '实际执行的工具',
    selection_reason VARCHAR(512) DEFAULT NULL COMMENT '为什么选这个工具',
    selection_source VARCHAR(32)  DEFAULT NULL COMMENT 'single / rule / llm / fallback',
    input_json       MEDIUMTEXT   COMMENT '工具入参 JSON（截断 8KB）',
    output_json      MEDIUMTEXT   COMMENT '工具出参 JSON（截断 8KB）',
    success          TINYINT      NOT NULL DEFAULT 0 COMMENT '是否成功',
    error_message    TEXT         COMMENT '失败原因',
    duration_ms      BIGINT       DEFAULT 0 COMMENT '耗时（毫秒）',
    reflection       VARCHAR(512) DEFAULT NULL COMMENT 'M3 预留：反思结论',
    retry_count      INT          DEFAULT 0 COMMENT 'M3 预留：该步重试次数',
    create_time      DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_trace_step (trace_id, step_index)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='执行步骤轨迹（一个步骤一行）';
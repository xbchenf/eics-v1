-- ============================================================================
-- EICS 数据库初始化脚本
-- 由 MySQL 容器首次启动时自动执行
-- ============================================================================

-- 知识库文档主表
CREATE TABLE IF NOT EXISTS ek_document (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID',
    title       VARCHAR(500)  NOT NULL COMMENT '文档标题',
    file_name   VARCHAR(500)  NOT NULL COMMENT '原始文件名',
    file_type   VARCHAR(50)   NOT NULL COMMENT '文件类型：pdf/docx/txt/md',
    file_size   BIGINT        DEFAULT 0 COMMENT '文件大小（字节）',
    minio_path  VARCHAR(1000) DEFAULT '' COMMENT 'MinIO存储路径',
    status      VARCHAR(20)   DEFAULT 'PENDING' COMMENT '状态：PENDING/PARSING/READY/FAILED',
    chunk_count INT           DEFAULT 0 COMMENT '切片总数',
    create_time DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted     TINYINT       DEFAULT 0 COMMENT '逻辑删除：0未删/1已删',
    INDEX idx_status (status),
    INDEX idx_create_time (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='知识库文档主表';

-- 文档切片向量表
CREATE TABLE IF NOT EXISTS ek_document_chunk (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID',
    document_id BIGINT        NOT NULL COMMENT '所属文档ID',
    chunk_index INT           NOT NULL COMMENT '切片序号（从0开始）',
    content     MEDIUMTEXT    NOT NULL COMMENT '切片文本内容',
    char_count  INT           DEFAULT 0 COMMENT '切片字符数',
    milvus_id   BIGINT        DEFAULT NULL COMMENT 'Milvus向量ID',
    create_time DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_document_id (document_id),
    INDEX idx_milvus_id (milvus_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='文档切片向量表';

-- 聊天会话主表
CREATE TABLE IF NOT EXISTS cs_chat_session (
    id            VARCHAR(64)  PRIMARY KEY COMMENT '会话ID（UUID）',
    user_id       VARCHAR(100) DEFAULT '' COMMENT '用户标识',
    status        VARCHAR(20)  DEFAULT 'BOT' COMMENT '状态：BOT/WAITING/AGENT/CLOSED',
    agent_id      BIGINT       DEFAULT NULL COMMENT '分配坐席ID',
    rasa_sender_id VARCHAR(100) DEFAULT '' COMMENT 'Rasa sender_id',
    create_time   DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time   DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    close_time    DATETIME     DEFAULT NULL COMMENT '关闭时间',
    INDEX idx_status (status),
    INDEX idx_user_id (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='聊天会话主表';

-- 聊天消息明细表
CREATE TABLE IF NOT EXISTS cs_chat_message (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID',
    session_id  VARCHAR(64)   NOT NULL COMMENT '所属会话ID',
    sender_type VARCHAR(20)   NOT NULL COMMENT '发送方：USER/BOT/AGENT',
    content     MEDIUMTEXT    NOT NULL COMMENT '消息内容',
    msg_type    VARCHAR(20)   DEFAULT 'TEXT' COMMENT '消息类型：TEXT/IMAGE/FILE',
    metadata    TEXT          DEFAULT NULL COMMENT '附加元数据JSON',
    create_time DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_session_id (session_id),
    INDEX idx_create_time (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='聊天消息明细表';

-- 客服工单表
CREATE TABLE IF NOT EXISTS cs_service_order (
    id                VARCHAR(64)  PRIMARY KEY COMMENT '工单ID（UUID）',
    session_id        VARCHAR(64)  NOT NULL COMMENT '关联会话ID',
    phone             VARCHAR(20)  DEFAULT '' COMMENT '用户手机号',
    fault_description TEXT         NOT NULL COMMENT '故障描述',
    device_id         VARCHAR(200) DEFAULT '' COMMENT '设备编号',
    issue_type        VARCHAR(50)  DEFAULT 'OTHER' COMMENT '问题类型',
    status            VARCHAR(20)  DEFAULT 'PENDING' COMMENT '状态：PENDING/PROCESSING/RESOLVED/CLOSED',
    agent_id          BIGINT       DEFAULT NULL COMMENT '受理坐席ID',
    create_time       DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time       DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    resolve_time      DATETIME     DEFAULT NULL COMMENT '解决时间',
    INDEX idx_session_id (session_id),
    INDEX idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='客服工单表';

-- 人工坐席表
CREATE TABLE IF NOT EXISTS cs_agent (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '坐席ID',
    username        VARCHAR(50)   NOT NULL COMMENT '登录用户名',
    password_hash   VARCHAR(255)  NOT NULL COMMENT 'BCrypt 密码哈希',
    name            VARCHAR(100)  DEFAULT '' COMMENT '坐席姓名（显示用）',
    role            VARCHAR(20)   DEFAULT 'AGENT' COMMENT '角色：ADMIN/AGENT',
    status          VARCHAR(20)   DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/DISABLED',
    create_time     DATETIME      DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME      DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE INDEX idx_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='人工坐席表';

-- 种子数据：默认管理员坐席（密码: admin123）
INSERT INTO cs_agent (username, password_hash, name, role, status)
VALUES ('admin', '$2b$10$4.yc8UZ.ubEbGJIz6Fbl5uxRujsuxaKhakEib9Ve3sVsWYib.ljD2', '管理员', 'ADMIN', 'ACTIVE')
ON DUPLICATE KEY UPDATE username = username;

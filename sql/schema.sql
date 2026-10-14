-- ============================================================
-- 智能番剧库 (Smart Anime Library) — 数据库建表脚本
-- MySQL 8.0+  字符集 utf8mb4
-- ============================================================

CREATE DATABASE IF NOT EXISTS `smart_anime`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE `smart_anime`;

-- ------------------------------------------------------------
-- 番剧主表
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `anime`;
CREATE TABLE `anime` (
  `id`                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `title`             VARCHAR(255) NOT NULL                COMMENT '中文名',
  `original_title`    VARCHAR(255) DEFAULT NULL            COMMENT '原名 / 日文名',
  `bangumi_id`        INT          DEFAULT NULL            COMMENT 'Bangumi 条目 ID',
  `mikan_bangumi_id`  INT          DEFAULT NULL            COMMENT 'mikan 番组 ID',
  `cover_url`         VARCHAR(768) DEFAULT NULL            COMMENT '封面图 URL',
  `summary`           TEXT                                 COMMENT '简介',
  `total_episodes`    INT          NOT NULL DEFAULT 0      COMMENT '总集数',
  `air_date`          DATE         DEFAULT NULL            COMMENT '放送开始日期',
  `air_weekday`       TINYINT      DEFAULT NULL            COMMENT '放送星期 1=周一 … 7=周日',
  `status`            VARCHAR(16)  NOT NULL DEFAULT 'WATCHING'
                      COMMENT '观看状态 WATCHING/COMPLETED/PAUSED/DROPPED/PLANNED',
  `rating`            DECIMAL(3,1) DEFAULT NULL            COMMENT 'Bangumi 评分',
  `tags`              VARCHAR(512) DEFAULT NULL            COMMENT '标签，逗号分隔',
  `deleted`           TINYINT      NOT NULL DEFAULT 0      COMMENT '逻辑删除 0=正常 1=已删',
  `created_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_bangumi_id` (`bangumi_id`),
  KEY `idx_title`  (`title`),
  KEY `idx_status` (`status`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='番剧表';


-- ------------------------------------------------------------
-- 剧集表
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `episode`;
CREATE TABLE `episode` (
  `id`                BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `anime_id`          BIGINT        NOT NULL                COMMENT '所属番剧',
  `episode_no`        DECIMAL(6,1)  NOT NULL                COMMENT '集数，支持 12.5 这类特殊集',
  `title`             VARCHAR(255)  DEFAULT NULL            COMMENT '集标题',
  `file_path`         VARCHAR(1024) DEFAULT NULL            COMMENT '本地视频文件绝对路径',
  `subtitle_path`     VARCHAR(1024) DEFAULT NULL            COMMENT '字幕文件路径',
  `file_size`         BIGINT        DEFAULT NULL            COMMENT '文件字节数',
  `duration_seconds`  INT           DEFAULT NULL            COMMENT '时长（秒）',
  `torrent_hash`      VARCHAR(64)   DEFAULT NULL            COMMENT '来源种子 infoHash',
  `status`            VARCHAR(16)   NOT NULL DEFAULT 'MISSING'
                      COMMENT '状态 MISSING/DOWNLOADING/READY/ERROR',
  `watched`           TINYINT       NOT NULL DEFAULT 0      COMMENT '是否已看完',
  `progress_seconds`  INT           NOT NULL DEFAULT 0      COMMENT '播放进度（秒），用于续播',
  `created_at`        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_anime_ep` (`anime_id`, `episode_no`),
  KEY `idx_torrent_hash` (`torrent_hash`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='剧集表';


-- ------------------------------------------------------------
-- 候选资源表（从 mikan 搜到 / 订阅发现的资源）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `resource`;
CREATE TABLE `resource` (
  `id`            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `infohash`      VARCHAR(64)   NOT NULL                COMMENT '种子 infoHash（btih）',
  `anime_id`      BIGINT        DEFAULT NULL            COMMENT '关联番剧，可为空',
  `title`         VARCHAR(768)  NOT NULL                COMMENT '资源原始标题',
  `subgroup`      VARCHAR(191)  DEFAULT NULL            COMMENT '字幕组',
  `episode_no`    DECIMAL(6,1)  DEFAULT NULL            COMMENT '单集集数；合集为 NULL',
  `episode_range` VARCHAR(32)   DEFAULT NULL            COMMENT '集数区间，如 01-13',
  `language`      VARCHAR(32)   DEFAULT NULL            COMMENT '语言 简体/繁体/简繁/日语等',
  `resolution`    VARCHAR(32)   DEFAULT NULL            COMMENT '分辨率 1080p/2160p 等',
  `format`        VARCHAR(32)   DEFAULT NULL            COMMENT '格式 BDrip/MP4/MKV 等',
  `size_bytes`    BIGINT        DEFAULT NULL            COMMENT '文件字节数',
  `magnet`        VARCHAR(2048) DEFAULT NULL            COMMENT '磁力链接（按需抓取后回填）',
  `torrent_url`   VARCHAR(1024) DEFAULT NULL            COMMENT '.torrent 下载地址',
  `episode_url`   VARCHAR(1024) DEFAULT NULL            COMMENT 'mikan 单集页地址',
  `published_at`  DATETIME      DEFAULT NULL            COMMENT '发布时间',
  `source`        VARCHAR(16)   NOT NULL DEFAULT 'MIKAN' COMMENT '来源 MIKAN/RSS/MANUAL',
  `created_at`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_infohash` (`infohash`),
  KEY `idx_anime`      (`anime_id`),
  KEY `idx_subgroup`   (`subgroup`),
  KEY `idx_published`  (`published_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='候选资源表';


-- ------------------------------------------------------------
-- 下载任务表（映射 qBittorrent 种子）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `download_task`;
CREATE TABLE `download_task` (
  `id`            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `infohash`      VARCHAR(64)   NOT NULL                COMMENT '种子 infoHash',
  `anime_id`      BIGINT        DEFAULT NULL            COMMENT '关联番剧',
  `resource_id`   BIGINT        DEFAULT NULL            COMMENT '来源候选资源',
  `name`          VARCHAR(768)  DEFAULT NULL            COMMENT '种子名称',
  `save_path`     VARCHAR(1024) DEFAULT NULL            COMMENT 'qBittorrent 保存目录',
  `content_path`  VARCHAR(1024) DEFAULT NULL            COMMENT '下载内容路径（单文件为文件，多文件为根目录）',
  `size_bytes`    BIGINT        DEFAULT NULL            COMMENT '总字节数',
  `state`         VARCHAR(32)   DEFAULT NULL            COMMENT 'qBittorrent 原始状态',
  `progress`      DECIMAL(5,4)  NOT NULL DEFAULT 0      COMMENT '进度 0~1',
  `imported`      TINYINT       NOT NULL DEFAULT 0      COMMENT '是否已导入剧集表 0/1',
  `created_at`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_infohash` (`infohash`),
  KEY `idx_anime`    (`anime_id`),
  KEY `idx_imported` (`imported`, `progress`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='下载任务表';


-- ------------------------------------------------------------
-- 订阅表（RSS 自动追番）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `subscription`;
CREATE TABLE `subscription` (
  `id`                 BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `anime_id`           BIGINT       DEFAULT NULL            COMMENT '关联番剧',
  `mikan_bangumi_id`   INT          NOT NULL                COMMENT 'mikan 番组 ID',
  `subgroup_id`        INT          DEFAULT NULL            COMMENT 'mikan 字幕组 ID，为空表示全部',
  `subgroup_name`      VARCHAR(191) DEFAULT NULL            COMMENT '字幕组名称，保存订阅时解析一次后落库（避免列表读取依赖 mikan 可用性）',
  `keyword`            VARCHAR(191) DEFAULT NULL            COMMENT '标题过滤关键词，逗号分隔（任一命中）',
  `resolution_prefer`  VARCHAR(32)  DEFAULT NULL            COMMENT '分辨率偏好，如 1080p',
  `language_prefer`    VARCHAR(32)  DEFAULT NULL            COMMENT '语言偏好，如 简体',
  `auto_download`      TINYINT      NOT NULL DEFAULT 1      COMMENT '发现新集是否自动下载',
  `enabled`            TINYINT      NOT NULL DEFAULT 1      COMMENT '是否启用',
  `last_check_at`      DATETIME     DEFAULT NULL            COMMENT '上次检查时间',
  `last_seen_infohash` VARCHAR(64)  DEFAULT NULL            COMMENT '上次见到的最新种子，用于增量',
  `created_at`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_anime`   (`anime_id`),
  KEY `idx_enabled` (`enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订阅表';


-- ------------------------------------------------------------
-- 播放记录表
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `play_history`;
CREATE TABLE `play_history` (
  `id`           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `anime_id`     BIGINT        DEFAULT NULL            COMMENT '番剧',
  `episode_id`   BIGINT        DEFAULT NULL            COMMENT '剧集',
  `file_path`    VARCHAR(1024) DEFAULT NULL            COMMENT '播放的文件路径',
  `progress_sec` INT           NOT NULL DEFAULT 0      COMMENT '播放到的秒数',
  `played_at`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '播放时间',
  PRIMARY KEY (`id`),
  KEY `idx_episode` (`episode_id`),
  KEY `idx_played`  (`played_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='播放记录表';


-- ------------------------------------------------------------
-- 单行键值配置表（用户在界面里改、且必须活过一次重启的偏好）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `app_setting`;
CREATE TABLE `app_setting` (
  `setting_key`   VARCHAR(64)  NOT NULL COMMENT '键名',
  `setting_value` VARCHAR(255) DEFAULT NULL COMMENT '值',
  `updated_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后修改时间',
  PRIMARY KEY (`setting_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='单行键值配置表';

-- 这张表一开始是空的：读的时候没有这一行就按 auto 处理（规格 4.5），第一次在界面上改才会写入。
-- 所以这里**故意不插初始行** —— 新装的库和升级上来的库走的是同一条路径，少一个状态少一类 bug。


-- ------------------------------------------------------------
-- 初始化示例数据（可选，不需要可跳过）
-- ------------------------------------------------------------
INSERT INTO `anime` (`title`, `original_title`, `bangumi_id`, `mikan_bangumi_id`,
                     `cover_url`, `summary`, `total_episodes`, `air_date`, `air_weekday`,
                     `status`, `rating`, `tags`)
VALUES
('葬送的芙莉莲', '葬送のフリーレン', 400602, 3129,
 'https://lain.bgm.tv/pic/cover/l/1f/2f/400602_2Cz4S.jpg',
 '勇者一行打倒魔王后，精灵魔法使芙莉莲踏上了理解人类之旅。',
 28, '2023-09-29', 5, 'WATCHING', 8.9, '奇幻,冒险,治愈');

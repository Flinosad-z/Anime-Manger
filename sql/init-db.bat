@echo off
chcp 65001 >nul
setlocal enabledelayedexpansion
cd /d "%~dp0"

echo ============================================================
echo   智能番剧库 - 初始化数据库
echo ============================================================
echo.
echo 【警告】schema.sql 里每张表前都有 DROP TABLE IF EXISTS，
echo         执行它会先删除同名表再重建 —— **表里已有的数据会全部丢失**。
echo.
echo   番剧库还是空的（第一次装）  -^> 直接执行
echo   已经下过番、有观看记录了    -^> 千万别执行，会清空
echo.
echo 如果只是要给已有的库补上本次新增的表和列，
echo 请改用下面这两句，不要跑本脚本：
echo   CREATE TABLE IF NOT EXISTS app_setting (
echo     setting_key VARCHAR(64) NOT NULL, setting_value VARCHAR(255) DEFAULT NULL,
echo     updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
echo     PRIMARY KEY (setting_key)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
echo   ALTER TABLE subscription ADD COLUMN subgroup_name VARCHAR(191) DEFAULT NULL
echo         COMMENT '字幕组名称' AFTER subgroup_id;
echo.

set CONFIRM=
set /p CONFIRM=确认要重建所有表吗？输入 yes 继续，其它任意键退出：

if /i not "!CONFIRM!"=="yes" (
  echo.
  echo 已取消，没有做任何改动。
  pause
  exit /b 0
)

echo.
echo 准备执行 schema.sql …

rem ---------- 找 mysql 客户端 ----------
set MYSQL_BIN=
where mysql >nul 2>&1 && set MYSQL_BIN=mysql

if "!MYSQL_BIN!"=="" (
  for %%P in (
    "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
    "C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe"
    "C:\Program Files\MariaDB 11.4\bin\mysql.exe"
    "C:\xampp\mysql\bin\mysql.exe"
  ) do (
    if exist %%P if "!MYSQL_BIN!"=="" set MYSQL_BIN=%%~P
  )
)

if "!MYSQL_BIN!"=="" (
  echo.
  echo [错误] 没找到 mysql 命令行客户端。
  echo.
  echo 三种解决办法，任选一种：
  echo   1. 把 MySQL 的 bin 目录加进 PATH，例如
  echo      C:\Program Files\MySQL\MySQL Server 8.0\bin
  echo   2. 用图形工具导入：Navicat / Workbench / DBeaver 打开本目录的 schema.sql 执行
  echo   3. 用已有客户端连上后，把 schema.sql 内容整体复制粘贴执行
  echo.
  pause
  exit /b 1
)

echo 使用客户端：!MYSQL_BIN!
echo.

rem ---------- 用户名 ----------
set MYSQL_USER=root
set /p INPUT_USER=MySQL 用户名（直接回车用 root）:
if not "!INPUT_USER!"=="" set MYSQL_USER=!INPUT_USER!

echo.
echo 接下来会提示输入密码（密码不会被显示，也不会写进任何文件）。
echo.

"!MYSQL_BIN!" -u !MYSQL_USER! -p --default-character-set=utf8mb4 < "schema.sql"

if errorlevel 1 (
  echo.
  echo [失败] 建表没有成功。常见原因：
  echo   - 密码不对
  echo   - MySQL 服务没启动
  echo   - 该账号没有 CREATE DATABASE 权限
  echo.
  pause
  exit /b 1
)

echo.
echo [成功] 建表完成。核对结果（会再要一次密码）：
echo.
"!MYSQL_BIN!" -u !MYSQL_USER! -p --default-character-set=utf8mb4 -e ^
 "SELECT TABLE_NAME AS 表名, TABLE_COMMENT AS 注释 FROM information_schema.TABLES WHERE TABLE_SCHEMA='smart_anime' ORDER BY TABLE_NAME;"

echo.
echo 期望看到 7 张表：anime / app_setting / download_task / episode / play_history / resource / subscription
echo 以及一条示例数据：葬送的芙莉莲
echo.
pause

#!/bin/bash
# EICS Rasa 3.x 启动脚本 — 同时启动 Action Server (5055) 和 Core Server (5005)

# Redis 会话持久化 — 默认连接本地，Docker 环境由 docker-compose 覆盖
export REDIS_HOST=${REDIS_HOST:-localhost}
export REDIS_PORT=${REDIS_PORT:-6379}
export REDIS_PASSWORD=${REDIS_PASSWORD:-eics_redis_2024}

# 后台启动 Action Server
rasa run actions --port 5055 &
# 等待 Action Server 就绪
sleep 5

# 启动 Rasa Core（CORS 允许所有来源，适合开发环境）
rasa run --enable-api --cors "*" --port 5005

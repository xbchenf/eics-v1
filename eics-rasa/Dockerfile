# EICS Rasa 对话引擎 Dockerfile — Rasa 3.x
# Jieba 分词已内置，无需额外安装
FROM rasa/rasa:3.6.2

WORKDIR /app

# 安装 jieba（Rasa 3.x 需显式安装 jieba 包才能使用 JiebaTokenizer）
USER root
RUN pip install jieba --no-cache-dir
USER 1001

# 复制项目配置
COPY . .

# 端口
EXPOSE 5005
EXPOSE 5055

COPY start.sh .
USER root
RUN chmod +x start.sh
USER 1001
ENTRYPOINT ["./start.sh"]

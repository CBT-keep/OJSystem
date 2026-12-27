# 统一评测基础镜像：g++-13 / OpenJDK 21 / Python 3.12
# 构建：docker build -t oj-judge-runtime:1.0.0 docker/judge-runtime
FROM ubuntu:24.04@sha256:541f4bc68ba6724c7bbf055e3f8e9fd1be134f690a5521a22e7904249ed82f09

ENV DEBIAN_FRONTEND=noninteractive \
    LANG=C.UTF-8

RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        g++-13 \
        openjdk-21-jdk-headless \
        python3.12 \
        coreutils \
    && rm -rf /var/lib/apt/lists/* \
    && ln -sf /usr/bin/g++-13 /usr/bin/g++ \
    && ln -sf /usr/bin/python3.12 /usr/bin/python3 \
    && groupadd --gid 10001 judge \
    && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin judge

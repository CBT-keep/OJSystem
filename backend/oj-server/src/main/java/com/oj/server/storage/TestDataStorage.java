package com.oj.server.storage;

import java.io.InputStream;
import java.time.Duration;

public interface TestDataStorage {

    /**
     * 上传对象到私有 Bucket；不负责关闭调用方传入的 InputStream
     */
    void put(String objectKey, InputStream in, long sizeBytes, String contentType);

    /**
     * 签发短时效 GET 下载 URL（仅供服务端内部或 Worker 使用，不返回给普通用户接口）
     */
    String presignGet(String objectKey, Duration ttl);
}
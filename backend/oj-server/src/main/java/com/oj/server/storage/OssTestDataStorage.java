package com.oj.server.storage;

import com.aliyun.sdk.service.oss2.OSSClient;
import com.aliyun.sdk.service.oss2.PresignOptions;
import com.aliyun.sdk.service.oss2.models.GetObjectRequest;
import com.aliyun.sdk.service.oss2.models.PresignResult;
import com.aliyun.sdk.service.oss2.models.PutObjectRequest;
import com.aliyun.sdk.service.oss2.transport.BinaryData;
import com.oj.server.common.BizException;
import com.oj.server.common.ErrorCode;
import com.oj.server.config.OssProperties;
import java.io.InputStream;
import java.time.Duration;

import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnExpression("'${app.oss.region:}'.length() > 0")
public class OssTestDataStorage implements TestDataStorage {

    private static final Logger log = LoggerFactory.getLogger(OssTestDataStorage.class);

    private final OssProperties properties;
    private final OSSClient internalClient;
    private final ObjectProvider<OSSClient> publicClientProvider;

    public OssTestDataStorage(
            OssProperties properties,
            @Qualifier("internalOssClient") OSSClient internalClient,
            @Qualifier("publicPresignClient") ObjectProvider<OSSClient> publicClientProvider) {
        this.properties = properties;
        this.internalClient = internalClient;
        this.publicClientProvider = publicClientProvider;
    }

    /**
     * 上传测试数据
     * @param objectKey 对象键
     * @param in 输入流
     * @param sizeBytes 大小
     * @param contentType 内容类型
     */
    @Override
    public void put(String objectKey, InputStream in, long sizeBytes, String contentType) {
        if (objectKey == null || objectKey.isBlank()) {
            throw new IllegalArgumentException("objectKey 不能为空");
        }
        if (in == null || sizeBytes < 0 || sizeBytes > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("上传内容为空或长度非法");
        }
        PutObjectRequest request = PutObjectRequest.newBuilder()
                .bucket(properties.getBucket())
                .key(objectKey)
                .contentType(contentType)
                .contentLength((int) sizeBytes)
                .body(BinaryData.fromStream(in, sizeBytes))
                .build();
        try {
            internalClient.putObject(request);
            log.info("测试包已上传 OSS: key={}, sizeBytes={}", objectKey, sizeBytes);
        } catch (Exception ex) {
            log.error("测试包上传 OSS 失败: key={}", objectKey, ex);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "测试数据上传失败");
        }
    }

    /**
     * 签发下载 URL
     * @param objectKey 对象键
     * @param ttl URL 有效期
     * @return URL
     */
    @Override
    public String presignGet(String objectKey, Duration ttl) {
        if (objectKey == null || objectKey.isBlank()) {
            throw new IllegalArgumentException("objectKey 不能为空");
        }
        Duration effectiveTtl = (ttl == null || ttl.isZero() || ttl.isNegative())
                ? Duration.ofMinutes(properties.getPresignExpireMinutes())
                : ttl;
        OSSClient client = properties.isWorkerDownloadViaInternal()
                ? internalClient
                : requirePublicClient();
        PresignResult result = client.presign(
                GetObjectRequest.newBuilder()
                        .bucket(properties.getBucket())
                        .key(objectKey)
                        .build(),
                PresignOptions.newBuilder()
                        .expiration(effectiveTtl)
                        .build());
        return result.url();
    }

    /**
     * 获取公共客户端
     * @throws IllegalStateException 如果未配置公共客户端且未启用内部下载
     * @return 客户端
     */
    private OSSClient requirePublicClient() {
        OSSClient client = publicClientProvider.getIfAvailable();
        if (client == null) {
            throw new IllegalStateException(
                    "未配置 app.oss.public-custom-domain 且未启用 worker-download-via-internal，无法签发下载 URL");
        }
        return client;
    }
}

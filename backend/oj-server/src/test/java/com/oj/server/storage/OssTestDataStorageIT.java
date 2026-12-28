package com.oj.server.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.aliyun.sdk.service.oss2.OSSClient;
import com.aliyun.sdk.service.oss2.credentials.EnvironmentVariableCredentialsProvider;
import com.oj.server.config.OssProperties;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.ObjectProvider;

@Tag("oss-it")
@EnabledIfEnvironmentVariable(named = "OSS_IT_ENABLED", matches = "true")
class OssTestDataStorageIT {

    @Test
    void putPresignDownloadAndVerifySha256() throws Exception {
        OssProperties properties = new OssProperties();
        properties.setRegion(System.getenv("OSS_REGION"));
        properties.setBucket(System.getenv("OSS_BUCKET"));
        properties.setUseInternalEndpoint(Boolean.parseBoolean(
                System.getenv().getOrDefault("OSS_USE_INTERNAL_ENDPOINT", "false")));
        properties.setPublicCustomDomain(System.getenv().getOrDefault("OSS_PUBLIC_CUSTOM_DOMAIN", ""));
        properties.setWorkerDownloadViaInternal(Boolean.parseBoolean(
                System.getenv().getOrDefault("OSS_WORKER_DOWNLOAD_VIA_INTERNAL", "false")));

        OSSClient internalClient = OSSClient.newBuilder()
                .credentialsProvider(new EnvironmentVariableCredentialsProvider())
                .region(properties.getRegion())
                .useInternalEndpoint(properties.isUseInternalEndpoint())
                .build();
        OSSClient publicClient = null;
        if (!properties.getPublicCustomDomain().isBlank()) {
            publicClient = OSSClient.newBuilder()
                    .credentialsProvider(new EnvironmentVariableCredentialsProvider())
                    .region(properties.getRegion())
                    .endpoint(properties.getPublicCustomDomain())
                    .useCName(true)
                    .useInternalEndpoint(false)
                    .build();
        }
        try {
            OssTestDataStorage storage = new OssTestDataStorage(
                    properties, internalClient, providerOf(publicClient));

            String key = "it/" + UUID.randomUUID() + "/testdata.zip";
            byte[] content = "integration-test-content".getBytes(StandardCharsets.UTF_8);
            storage.put(key, new ByteArrayInputStream(content), content.length, "application/zip");

            String url = storage.presignGet(key, Duration.ofMinutes(2));
            HttpResponse<byte[]> response = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create(url)).GET().build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200, response.statusCode());
            assertEquals(sha256Hex(content), sha256Hex(response.body()));
        } finally {
            internalClient.close();
            if (publicClient != null) {
                publicClient.close();
            }
        }
    }

    private static ObjectProvider<OSSClient> providerOf(OSSClient client) {
        return new ObjectProvider<>() {
            @Override
            public OSSClient getObject() {
                return client;
            }

            @Override
            public OSSClient getObject(Object... args) {
                return client;
            }

            @Override
            public OSSClient getIfAvailable() {
                return client;
            }

            @Override
            public OSSClient getIfUnique() {
                return client;
            }
        };
    }

    private static String sha256Hex(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}

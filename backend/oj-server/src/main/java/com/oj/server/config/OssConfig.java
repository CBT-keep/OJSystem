package com.oj.server.config;

import com.aliyun.sdk.service.oss2.OSSClient;
import com.aliyun.sdk.service.oss2.credentials.EnvironmentVariableCredentialsProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(OssProperties.class)
public class OssConfig {

    // region 为空时不创建
    @Bean(destroyMethod = "close")
    @ConditionalOnExpression("'${app.oss.region:}'.length() > 0")
    public OSSClient internalOssClient(OssProperties properties) {
        return OSSClient.newBuilder()
                .credentialsProvider(new EnvironmentVariableCredentialsProvider())
                .region(properties.getRegion())
                .useInternalEndpoint(properties.isUseInternalEndpoint())
                .build();
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnExpression("'${app.oss.region:}'.length() > 0"
            + " && '${app.oss.public-custom-domain:}'.length() > 0")
    public OSSClient publicPresignClient(OssProperties properties) {
        return OSSClient.newBuilder()
                .credentialsProvider(new EnvironmentVariableCredentialsProvider())
                .region(properties.getRegion())
                .endpoint(properties.getPublicCustomDomain())
                .useCName(true)
                .useInternalEndpoint(false)
                .build();
    }
}
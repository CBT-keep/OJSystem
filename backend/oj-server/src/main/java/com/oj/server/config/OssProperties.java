package com.oj.server.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "app.oss")
public class OssProperties {

    private String region;
    private String bucket;
    private boolean useInternalEndpoint;
    private String publicCustomDomain;
    private int presignExpireMinutes = 10;
    private boolean workerDownloadViaInternal;

}
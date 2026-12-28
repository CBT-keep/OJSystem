package com.oj.server.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.aliyun.sdk.service.oss2.OSSClient;
import com.aliyun.sdk.service.oss2.PresignOptions;
import com.aliyun.sdk.service.oss2.models.GetObjectRequest;
import com.aliyun.sdk.service.oss2.models.PresignResult;
import com.aliyun.sdk.service.oss2.models.PutObjectRequest;
import com.aliyun.sdk.service.oss2.models.PutObjectResult;
import com.oj.server.common.BizException;
import com.oj.server.common.ErrorCode;
import com.oj.server.config.OssProperties;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

@ExtendWith(MockitoExtension.class)
class OssTestDataStorageTest {

    @Mock
    private OSSClient internalClient;

    @Mock
    private OSSClient publicClient;

    private OssProperties properties;

    @BeforeEach
    void setUp() {
        properties = new OssProperties();
        properties.setRegion("cn-hangzhou");
        properties.setBucket("oj-testdata-dev");
        properties.setPresignExpireMinutes(10);
    }

    @SuppressWarnings("unchecked")
    private OssTestDataStorage storage(OSSClient publicPresign) {
        ObjectProvider<OSSClient> provider = mock(ObjectProvider.class);
        lenient().when(provider.getIfAvailable()).thenReturn(publicPresign);
        return new OssTestDataStorage(properties, internalClient, provider);
    }

    @Test
    void putUploadsOriginalZipThroughInternalClient() throws Exception {
        byte[] bytes = "zip-content".getBytes(StandardCharsets.UTF_8);
        when(internalClient.putObject(any(PutObjectRequest.class))).thenReturn(mock(PutObjectResult.class));

        storage(null).put("problems/1/versions/1/testdata.zip",
                new ByteArrayInputStream(bytes), bytes.length, "application/zip");

        ArgumentCaptor<PutObjectRequest> captor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(internalClient).putObject(captor.capture());
        PutObjectRequest request = captor.getValue();
        assertEquals("oj-testdata-dev", request.bucket());
        assertEquals("problems/1/versions/1/testdata.zip", request.key());
        assertEquals("application/zip", request.contentType());
        assertEquals(bytes.length, request.contentLength().intValue());
        verifyNoInteractions(publicClient);
    }

    @Test
    void putWrapsOssFailureAsInternalError() {
        when(internalClient.putObject(any(PutObjectRequest.class)))
                .thenThrow(new RuntimeException("oss unavailable"));

        BizException ex = assertThrows(BizException.class, () -> storage(null).put(
                "problems/1/versions/1/testdata.zip",
                new ByteArrayInputStream(new byte[]{1}), 1, "application/zip"));
        assertEquals(ErrorCode.INTERNAL_ERROR, ex.getErrorCode());
    }

    @Test
    void putRejectsBlankObjectKeyAndInvalidSize() {
        assertThrows(IllegalArgumentException.class, () -> storage(null).put(
                " ", new ByteArrayInputStream(new byte[]{1}), 1, "application/zip"));
        assertThrows(IllegalArgumentException.class, () -> storage(null).put(
                "k", null, 1, "application/zip"));
        assertThrows(IllegalArgumentException.class, () -> storage(null).put(
                "k", new ByteArrayInputStream(new byte[]{1}), -1, "application/zip"));
    }

    @Test
    void presignUsesInternalClientWhenWorkerDownloadViaInternalEnabled() {
        properties.setWorkerDownloadViaInternal(true);
        PresignResult presignResult = mock(PresignResult.class);
        when(presignResult.url()).thenReturn("https://internal.example/signed");
        ArgumentCaptor<PresignOptions> optionsCaptor = ArgumentCaptor.forClass(PresignOptions.class);
        when(internalClient.presign(any(GetObjectRequest.class), optionsCaptor.capture()))
                .thenReturn(presignResult);

        Instant before = Instant.now();
        String url = storage(publicClient).presignGet("problems/1/versions/1/testdata.zip", Duration.ofMinutes(3));
        Instant after = Instant.now();

        assertEquals("https://internal.example/signed", url);
        Instant expiration = optionsCaptor.getValue().expiration().orElseThrow();
        assertTrue(expiration.isAfter(before.plus(Duration.ofMinutes(3)).minusSeconds(2)));
        assertTrue(expiration.isBefore(after.plus(Duration.ofMinutes(3)).plusSeconds(2)));
        verifyNoInteractions(publicClient);
    }

    @Test
    void presignUsesPublicClientAndDefaultTtl() {
        PresignResult presignResult = mock(PresignResult.class);
        when(presignResult.url()).thenReturn("https://oss-files.example.com/signed");
        ArgumentCaptor<GetObjectRequest> requestCaptor = ArgumentCaptor.forClass(GetObjectRequest.class);
        ArgumentCaptor<PresignOptions> optionsCaptor = ArgumentCaptor.forClass(PresignOptions.class);
        when(publicClient.presign(requestCaptor.capture(), optionsCaptor.capture())).thenReturn(presignResult);

        Instant before = Instant.now();
        String url = storage(publicClient).presignGet("problems/1/versions/1/testdata.zip", null);
        Instant after = Instant.now();

        assertEquals("https://oss-files.example.com/signed", url);
        assertEquals("oj-testdata-dev", requestCaptor.getValue().bucket());
        assertEquals("problems/1/versions/1/testdata.zip", requestCaptor.getValue().key());
        Instant expiration = optionsCaptor.getValue().expiration().orElseThrow();
        assertTrue(expiration.isAfter(before.plus(Duration.ofMinutes(10)).minusSeconds(2)));
        assertTrue(expiration.isBefore(after.plus(Duration.ofMinutes(10)).plusSeconds(2)));
        verifyNoInteractions(internalClient);
    }

    @Test
    void presignFailsClearlyWhenPublicClientMissing() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> storage(null).presignGet("problems/1/versions/1/testdata.zip", Duration.ofMinutes(1)));
        assertTrue(ex.getMessage().contains("public-custom-domain"));
    }
}

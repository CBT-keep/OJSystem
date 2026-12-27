package com.oj.server.config;

import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.xml.Jaxb2RootElementHttpMessageConverter;
import org.springframework.http.converter.xml.MappingJackson2XmlHttpMessageConverter;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web配置类
 */
@Configuration
public class WebConfig {

    /**
     * 项目引入了 swagger，而 swagger 会引入 jackson-dataformat-xml，导致默认的 MessageConverter 支持 XML，
     * 为了统一接口返回格式为 JSON，移除了 XML 转换器
     * @return WebMvcConfigurer
     */
    @Bean
    public WebMvcConfigurer jsonOnlyWebMvcConfigurer() {
        return new WebMvcConfigurer() {
            @Override
            public void extendMessageConverters(List<HttpMessageConverter<?>> converters) {
                converters.removeIf(converter -> converter instanceof MappingJackson2XmlHttpMessageConverter
                        || converter instanceof Jaxb2RootElementHttpMessageConverter);
            }
        };
    }
}

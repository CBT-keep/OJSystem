package com.oj.server.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.converter.xml.Jaxb2RootElementHttpMessageConverter;
import org.springframework.http.converter.xml.MappingJackson2XmlHttpMessageConverter;

class WebConfigTest {

    @Test
    void removesXmlConvertersAndKeepsJsonConverter() {
        List<HttpMessageConverter<?>> converters = new ArrayList<>(List.of(
                new MappingJackson2XmlHttpMessageConverter(),
                new Jaxb2RootElementHttpMessageConverter(),
                new MappingJackson2HttpMessageConverter()));

        new WebConfig().jsonOnlyWebMvcConfigurer().extendMessageConverters(converters);

        assertEquals(1, converters.size());
        assertInstanceOf(MappingJackson2HttpMessageConverter.class, converters.get(0));
    }
}

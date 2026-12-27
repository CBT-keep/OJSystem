package com.oj.server.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class TraceIdFilterTest {

    private final TraceIdFilter filter = new TraceIdFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void keepsValidIncomingTraceIdAndClearsMdcAfterRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/test");
        request.addHeader(TraceIdFilter.TRACE_ID_HEADER, "trace-abc_123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> traceIdInChain = new AtomicReference<>();

        filter.doFilter(request, response, (req, res) -> traceIdInChain.set(MDC.get(TraceIdFilter.TRACE_ID)));

        assertEquals("trace-abc_123", traceIdInChain.get());
        assertEquals("trace-abc_123", response.getHeader(TraceIdFilter.TRACE_ID_HEADER));
        assertNull(MDC.get(TraceIdFilter.TRACE_ID));
    }

    @Test
    void generatesTraceIdWhenMissingOrInvalid() throws Exception {
        MockHttpServletRequest missing = new MockHttpServletRequest("GET", "/api/test");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> generated = new AtomicReference<>();

        filter.doFilter(missing, response, (req, res) -> generated.set(MDC.get(TraceIdFilter.TRACE_ID)));

        assertNotNull(generated.get());
        assertTrue(generated.get().matches("[0-9a-f]{32}"));
        assertEquals(generated.get(), response.getHeader(TraceIdFilter.TRACE_ID_HEADER));

        MockHttpServletRequest invalid = new MockHttpServletRequest("GET", "/api/test");
        invalid.addHeader(TraceIdFilter.TRACE_ID_HEADER, "bad trace value\r\n");
        MockHttpServletResponse response2 = new MockHttpServletResponse();
        AtomicReference<String> regenerated = new AtomicReference<>();

        filter.doFilter(invalid, response2, (req, res) -> regenerated.set(MDC.get(TraceIdFilter.TRACE_ID)));

        assertNotNull(regenerated.get());
        assertTrue(regenerated.get().matches("[0-9a-f]{32}"));
        assertNull(MDC.get(TraceIdFilter.TRACE_ID));
    }
}

package org.apache.logging.log4j.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;

public final class WebLookupRepro {

    public static void main(final String[] args) throws Exception {
        final MockServletContext servletContext = new MockServletContext();
        final Log4jWebLifeCycle initializer = WebLoggerContextUtils.getWebLifeCycle(servletContext);
        initializer.start();
        final Log4jServletFilter filter = new Log4jServletFilter();
        filter.init(new MockFilterConfig(servletContext));
        final WebLookup lookup = new WebLookup();

        final MockHttpServletRequest noCookies = new MockHttpServletRequest(servletContext, "GET", "/no-cookies");
        System.out.println("getCookies() on a request without cookies: " + noCookies.getCookies());
        final FilterChain cookieChain = (request, response) -> {
            System.out.println("control ${web:request.uri} = " + lookup.lookup(null, "request.uri"));
            try {
                System.out.println("CASE 1 ${web:cookie.foo} = " + lookup.lookup(null, "cookie.foo"));
            } catch (final RuntimeException e) {
                System.out.println("CASE 1 ${web:cookie.foo} threw " + e);
            }
        };
        filter.doFilter(noCookies, new MockHttpServletResponse(), cookieChain);

        final MockHttpServletRequest outer = new MockHttpServletRequest(servletContext, "GET", "/outer");
        final MockHttpServletRequest inner = new MockHttpServletRequest(servletContext, "GET", "/inner");
        final List<String> seen = new ArrayList<>();
        final FilterChain nestedChain = (request, response) -> {
            seen.add(lookup.lookup(null, "request.uri"));
            @SuppressWarnings("unchecked")
            final BiConsumer<ServletRequest, Runnable> executor =
                    (BiConsumer<ServletRequest, Runnable>) servletContext.getAttribute("log4j.requestExecutor");
            executor.accept(inner, () -> seen.add(lookup.lookup(null, "request.uri")));
            seen.add(lookup.lookup(null, "request.uri"));
        };
        filter.doFilter(outer, new MockHttpServletResponse(), nestedChain);
        System.out.println("CASE 2 ${web:request.uri} before, inside and after a nested log4j.requestExecutor call = " + seen);
        initializer.stop();
    }
}

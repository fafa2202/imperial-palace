package com.imperialpalace.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Headers de segurança em toda resposta e cache longo só para os assets
 * com hash no nome (/assets/** — o nome muda a cada build, então o
 * navegador pode guardar por 1 ano). O index.html e a API nunca são
 * cacheados por esta regra.
 */
@Configuration
public class WebSegurancaConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/assets/**")
                .addResourceLocations("classpath:/static/assets/")
                .setCacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable());
        registry.addResourceHandler("/media/**")
                .addResourceLocations("classpath:/static/media/")
                .setCacheControl(CacheControl.maxAge(7, TimeUnit.DAYS).cachePublic());
        registry.addResourceHandler("/fonts/**")
                .addResourceLocations("classpath:/static/fonts/")
                .setCacheControl(CacheControl.maxAge(30, TimeUnit.DAYS).cachePublic());
    }

    @Bean
    public OncePerRequestFilter headersSeguranca() {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest req, HttpServletResponse resp,
                                            FilterChain chain) throws ServletException, IOException {
                resp.setHeader("X-Content-Type-Options", "nosniff");
                resp.setHeader("X-Frame-Options", "SAMEORIGIN");
                resp.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
                resp.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
                resp.setHeader("Cross-Origin-Opener-Policy", "same-origin");
                resp.setHeader("Content-Security-Policy",
                        "default-src 'self'; script-src 'self'; "
                                + "style-src 'self' 'unsafe-inline'; "
                                + "img-src 'self' data: blob:; media-src 'self' blob:; "
                                + "font-src 'self' data:; connect-src 'self'; "
                                + "object-src 'none'; base-uri 'self'; frame-ancestors 'self'; "
                                + "form-action 'self'");
                if (req.isSecure()) {
                    resp.setHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
                }
                if (req.getRequestURI() != null && req.getRequestURI().startsWith("/api/")) {
                    resp.setHeader("Cache-Control", "no-store");
                }
                chain.doFilter(req, resp);
            }
        };
    }
}

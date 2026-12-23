package com.padaria.pixprint.config;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class BodySizeLimitFilter extends OncePerRequestFilter {

    static final long LIMIT_BYTES = 256 * 1024;
    private static final Set<String> METODOS_COM_CORPO = Set.of("POST", "PUT", "PATCH");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = SecurityHeaderFilter.caminhoRelativo(request);
        return !path.startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        long contentLength = request.getContentLengthLong();
        if (contentLength > LIMIT_BYTES) {
            responderGrandeDemais(response);
            return;
        }

        if (contentLength < 0 && METODOS_COM_CORPO.contains(request.getMethod())) {
            ServletInputStream in = request.getInputStream();
            if (in != null) {
                byte[] body = in.readNBytes((int) LIMIT_BYTES + 1);
                if (body.length > LIMIT_BYTES) {
                    responderGrandeDemais(response);
                    return;
                }
                filterChain.doFilter(new CorpoEmCacheRequest(request, body), response);
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    private void responderGrandeDemais(HttpServletResponse response) throws IOException {
        response.setStatus(413);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"erro\":\"Requisição grande demais.\"}");
    }

    private static final class CorpoEmCacheRequest extends HttpServletRequestWrapper {
        private final byte[] body;

        CorpoEmCacheRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public int getContentLength() {
            return body.length;
        }

        @Override
        public long getContentLengthLong() {
            return body.length;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream bais = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override public int read() { return bais.read(); }
                @Override public int read(byte[] b, int off, int len) { return bais.read(b, off, len); }
                @Override public boolean isFinished() { return bais.available() == 0; }
                @Override public boolean isReady() { return true; }
                @Override public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException();
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            String enc = getCharacterEncoding();
            Charset charset = (enc != null && Charset.isSupported(enc))
                    ? Charset.forName(enc)
                    : StandardCharsets.UTF_8;
            return new BufferedReader(new InputStreamReader(getInputStream(), charset));
        }
    }
}
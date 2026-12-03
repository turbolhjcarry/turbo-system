package com.turbo.system.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.turbo.system.common.api.ApiResponse;
import com.turbo.system.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;

/**
 * Writes the shared {@link ApiResponse} envelope from inside the filter chain,
 * where {@code @RestControllerAdvice} cannot apply.
 */
final class SecurityErrorWriter {

    private SecurityErrorWriter() {
    }

    static void write(HttpServletResponse response, ObjectMapper objectMapper, ErrorCode errorCode)
            throws IOException {
        response.setStatus(errorCode.getStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getOutputStream(), ApiResponse.error(errorCode, errorCode.getMessage()));
    }
}

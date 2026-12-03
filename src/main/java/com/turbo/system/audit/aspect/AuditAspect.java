package com.turbo.system.audit.aspect;

import com.turbo.system.audit.entity.AuditLog;
import com.turbo.system.audit.repository.AuditLogRepository;
import com.turbo.system.common.api.ApiResponse;
import com.turbo.system.common.audit.Audited;
import com.turbo.system.common.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
@Order(Ordered.LOWEST_PRECEDENCE)
public class AuditAspect {

    private static final int DETAIL_LIMIT = 1500;

    private final AuditLogRepository auditLogRepository;

    @Around("@annotation(audited)")
    public Object around(ProceedingJoinPoint joinPoint, Audited audited) throws Throwable {
        Object result = joinPoint.proceed();
        try {
            record(joinPoint, audited, result);
        } catch (RuntimeException ex) {
            log.warn("failed to persist audit entry action={}: {}", audited.action(), ex.getMessage());
        }
        return result;
    }

    private void record(ProceedingJoinPoint joinPoint, Audited audited, Object result) {
        AuditLog entry = new AuditLog();
        entry.setRequestId(MDC.get("requestId"));
        entry.setActor(SecurityUtils.currentUsernameOrSystem());
        entry.setAction(audited.action());
        entry.setEntityType(audited.entityType());
        entry.setEntityId(resolveEntityId(result, joinPoint.getArgs()));
        entry.setDetail(truncate(joinPoint.getSignature().toShortString() + " args="
                + Arrays.toString(joinPoint.getArgs())));
        entry.setIp(clientIp());
        auditLogRepository.save(entry);
    }

    private String resolveEntityId(Object result, Object[] args) {
        Long id = extractId(result);
        if (id == null && args != null && args.length > 0) {
            id = extractId(args[0]);
        }
        return id == null ? null : id.toString();
    }

    private Long extractId(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof ApiResponse<?> response) {
            return extractId(response.getData());
        }
        Class<?> type = value.getClass();
        try {
            if (type.isRecord()) {
                for (RecordComponent component : type.getRecordComponents()) {
                    if ("id".equals(component.getName())) {
                        Method accessor = component.getAccessor();
                        accessor.trySetAccessible();
                        Object id = accessor.invoke(value);
                        return id instanceof Long longId ? longId : null;
                    }
                }
                return null;
            }
            Method getId = type.getMethod("getId");
            getId.trySetAccessible();
            Object id = getId.invoke(value);
            return id instanceof Long longId ? longId : null;
        } catch (ReflectiveOperationException ex) {
            return null;
        }
    }

    private String clientIp() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servletAttributes)) {
            return null;
        }
        HttpServletRequest request = servletAttributes.getRequest();
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private String truncate(String value) {
        if (value == null || value.length() <= DETAIL_LIMIT) {
            return value;
        }
        return value.substring(0, DETAIL_LIMIT);
    }
}

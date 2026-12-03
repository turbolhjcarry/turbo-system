package com.turbo.system.common.error;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum ErrorCode {

    OK(0, HttpStatus.OK, "ok"),

    VALIDATION_FAILED(40001, HttpStatus.BAD_REQUEST, "参数校验失败"),
    MALFORMED_REQUEST(40002, HttpStatus.BAD_REQUEST, "请求体格式错误"),

    UNAUTHORIZED(40101, HttpStatus.UNAUTHORIZED, "未认证或凭证已失效"),
    BAD_CREDENTIALS(40102, HttpStatus.UNAUTHORIZED, "用户名或密码错误"),
    TOKEN_INVALID(40103, HttpStatus.UNAUTHORIZED, "令牌无效或已过期"),
    REFRESH_TOKEN_REVOKED(40104, HttpStatus.UNAUTHORIZED, "刷新令牌已失效"),

    FORBIDDEN(40301, HttpStatus.FORBIDDEN, "无权执行该操作"),

    NOT_FOUND(40401, HttpStatus.NOT_FOUND, "资源不存在"),
    USER_NOT_FOUND(40402, HttpStatus.NOT_FOUND, "用户不存在"),
    PART_NOT_FOUND(40403, HttpStatus.NOT_FOUND, "物料不存在"),
    ECN_NOT_FOUND(40404, HttpStatus.NOT_FOUND, "变更单不存在"),
    BOM_LINE_NOT_FOUND(40405, HttpStatus.NOT_FOUND, "BOM 行不存在"),

    CONFLICT(40901, HttpStatus.CONFLICT, "资源状态冲突"),
    USERNAME_TAKEN(40902, HttpStatus.CONFLICT, "用户名已被占用"),
    EMAIL_TAKEN(40903, HttpStatus.CONFLICT, "邮箱已被占用"),
    PART_NUMBER_TAKEN(40904, HttpStatus.CONFLICT, "物料编码已存在"),
    BOM_LINE_EXISTS(40905, HttpStatus.CONFLICT, "该 BOM 关系已存在"),
    BOM_CYCLE_DETECTED(40906, HttpStatus.CONFLICT, "BOM 结构存在循环引用"),
    INVALID_STATE_TRANSITION(40907, HttpStatus.CONFLICT, "当前状态不允许该操作"),
    OPTIMISTIC_LOCK_CONFLICT(40908, HttpStatus.CONFLICT, "数据已被其他人修改，请刷新后重试"),
    CONCURRENT_MODIFICATION(40909, HttpStatus.CONFLICT, "并发修改冲突"),

    BUSINESS_RULE_VIOLATION(42201, HttpStatus.UNPROCESSABLE_ENTITY, "业务规则不满足"),

    INTERNAL_ERROR(50001, HttpStatus.INTERNAL_SERVER_ERROR, "服务器内部错误");

    private final int code;
    private final HttpStatus status;
    private final String message;

    ErrorCode(int code, HttpStatus status, String message) {
        this.code = code;
        this.status = status;
        this.message = message;
    }
}

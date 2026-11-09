package com.example.miniaagent.common.exception;

import lombok.Getter;

/**
 * 业务异常类
 * <p>
 * 用于封装业务逻辑中的异常情况，携带 HTTP 状态码、业务错误码和错误消息。
 * <p>
 * HTTP 状态码用于响应状态行，业务错误码用于响应体 {@code code}，
 * 二者分离后 403 / 409 / 422 等语义才不会互相混淆。
 */
@Getter
public class BusinessException extends RuntimeException {

    /**
     * HTTP 状态码
     */
    private final Integer httpStatus;

    /**
     * 业务错误码
     */
    private final Integer code;

    /**
     * 创建业务异常，使用默认 HTTP 500 / 业务码 -1
     *
     * @param message 错误消息
     */
    public BusinessException(String message) {
        this(500, -1, message);
    }

    /**
     * 创建业务异常，HTTP 状态码与业务码取同一值
     *
     * @param code    错误码（同时作为 HTTP 状态码）
     * @param message 错误消息
     */
    public BusinessException(Integer code, String message) {
        this(code, code, message);
    }

    /**
     * 创建业务异常，分别指定 HTTP 状态码与业务码
     *
     * @param httpStatus HTTP 状态码
     * @param code       业务错误码
     * @param message    错误消息
     */
    public BusinessException(Integer httpStatus, Integer code, String message) {
        super(message);
        this.httpStatus = httpStatus;
        this.code = code;
    }
}

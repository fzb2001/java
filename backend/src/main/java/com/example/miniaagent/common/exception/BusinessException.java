package com.example.miniaagent.common.exception;

import lombok.Getter;

/**
 * 业务异常类
 * <p>
 * 用于封装业务逻辑中的异常情况，携带自定义错误码和错误消息。
 */
@Getter
public class BusinessException extends RuntimeException {

    /**
     * 错误码
     */
    private final Integer code;

    /**
     * 创建业务异常，使用默认错误码 -1
     *
     * @param message 错误消息
     */
    public BusinessException(String message) {
        super(message);
        this.code = -1;
    }

    /**
     * 创建业务异常，指定错误码和错误消息
     *
     * @param code    错误码
     * @param message 错误消息
     */
    public BusinessException(Integer code, String message) {
        super(message);
        this.code = code;
    }
}
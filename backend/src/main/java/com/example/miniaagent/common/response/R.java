package com.example.miniaagent.common.response;

import lombok.Data;

/**
 * 统一响应封装类
 * <p>
 * 用于封装所有 API 接口的返回结果，确保前端能统一处理响应数据。
 *
 * @param <T> 响应数据的泛型类型
 */
@Data
public class R<T> {

    /**
     * 响应状态码，0 表示成功，非 0 表示失败
     */
    private Integer code;

    /**
     * 响应消息，用于描述操作结果
     */
    private String msg;

    /**
     * 响应数据，存储实际的业务数据
     */
    private T data;

    /**
     * 私有构造函数，防止直接实例化
     */
    private R() {
    }

    /**
     * 私有构造函数，用于创建响应对象
     *
     * @param code 状态码
     * @param msg  消息
     * @param data 数据
     */
    private R(Integer code, String msg, T data) {
        this.code = code;
        this.msg = msg;
        this.data = data;
    }

    /**
     * 创建成功响应，无数据
     *
     * @param <T> 数据类型
     * @return 成功响应对象
     */
    public static <T> R<T> success() {
        return new R<>(0, "success", null);
    }

    /**
     * 创建成功响应，带数据
     *
     * @param data 响应数据
     * @param <T>  数据类型
     * @return 成功响应对象
     */
    public static <T> R<T> success(T data) {
        return new R<>(0, "success", data);
    }

    /**
     * 创建成功响应，带消息和数据
     *
     * @param msg  响应消息
     * @param data 响应数据
     * @param <T>  数据类型
     * @return 成功响应对象
     */
    public static <T> R<T> success(String msg, T data) {
        return new R<>(0, msg, data);
    }

    /**
     * 创建失败响应，默认消息
     *
     * @param <T> 数据类型
     * @return 失败响应对象
     */
    public static <T> R<T> error() {
        return new R<>(-1, "error", null);
    }

    /**
     * 创建失败响应，带消息
     *
     * @param msg 错误消息
     * @param <T> 数据类型
     * @return 失败响应对象
     */
    public static <T> R<T> error(String msg) {
        return new R<>(-1, msg, null);
    }

    /**
     * 创建失败响应，带状态码和消息
     *
     * @param code 错误码
     * @param msg  错误消息
     * @param <T>  数据类型
     * @return 失败响应对象
     */
    public static <T> R<T> error(Integer code, String msg) {
        return new R<>(code, msg, null);
    }

    /**
     * 创建失败响应，带状态码、消息和数据
     * <p>
     * 用于失败时仍需回传执行详情（如 RuntimeResult 中的 plan / traceId / 失败步骤）的场景，
     * 避免前端只剩一条错误文本而丢失诊断信息。
     *
     * @param code 错误码
     * @param msg  错误消息
     * @param data 错误上下文数据
     * @param <T>  数据类型
     * @return 失败响应对象
     */
    public static <T> R<T> error(Integer code, String msg, T data) {
        return new R<>(code, msg, data);
    }
}
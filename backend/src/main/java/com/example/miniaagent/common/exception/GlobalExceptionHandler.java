package com.example.miniaagent.common.exception;

import com.example.miniaagent.common.response.R;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;

/**
 * 全局异常处理器
 * <p>
 * 统一处理所有 Controller 层抛出的异常，返回标准化的错误响应，
 * 并按异常语义设置 HTTP 状态码（响应体中的 {@code code} 与 HTTP 状态保持一致）。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 处理所有未捕获的异常
     *
     * @param e 异常对象
     * @return 错误响应
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<R<Void>> handleException(Exception e) {
        // Spring 6 的 MVC 异常（404 / 405 / 415 等）都实现了 ErrorResponse，保留其语义与状态码
        if (e instanceof ErrorResponse errorResponse) {
            HttpStatusCode status = errorResponse.getStatusCode();
            String detail = errorResponse.getBody() != null ? errorResponse.getBody().getDetail() : null;
            if (status.is5xxServerError()) {
                log.error("请求处理失败: status={}", status.value(), e);
            } else {
                log.warn("请求处理失败: status={}, detail={}", status.value(), detail);
            }
            return ResponseEntity.status(status)
                    .body(R.error(status.value(), detail != null ? detail : "请求处理失败"));
        }

        log.error("未捕获异常", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(R.error(500, "服务器内部错误"));
    }

    /**
     * 处理参数校验异常
     * <p>
     * 返回校验注解中声明的消息，避免前端收到笼统的"服务器内部错误"。
     *
     * @param e 参数校验异常
     * @return 错误响应
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<R<Void>> handleValidationException(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(FieldError::getDefaultMessage)
                .orElse("参数校验失败");
        log.warn("参数校验失败: {}", message);
        return ResponseEntity.badRequest().body(R.error(400, message));
    }

    /**
     * 处理请求体不可读异常（JSON 语法错误、类型不匹配等）
     *
     * @param e 请求体解析异常
     * @return 错误响应
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<R<Void>> handleNotReadableException(HttpMessageNotReadableException e) {
        log.warn("请求体解析失败: {}", e.getMessage());
        return ResponseEntity.badRequest().body(R.error(400, "请求体格式错误"));
    }

    /**
     * 处理异步请求超时（SSE 场景）
     * <p>
     * SSE 连接超时是预期内的收尾：用户把页面挂着不动、或模型比预期慢。
     * 按 WARN 记录即可，不该像未捕获异常那样打整页堆栈。
     * <p>
     * 客户端主动断开（关页面 / 断网）不走这里——写 SSE 失败已在
     * {@code SseStreamSink} 内部吞掉并标记连接关闭，不会冒泡到执行链。
     *
     * @param e 异步请求超时异常
     */
    @ExceptionHandler(AsyncRequestTimeoutException.class)
    public void handleAsyncTimeout(AsyncRequestTimeoutException e) {
        log.warn("异步请求超时（SSE 可能已被客户端放弃）: {}", e.getMessage());
    }

    /**
     * 处理业务异常
     * <p>
     * 业务码 404 映射为 HTTP 404，其余业务码按客户端错误处理（HTTP 400）。
     *
     * @param e 业务异常对象
     * @return 错误响应
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<R<Void>> handleBusinessException(BusinessException e) {
        log.warn("业务异常: httpStatus={}, code={}, message={}", e.getHttpStatus(), e.getCode(), e.getMessage());
        return ResponseEntity.status(e.getHttpStatus()).body(R.error(e.getCode(), e.getMessage()));
    }
}

package com.example.miniaagent.system.api.controller;

import com.example.miniaagent.common.response.R;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统控制器
 * <p>
 * 提供系统级别的 API 接口，如健康检查、系统信息等。
 */
@Slf4j
@RestController
@RequestMapping("/api/system")
public class SystemController {

    /**
     * 健康检查接口
     * <p>
     * 用于验证后端服务是否正常运行，返回 "pong" 表示服务正常。
     *
     * @return 响应对象，data 为 "pong"
     */
    @GetMapping("/ping")
    public R<String> ping() {
        log.info("收到 ping 请求");
        return R.success("pong");
    }
}
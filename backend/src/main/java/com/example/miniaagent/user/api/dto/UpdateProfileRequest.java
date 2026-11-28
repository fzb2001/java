package com.example.miniaagent.user.api.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改个人资料请求
 */
@Data
public class UpdateProfileRequest {

    /**
     * 新显示名；空白表示清空，展示时回退登录名
     */
    @Size(max = 50, message = "昵称最长 50 个字符")
    private String nickname;
}

package com.example.miniaagent.user.api.controller;

import com.example.miniaagent.auth.UserContext;
import com.example.miniaagent.common.response.R;
import com.example.miniaagent.user.api.dto.ChangePasswordRequest;
import com.example.miniaagent.user.api.dto.UpdateProfileRequest;
import com.example.miniaagent.user.api.vo.UserVO;
import com.example.miniaagent.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 个人资料接口
 * <p>
 * 路径固定为 {@code /me}，不接受用户 ID 参数：一旦接受 ID，
 * 就必须在每个方法里重复写「这个 ID 是不是当前用户」的校验，
 * 而漏写一次就是水平越权。
 */
@Slf4j
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    /**
     * 修改显示名
     *
     * @param request 新昵称
     * @return 更新后的用户
     */
    @PutMapping("/me")
    public R<UserVO> updateProfile(@Valid @RequestBody UpdateProfileRequest request) {
        Long userId = UserContext.require().id();
        return R.success(UserVO.from(userService.updateNickname(userId, request.getNickname())));
    }

    /**
     * 修改密码
     *
     * @param request 原密码与新密码
     * @return 成功
     */
    @PutMapping("/me/password")
    public R<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        Long userId = UserContext.require().id();
        userService.changePassword(userId, request.getOldPassword(), request.getNewPassword());
        return R.success();
    }
}

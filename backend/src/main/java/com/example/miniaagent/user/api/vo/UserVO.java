package com.example.miniaagent.user.api.vo;

import com.example.miniaagent.user.domain.User;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户信息（对外）
 * <p>
 * 没有 passwordHash 字段，且永远不会有：VO 是唯一会离开服务端的用户结构，
 * 把哈希留在这里等于给它开了一条随序列化泄露的通道。
 */
@Data
@Builder
public class UserVO {

    /**
     * 用户 ID
     */
    private Long id;

    /**
     * 登录名
     */
    private String username;

    /**
     * 显示名
     */
    private String nickname;

    /**
     * 角色：ADMIN / USER
     */
    private String role;

    /**
     * 注册时间
     */
    private LocalDateTime createTime;

    /**
     * 最近登录时间
     */
    private LocalDateTime lastLoginTime;

    /**
     * 实体转 VO
     *
     * @param user 用户实体
     * @return VO
     */
    public static UserVO from(User user) {
        return UserVO.builder()
                .id(user.getId())
                .username(user.getUsername())
                .nickname(user.getNickname())
                .role(user.getRole())
                .createTime(user.getCreateTime())
                .lastLoginTime(user.getLastLoginTime())
                .build();
    }
}

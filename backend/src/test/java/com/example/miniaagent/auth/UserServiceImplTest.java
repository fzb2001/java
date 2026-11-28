package com.example.miniaagent.auth;

import com.example.miniaagent.common.exception.BusinessException;
import com.example.miniaagent.user.domain.User;
import com.example.miniaagent.user.domain.repository.UserRepository;
import com.example.miniaagent.user.service.impl.UserServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 注册 / 登录 / 改密
 * <p>
 * 强度用 4 只是为了测试跑得快；线上是 10（见 AuthConfig）。
 */
class UserServiceImplTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = new BCryptPasswordEncoder(4);
        userService = new UserServiceImpl(userRepository, passwordEncoder);
    }

    @Test
    void register_hashesPasswordAndNormalizesUsername() {
        when(userRepository.findByUsername("alice")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(1L);
            return saved;
        });

        User created = userService.register("  ALICE ", "secret123", null);

        assertEquals("alice", created.getUsername());
        assertEquals("alice", created.getNickname(), "昵称为空时回退登录名");
        assertEquals("USER", created.getRole(), "注册入口不能产生管理员");
        assertEquals(1, created.getStatus());
        assertNotEquals("secret123", created.getPasswordHash(), "明文密码绝不能落库");
        assertTrue(passwordEncoder.matches("secret123", created.getPasswordHash()));
    }

    @Test
    void register_duplicateUsername_returns409() {
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(user(1L, "alice", "hash", 1)));

        BusinessException e = assertThrows(BusinessException.class,
                () -> userService.register("alice", "secret123", null));

        assertEquals(409, e.getHttpStatus());
        verify(userRepository, never()).save(any());
    }

    @Test
    void register_uniqueIndexRace_mapsTo409() {
        when(userRepository.findByUsername("alice")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenThrow(new DuplicateKeyException("uk_username"));

        BusinessException e = assertThrows(BusinessException.class,
                () -> userService.register("alice", "secret123", null));

        assertEquals(409, e.getHttpStatus(), "并发注册同名不能变成 500");
    }

    @Test
    void authenticate_correctPassword_returnsUser() {
        User stored = user(1L, "alice", passwordEncoder.encode("secret123"), 1);
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(stored));

        assertEquals(1L, userService.authenticate("alice", "secret123").getId());
    }

    @Test
    void authenticate_wrongPassword_returns401WithGenericMessage() {
        User stored = user(1L, "alice", passwordEncoder.encode("secret123"), 1);
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(stored));

        BusinessException e = assertThrows(BusinessException.class,
                () -> userService.authenticate("alice", "wrong"));

        assertEquals(401, e.getHttpStatus());
        assertEquals("用户名或密码错误", e.getMessage());
    }

    @Test
    void authenticate_unknownUser_usesSameMessageAsWrongPassword() {
        when(userRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        BusinessException e = assertThrows(BusinessException.class,
                () -> userService.authenticate("ghost", "whatever"));

        assertEquals(401, e.getHttpStatus());
        assertEquals("用户名或密码错误", e.getMessage(), "两种失败必须不可区分，否则可以枚举账号");
    }

    @Test
    void authenticate_disabledAccount_returns403() {
        User stored = user(1L, "alice", passwordEncoder.encode("secret123"), 0);
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(stored));

        BusinessException e = assertThrows(BusinessException.class,
                () -> userService.authenticate("alice", "secret123"));

        assertEquals(403, e.getHttpStatus());
    }

    @Test
    void changePassword_wrongOldPassword_returns400() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(
                user(1L, "alice", passwordEncoder.encode("secret123"), 1)));

        BusinessException e = assertThrows(BusinessException.class,
                () -> userService.changePassword(1L, "wrong", "newsecret"));

        assertEquals(400, e.getHttpStatus());
        assertEquals("原密码不正确", e.getMessage());
    }

    @Test
    void changePassword_sameAsOld_returns400() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(
                user(1L, "alice", passwordEncoder.encode("secret123"), 1)));

        BusinessException e = assertThrows(BusinessException.class,
                () -> userService.changePassword(1L, "secret123", "secret123"));

        assertEquals(400, e.getHttpStatus());
        assertEquals("新密码不能与原密码相同", e.getMessage());
    }

    @Test
    void changePassword_success_storesNewHash() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(
                user(1L, "alice", passwordEncoder.encode("secret123"), 1)));

        userService.changePassword(1L, "secret123", "newsecret");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).update(captor.capture());
        assertTrue(passwordEncoder.matches("newsecret", captor.getValue().getPasswordHash()));
    }

    @Test
    void updateNickname_blank_clearsToNull() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(
                user(1L, "alice", "hash", 1)));

        userService.updateNickname(1L, "   ");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).update(captor.capture());
        assertNull(captor.getValue().getNickname(), "空白昵称视为清空，展示时回退登录名");
    }

    @Test
    void requireById_missing_returns401() {
        when(userRepository.findById(9L)).thenReturn(Optional.empty());

        BusinessException e = assertThrows(BusinessException.class, () -> userService.requireById(9L));

        assertEquals(401, e.getHttpStatus(), "令牌有效但账号已删，应让前端重新登录");
    }

    private User user(Long id, String username, String hash, int status) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setPasswordHash(hash);
        user.setRole("USER");
        user.setStatus(status);
        return user;
    }
}

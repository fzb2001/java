package com.example.miniaagent.agent.service.impl;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.repository.AgentRepository;
import com.example.miniaagent.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * AgentServiceImpl 单元测试
 * <p>
 * 覆盖 P1-2：update / delete 按影响行数判定记录不存在时返回 404 语义。
 */
class AgentServiceImplTest {

    private AgentRepository agentRepository;
    private AgentServiceImpl agentService;

    @BeforeEach
    void setUp() {
        agentRepository = mock(AgentRepository.class);
        agentService = new AgentServiceImpl(agentRepository);
    }

    @Test
    void update_missingRecord_throws404() {
        Agent agent = agent(99L, "NewName");
        when(agentRepository.update(agent)).thenReturn(0);
        when(agentRepository.findById(99L)).thenReturn(Optional.empty());

        BusinessException e = assertThrows(BusinessException.class, () -> agentService.update(agent));
        assertEquals(404, e.getHttpStatus());
        assertEquals(404, e.getCode());
    }

    @Test
    void update_existingRecordWithNoChange_succeeds() {
        // MySQL 值未变化时受影响行数同样为 0，但记录存在，不应误判 404
        Agent agent = agent(1L, "SameName");
        when(agentRepository.update(agent)).thenReturn(0);
        when(agentRepository.findById(1L)).thenReturn(Optional.of(agent));

        assertDoesNotThrow(() -> agentService.update(agent));
    }

    @Test
    void delete_missingRecord_throws404() {
        when(agentRepository.deleteById(99L)).thenReturn(0);

        BusinessException e = assertThrows(BusinessException.class, () -> agentService.deleteById(99L));
        assertEquals(404, e.getHttpStatus());
        assertEquals(404, e.getCode());
        assertEquals("Agent 不存在", e.getMessage());
    }

    @Test
    void delete_existingRecord_succeeds() {
        when(agentRepository.deleteById(1L)).thenReturn(1);

        assertDoesNotThrow(() -> agentService.deleteById(1L));
    }

    @Test
    void create_setsCreateAndUpdateTime() {
        Agent agent = agent(null, "NewAgent");
        when(agentRepository.save(agent)).thenReturn(agent);

        Agent created = agentService.create(agent);

        assertNotNull(created.getCreateTime());
        assertNotNull(created.getUpdateTime());
        assertEquals(created.getCreateTime(), created.getUpdateTime());
    }

    @Test
    void update_setsUpdateTimeAndReturnsPersistedRecord() {
        Agent agent = agent(1L, "NewName");
        Agent persisted = agent(1L, "NewName");
        persisted.setCreateTime(LocalDateTime.of(2026, 11, 5, 10, 0, 0));
        when(agentRepository.update(agent)).thenReturn(1);
        when(agentRepository.findById(1L)).thenReturn(Optional.of(persisted));

        Agent updated = agentService.update(agent);

        assertNotNull(agent.getUpdateTime(), "更新时须刷新 updateTime");
        // 回读结果保证 update 返回的 VO 不再丢失 createTime
        assertNotNull(updated.getCreateTime());
        assertEquals(persisted, updated);
    }

    private Agent agent(Long id, String name) {
        Agent agent = new Agent();
        agent.setId(id);
        agent.setName(name);
        return agent;
    }
}

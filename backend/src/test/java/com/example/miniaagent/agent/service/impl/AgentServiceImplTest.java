package com.example.miniaagent.agent.service.impl;

import com.example.miniaagent.agent.cache.AgentCache;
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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * AgentServiceImpl 单元测试
 * <p>
 * 覆盖 P1-2：update / delete 按影响行数判定记录不存在时返回 404 语义。
 */
class AgentServiceImplTest {

    private AgentRepository agentRepository;
    private AgentCache agentCache;
    private AgentServiceImpl agentService;

    @BeforeEach
    void setUp() {
        agentRepository = mock(AgentRepository.class);
        agentCache = mock(AgentCache.class);
        agentService = new AgentServiceImpl(agentRepository, agentCache);
    }

    @Test
    void getById_cacheHit_skipsRepository() {
        Agent cached = agent(1L, "cached");
        when(agentCache.find(1L)).thenReturn(Optional.of(cached));

        assertSame(cached, agentService.getById(1L));
        verifyNoInteractions(agentRepository);
    }

    @Test
    void getById_cacheMiss_readsDatabaseAndPopulatesCache() {
        Agent stored = agent(2L, "db");
        when(agentCache.find(2L)).thenReturn(Optional.empty());
        when(agentRepository.findById(2L)).thenReturn(Optional.of(stored));

        assertSame(stored, agentService.getById(2L));
        verify(agentCache).put(stored);
    }

    @Test
    void getById_missing_returnsNullWithoutCaching() {
        when(agentCache.find(9L)).thenReturn(Optional.empty());
        when(agentRepository.findById(9L)).thenReturn(Optional.empty());

        assertEquals(null, agentService.getById(9L));
        verify(agentCache, org.mockito.Mockito.never()).put(any());
    }

    @Test
    void update_evictsCache() {
        Agent agent = agent(1L, "NewName");
        when(agentRepository.update(agent)).thenReturn(1);
        when(agentRepository.findById(1L)).thenReturn(Optional.of(agent));

        agentService.update(agent);

        // 不失效的话，下一次 getById 拿到的还是旧名字
        verify(agentCache).evict(1L);
    }

    @Test
    void delete_evictsCache() {
        when(agentRepository.deleteById(1L)).thenReturn(1);

        agentService.deleteById(1L);

        verify(agentCache).evict(1L);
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

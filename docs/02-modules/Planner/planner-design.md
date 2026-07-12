ADR-001：Planner 采用可替换的规划策略

决策



Planner 不绑定具体规划实现。



Planner 的职责是生成 ExecutionPlan。



ExecutionPlan 可以来自不同的规划策略。



第一阶段（V1）



采用规则模板（Template Strategy）生成 ExecutionPlan。



第二阶段（V2）



引入 LLM Strategy。



复杂任务交由 LLM 规划。



第三阶段（V3）



根据任务类型自动选择最优规划策略。


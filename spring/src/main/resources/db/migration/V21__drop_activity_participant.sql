-- V21：完成节点库切换。
--
-- 1. 办理人规则增加 ROLE：角色规则仍需要（例如“管理员审批”“财务角色审批”）。
-- 2. 删除活动级审批人规则表 workflow_participant：办理人统一在节点库配置。

alter table workflow_node_participant
    drop constraint ck_workflow_node_participant_rule_type;

alter table workflow_node_participant
    add constraint ck_workflow_node_participant_rule_type
        check (rule_type in ('USER', 'DEPT', 'ROLE'));

comment on table workflow_node_participant is
    '人工节点办理人：选人（USER）、选部门（DEPT，可再选主管/全员）或选角色（ROLE）';

drop table if exists workflow_participant;

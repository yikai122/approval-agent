-- V4 已把申请人迁移到 applicant_user_id，旧的 applicant_id 列不再使用
alter table approval_request drop column applicant_id;

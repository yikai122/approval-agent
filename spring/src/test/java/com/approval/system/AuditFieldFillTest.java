package com.approval.system;

import com.approval.security.LoginUser;
import com.approval.system.entity.SysUser;
import com.approval.system.mapper.SysUserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 公共字段自动填充回归：插入写 created_id/updated_id，更新写 updated_time/updated_id。
 *
 * <p>只靠数据库默认值会让 created_id 永远为空、updated_time 停在插入时刻，
 * 企业审计要求“谁建、谁改、何时改”必须可查。
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:audit_fill;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
class AuditFieldFillTest {

    private static final long ACTOR_ID = 999L;

    @Autowired
    private SysUserMapper userMapper;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void insertAndUpdateFillAuditFields() throws Exception {
        LoginUser actor = new LoginUser(ACTOR_ID, "probe", "x", "probe",
                true, true, List.of(), List.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(actor, null, actor.getAuthorities()));

        SysUser user = new SysUser();
        user.setUsername("audit_fill_probe");
        user.setPassword("x");
        userMapper.insert(user);

        SysUser created = userMapper.selectById(user.getId());
        assertThat(created.getUuid()).as("uuid 应由自动填充写入").isNotBlank();
        assertThat(created.getIsDeleted()).isFalse();
        assertThat(created.getCreatedId()).as("created_id 应写入当前登录用户").isEqualTo(ACTOR_ID);
        assertThat(created.getUpdatedId()).as("updated_id 应写入当前登录用户").isEqualTo(ACTOR_ID);

        OffsetDateTime before = created.getUpdatedTime();
        Thread.sleep(20);
        created.setNickname("改过的昵称");
        userMapper.updateById(created);

        SysUser updated = userMapper.selectById(user.getId());
        assertThat(updated.getUpdatedTime()).as("updated_time 应在更新时前进").isAfter(before);
        assertThat(updated.getUpdatedId()).isEqualTo(ACTOR_ID);
    }
}

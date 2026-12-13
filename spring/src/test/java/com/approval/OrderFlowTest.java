package com.approval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 审批主链路：部门主管 → 管理员两级审批，含越权、驳回、撤回。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderFlowTest {

    private static final String ADMIN_PASSWORD = "TestAdmin@12345";
    private static final String USER_PASSWORD = "TestUser@12345";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SessionRegistry sessionRegistry;

    private Browser admin;

    @BeforeEach
    void setUp() throws Exception {
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            for (SessionInformation information : sessionRegistry.getAllSessions(principal, false)) {
                information.expireNow();
                sessionRegistry.removeSessionInformation(information.getSessionId());
            }
        }
        jdbcTemplate.update("delete from work_effort_status");
        jdbcTemplate.update("delete from work_effort_party_assignment");
        jdbcTemplate.update("delete from work_effort_node");
        jdbcTemplate.update("delete from work_effort");
        jdbcTemplate.update("delete from order_item");
        jdbcTemplate.update("delete from order_header_change");
        jdbcTemplate.update("delete from order_header");
        jdbcTemplate.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username <> 'admin')");
        jdbcTemplate.update("delete from sys_dept");
        jdbcTemplate.update("update sys_user set dept_id = null where username <> 'admin'");
        jdbcTemplate.update("delete from sys_user where username <> 'admin'");
        jdbcTemplate.update("update sys_user set failed_attempts = 0, locked_until = null where username = 'admin'");

        admin = login("admin", ADMIN_PASSWORD);
    }

    @Test
    void approvalRoutesThroughManagerThenAdmin() throws Exception {
        Fixture fixture = createFixture();

        JsonNode created = postJson(fixture.applicant(), "/api/orders",
                Map.of("title", "差旅报销", "orderType", "EXPENSE_REIMBURSEMENT", "reason", "上海出差 3 天",
                        "expenseCategory", "TRAVEL", "expenseDate", "2026-12-10",
                        "payeeName", "张三",
                        "items", java.util.List.of(java.util.Map.of("itemName", "差旅", "quantity", 1, "unitPrice", 3200))));
        long requestId = created.path("data").asLong();
        assertThat(requestId).isPositive();

        // 申请人看不到待办
        mockMvc.perform(get("/api/orders/todo").session(fixture.applicant().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        // 主管有待办，并能通过第 1 步
        mockMvc.perform(get("/api/orders/todo").session(fixture.manager().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].currentStep").value(1));

        postJson(fixture.manager(), "/api/orders/" + requestId + "/approve",
                Map.of("comment", "同意"))
                .path("code");

        // 主管已完成，不能再审
        mockMvc.perform(post("/api/orders/" + requestId + "/approve")
                        .session(fixture.manager().session())
                        .header(fixture.manager().headerName(), fixture.manager().token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        // 轮到管理员
        mockMvc.perform(get("/api/orders/todo").session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].currentStep").value(2));

        postJson(admin, "/api/orders/" + requestId + "/approve", Map.of("comment", "批准"));

        mockMvc.perform(get("/api/orders/" + requestId).session(fixture.applicant().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.tasks.length()").value(2))
                .andExpect(jsonPath("$.data.tasks[0].status").value("APPROVED"))
                .andExpect(jsonPath("$.data.tasks[1].status").value("APPROVED"))
                .andExpect(jsonPath("$.data.finishedAt").exists());
    }

    @Test
    void draftLifecycleSavesUpdatesSubmitsAndDeletes() throws Exception {
        Fixture fixture = createFixture();

        JsonNode created = postJson(fixture.applicant(), "/api/orders/draft", Map.of(
                "title", "暂存采购单",
                "orderType", "PURCHASE",
                "expectArrivalDate", "2026-12-25",
                "items", List.of(
                        Map.of("itemName", "服务器", "quantity", 2, "unitPrice", 4300, "unit", "台"),
                        Map.of("itemName", "交换机", "quantity", 1, "unitPrice", 800, "unit", "台"))));
        long orderId = created.path("data").asLong();
        assertThat(orderId).isPositive();

        mockMvc.perform(get("/api/orders/" + orderId).session(fixture.applicant().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.documentStatus").value("DRAFT"))
                .andExpect(jsonPath("$.data.totalAmount").value(9400.00))
                .andExpect(jsonPath("$.data.items.length()").value(2));

        // 改明细：旧行必须物理删除，否则会撞 (change_id, seq_no) 唯一键
        Map<String, Object> update = Map.of(
                "title", "暂存采购单 v2",
                "orderType", "PURCHASE",
                "expectArrivalDate", "2026-12-26",
                "items", List.of(Map.of("itemName", "服务器", "quantity", 3, "unitPrice", 4300, "unit", "台")));
        mockMvc.perform(put("/api/orders/" + orderId + "/draft")
                        .session(fixture.applicant().session())
                        .header(fixture.applicant().headerName(), fixture.applicant().token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/orders/" + orderId).session(fixture.applicant().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("暂存采购单 v2"))
                .andExpect(jsonPath("$.data.totalAmount").value(12900.00))
                .andExpect(jsonPath("$.data.items.length()").value(1));

        postJson(fixture.applicant(), "/api/orders/" + orderId + "/submit", Map.of());

        mockMvc.perform(get("/api/orders/" + orderId).session(fixture.applicant().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.currentStep").value(1));

        mockMvc.perform(get("/api/orders/initiated?page=1&size=10&status=PENDING&orderType=PURCHASE")
                        .session(fixture.applicant().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].canWithdraw").value(true));

        mockMvc.perform(get("/api/orders/todo?page=1&size=10").session(fixture.manager().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].canApprove").value(true));

        JsonNode second = postJson(fixture.applicant(), "/api/orders/draft", Map.of(
                "title", "待删除草稿",
                "orderType", "EXPENSE_REIMBURSEMENT",
                "items", List.of(Map.of("itemName", "打车", "quantity", 1, "unitPrice", 35.5))));
        long secondId = second.path("data").asLong();

        mockMvc.perform(delete("/api/orders/" + secondId)
                        .session(fixture.applicant().session())
                        .header(fixture.applicant().headerName(), fixture.applicant().token()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/orders/" + secondId).session(fixture.applicant().session()))
                .andExpect(status().isNotFound());
    }

    @Test
    void applicantCannotApproveOwnRequest() throws Exception {
        Fixture fixture = createFixture();
        long requestId = createRequest(fixture);

        MvcResult result = mockMvc.perform(post("/api/orders/" + requestId + "/approve")
                        .session(fixture.applicant().session())
                        .header(fixture.applicant().headerName(), fixture.applicant().token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andReturn();
        assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("403");
    }

    @Test
    void rejectRequiresComment() throws Exception {
        Fixture fixture = createFixture();
        long requestId = createRequest(fixture);

        MvcResult result = mockMvc.perform(post("/api/orders/" + requestId + "/reject")
                        .session(fixture.manager().session())
                        .header(fixture.manager().headerName(), fixture.manager().token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andReturn();
        assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("驳回必须填写意见");

        postJson(fixture.manager(), "/api/orders/" + requestId + "/reject",
                Map.of("comment", "金额超标"));

        mockMvc.perform(get("/api/orders/" + requestId).session(fixture.applicant().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.tasks[0].comment").value("金额超标"));
    }

    @Test
    void withdrawStopsApproval() throws Exception {
        Fixture fixture = createFixture();
        long requestId = createRequest(fixture);

        postJson(fixture.applicant(), "/api/orders/" + requestId + "/withdraw", Map.of());

        mockMvc.perform(get("/api/orders/" + requestId).session(fixture.applicant().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("WITHDRAWN"))
                .andExpect(jsonPath("$.data.tasks[0].status").value("SKIPPED"));

        mockMvc.perform(post("/api/orders/" + requestId + "/approve")
                        .session(fixture.manager().session())
                        .header(fixture.manager().headerName(), fixture.manager().token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void strangerCannotViewRequest() throws Exception {
        Fixture fixture = createFixture();
        long requestId = createRequest(fixture);

        Browser stranger = createUser("stranger", "路人甲", null);
        mockMvc.perform(get("/api/orders/" + requestId).session(stranger.session()))
                .andExpect(status().isForbidden());
    }

    @Test
    void linesProduceTotalAmountAndAreReturned() throws Exception {
        Fixture fixture = createFixture();

        JsonNode created = postJson(fixture.applicant(), "/api/orders", Map.of(
                "title", "采购服务器与交换机",
                "orderType", "PURCHASE",
                "expectArrivalDate", "2026-12-27",
                "items", List.of(
                        Map.of("itemName", "服务器", "quantity", 2, "unitPrice", 4300, "unit", "台"),
                        Map.of("itemName", "交换机", "quantity", 1, "unitPrice", 800, "unit", "台"))));
        long requestId = created.path("data").asLong();

        mockMvc.perform(get("/api/orders/" + requestId).session(fixture.applicant().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalAmount").value(9400.00))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].itemName").value("服务器"))
                .andExpect(jsonPath("$.data.items[0].amount").value(8600.00))
                .andExpect(jsonPath("$.data.orderNo").isNotEmpty());
    }

    // ------------------------------------------------------------ 审批超时终止

    /**
     * workflow-runtime.md §2.1 + order.md §3：deadline_at 到期后实例写 TERMINATED / APPROVAL_TIMEOUT，
     * 单据审批结论保持原值；同时必须清空 order_header.current_approver_id，
     * 否则审批人"待办"（status=PENDING 且 current_approver_id=我）里仍能看到该单。
     */
    @Test
    void expiredOrderApproveClearsApproverAndLeavesTodo() throws Exception {
        Fixture fixture = createFixture();
        long requestId = createRequest(fixture);
        expireDeadline(requestId);

        // 超时前，主管待办里确实有这条单
        mockMvc.perform(get("/api/orders/todo").session(fixture.manager().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        // 超时后点通过：业务错误（4xx），不锁文案
        mockMvc.perform(post("/api/orders/" + requestId + "/approve")
                        .session(fixture.manager().session())
                        .header(fixture.manager().headerName(), fixture.manager().token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"同意\"}"))
                .andExpect(status().is4xxClientError());

        MvcResult todoResult = mockMvc.perform(
                        get("/api/orders/todo").session(fixture.manager().session()))
                .andExpect(status().isOk())
                .andReturn();

        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(approverIdOf(requestId))
                .as("超时终止后必须清空 order_header.current_approver_id")
                .isNull();
        softly.assertThat(statusOf(requestId))
                .as("单据审批结论保持原值（order.md §3：TERMINATED 不清结论）")
                .isEqualTo("PENDING");
        softly.assertThat(jdbcTemplate.queryForObject(
                        "select current_state from work_effort where order_id = ?",
                        String.class, requestId))
                .as("实例应到达 TERMINATED")
                .isEqualTo("TERMINATED");
        softly.assertThat(objectMapper.readTree(
                        todoResult.getResponse().getContentAsString(StandardCharsets.UTF_8))
                        .path("data").path("total").asInt())
                .as("超时后该单不得再出现在审批人待办里")
                .isZero();
        softly.assertAll();
    }

    /**
     * reject 触发超时同样要走终止收尾：清空当前审批人、单据结论保持 PENDING、实例 TERMINATED。
     */
    @Test
    void expiredOrderRejectClearsApproverAndLeavesTodo() throws Exception {
        Fixture fixture = createFixture();
        long requestId = createRequest(fixture);
        expireDeadline(requestId);

        mockMvc.perform(post("/api/orders/" + requestId + "/reject")
                        .session(fixture.manager().session())
                        .header(fixture.manager().headerName(), fixture.manager().token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"金额超标\"}"))
                .andExpect(status().is4xxClientError());

        MvcResult todoResult = mockMvc.perform(
                        get("/api/orders/todo").session(fixture.manager().session()))
                .andExpect(status().isOk())
                .andReturn();

        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(approverIdOf(requestId))
                .as("超时终止后必须清空 order_header.current_approver_id")
                .isNull();
        softly.assertThat(statusOf(requestId)).isEqualTo("PENDING");
        softly.assertThat(jdbcTemplate.queryForObject(
                        "select current_state from work_effort where order_id = ?",
                        String.class, requestId))
                .isEqualTo("TERMINATED");
        softly.assertThat(objectMapper.readTree(
                        todoResult.getResponse().getContentAsString(StandardCharsets.UTF_8))
                        .path("data").path("total").asInt())
                .as("超时后该单不得再出现在审批人待办里")
                .isZero();
        softly.assertAll();
    }

    /**
     * 回归：未超时的单子通过后，当前审批人必须指向下一节点审批人（不能被本次收尾逻辑清空）。
     */
    @Test
    void approveBeforeDeadlineMovesCurrentApproverForward() throws Exception {
        Fixture fixture = createFixture();
        long requestId = createRequest(fixture);
        jdbcTemplate.update("update work_effort set deadline_at = ? where order_id = ?",
                java.time.OffsetDateTime.now().plusHours(2), requestId);

        postJson(fixture.manager(), "/api/orders/" + requestId + "/approve", Map.of("comment", "同意"));

        Long adminId = jdbcTemplate.queryForObject(
                "select id from sys_user where username = 'admin'", Long.class);
        assertThat(approverIdOf(requestId))
                .as("通过后当前审批人应指向下一节点（管理员）")
                .isEqualTo(adminId);
        assertThat(statusOf(requestId)).isEqualTo("PENDING");
        mockMvc.perform(get("/api/orders/todo").session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
    }

    /**
     * V17：单据头/单据体新增业务字段必须落库可回读；金额按 ERP 口径拆分税额。
     * 单价为不含税价：数量 1 × 单价 100，税率 13% → 不含税 100、税额 13、价税合计 113。
     */
    @Test
    void orderCarriesBusinessFieldsAndSplitsTax() throws Exception {
        Fixture fixture = createFixture();

        JsonNode created = postJson(fixture.applicant(), "/api/orders", Map.ofEntries(
                Map.entry("title", "采购服务器"),
                Map.entry("orderType", "PURCHASE"),
                Map.entry("reason", "机房扩容"),
                Map.entry("expectArrivalDate", "2026-12-20"),
                Map.entry("purchaseMode", "INQUIRY"),
                Map.entry("paymentMethod", "TRANSFER"),
                Map.entry("urgency", "HIGH"),
                Map.entry("costCenter", "CC-1001"),
                Map.entry("projectCode", "PRJ-9"),
                Map.entry("contractNo", "HT-2026-001"),
                Map.entry("paymentTerms", "月结30天"),
                Map.entry("attachmentCount", 2),
                Map.entry("items", List.of(Map.of(
                        "itemName", "服务器",
                        "quantity", 1,
                        "unitPrice", 100,
                        "unit", "台",
                        "spec", "2U 双路",
                        "categoryCode", "IT-HW",
                        "materialCode", "M-001",
                        "taxRate", 0.13)))));
        long orderId = created.path("data").asLong();
        assertThat(orderId).isPositive();

        mockMvc.perform(get("/api/orders/" + orderId).session(fixture.applicant().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.amountExTax").value(100.00))
                .andExpect(jsonPath("$.data.taxAmount").value(13.00))
                .andExpect(jsonPath("$.data.totalAmount").value(113.00))
                .andExpect(jsonPath("$.data.expectArrivalDate").value("2026-12-20"))
                .andExpect(jsonPath("$.data.purchaseMode").value("INQUIRY"))
                .andExpect(jsonPath("$.data.paymentMethod").value("TRANSFER"))
                .andExpect(jsonPath("$.data.urgency").value("HIGH"))
                .andExpect(jsonPath("$.data.costCenter").value("CC-1001"))
                .andExpect(jsonPath("$.data.projectCode").value("PRJ-9"))
                .andExpect(jsonPath("$.data.contractNo").value("HT-2026-001"))
                .andExpect(jsonPath("$.data.attachmentCount").value(2))
                .andExpect(jsonPath("$.data.items[0].unit").value("台"))
                .andExpect(jsonPath("$.data.items[0].spec").value("2U 双路"))
                .andExpect(jsonPath("$.data.items[0].categoryCode").value("IT-HW"))
                .andExpect(jsonPath("$.data.items[0].amountExTax").value(100.00))
                .andExpect(jsonPath("$.data.items[0].taxAmount").value(13.00))
                .andExpect(jsonPath("$.data.items[0].amount").value(113.00));
    }

    /**
     * 折扣按不含税口径扣减：100 - 10 = 90，税额 11.70，价税合计 101.70。
     */
    @Test
    void discountIsAppliedBeforeTax() throws Exception {
        Fixture fixture = createFixture();

        JsonNode created = postJson(fixture.applicant(), "/api/orders", Map.of(
                "title", "折后采购",
                "orderType", "PURCHASE",
                "expectArrivalDate", "2026-12-21",
                "items", List.of(Map.of(
                        "itemName", "交换机",
                        "quantity", 1,
                        "unitPrice", 100,
                        "unit", "台",
                        "taxRate", 0.13,
                        "discountAmount", 10))));
        long orderId = created.path("data").asLong();

        mockMvc.perform(get("/api/orders/" + orderId).session(fixture.applicant().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.amountExTax").value(90.00))
                .andExpect(jsonPath("$.data.taxAmount").value(11.70))
                .andExpect(jsonPath("$.data.totalAmount").value(101.70));
    }

    /**
     * 提交时按类型卡最小必填集合；暂存允许半成品。
     */
    @Test
    void purchaseSubmitRequiresArrivalDateButDraftDoesNot() throws Exception {
        Fixture fixture = createFixture();

        MvcResult rejected = mockMvc.perform(post("/api/orders")
                        .session(fixture.applicant().session())
                        .header(fixture.applicant().headerName(), fixture.applicant().token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "缺到货日",
                                "orderType", "PURCHASE",
                                "items", List.of(Map.of("itemName", "服务器", "quantity", 1,
                                        "unitPrice", 100, "unit", "台"))))))
                .andExpect(status().isBadRequest())
                .andReturn();
        assertThat(objectMapper.readTree(
                        rejected.getResponse().getContentAsString(StandardCharsets.UTF_8))
                        .path("message").asText())
                .contains("期望到货");

        // 暂存不校验类型必填，允许存半成品
        JsonNode draft = postJson(fixture.applicant(), "/api/orders/draft", Map.of(
                "title", "半成品采购单",
                "orderType", "PURCHASE",
                "items", List.of(Map.of("itemName", "服务器", "quantity", 1, "unitPrice", 100))));
        assertThat(draft.path("data").asLong()).isPositive();
    }

    @Test
    void expenseSubmitRequiresCategoryAndDate() throws Exception {
        Fixture fixture = createFixture();

        MvcResult rejected = mockMvc.perform(post("/api/orders")
                        .session(fixture.applicant().session())
                        .header(fixture.applicant().headerName(), fixture.applicant().token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "缺费用类别",
                                "orderType", "EXPENSE_REIMBURSEMENT",
                                "items", List.of(Map.of("itemName", "打车", "quantity", 1,
                                        "unitPrice", 35.5))))))
                .andExpect(status().isBadRequest())
                .andReturn();
        assertThat(objectMapper.readTree(
                        rejected.getResponse().getContentAsString(StandardCharsets.UTF_8))
                        .path("message").asText())
                .contains("费用类别");
    }

    @Test
    void taxRateOutOfRangeAndUnknownVendorAreRejected() throws Exception {
        Fixture fixture = createFixture();

        MvcResult badRate = mockMvc.perform(post("/api/orders")
                        .session(fixture.applicant().session())
                        .header(fixture.applicant().headerName(), fixture.applicant().token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "税率越界",
                                "orderType", "PURCHASE",
                                "expectArrivalDate", "2026-12-22",
                                "items", List.of(Map.of("itemName", "服务器", "quantity", 1,
                                        "unitPrice", 100, "unit", "台", "taxRate", 1.5))))))
                .andExpect(status().isBadRequest())
                .andReturn();
        assertThat(objectMapper.readTree(
                        badRate.getResponse().getContentAsString(StandardCharsets.UTF_8))
                        .path("message").asText())
                .contains("税率");

        MvcResult badVendor = mockMvc.perform(post("/api/orders")
                        .session(fixture.applicant().session())
                        .header(fixture.applicant().headerName(), fixture.applicant().token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "不存在的供应商",
                                "orderType", "PURCHASE",
                                "expectArrivalDate", "2026-12-22",
                                "vendorId", 999999,
                                "items", List.of(Map.of("itemName", "服务器", "quantity", 1,
                                        "unitPrice", 100, "unit", "台"))))))
                .andExpect(status().isBadRequest())
                .andReturn();
        assertThat(objectMapper.readTree(
                        badVendor.getResponse().getContentAsString(StandardCharsets.UTF_8))
                        .path("message").asText())
                .contains("供应商");
    }

    private void expireDeadline(long orderId) {
        jdbcTemplate.update("update work_effort set deadline_at = ? where order_id = ?",
                java.time.OffsetDateTime.now().minusHours(1), orderId);
    }

    private Long approverIdOf(long orderId) {
        List<Long> values = jdbcTemplate.queryForList(
                "select current_approver_id from order_header where id = ?", Long.class, orderId);
        assertThat(values).hasSize(1);
        return values.get(0);
    }

    private String statusOf(long orderId) {
        return jdbcTemplate.queryForObject(
                "select status from order_header where id = ?", String.class, orderId);
    }

    private long createRequest(Fixture fixture) throws Exception {
        JsonNode created = postJson(fixture.applicant(), "/api/orders",
                Map.of("title", "采购申请", "orderType", "PURCHASE",
                        "expectArrivalDate", "2026-12-28",
                        "items", java.util.List.of(java.util.Map.of("itemName", "采购项",
                                "quantity", 1, "unitPrice", 800, "unit", "台"))));
        long id = created.path("data").asLong();
        assertThat(id).isPositive();
        return id;
    }

    private Fixture createFixture() throws Exception {
        Browser manager = createUser("manager", "部门主管", null);
        Browser applicant = createUser("applicant", "申请人", null);

        JsonNode department = postJson(admin, "/api/system/departments",
                Map.of("code", "TECH", "name", "技术部", "managerId", idOf(manager)));
        long departmentId = department.path("data").asLong();
        assertThat(departmentId).isPositive();

        // 把申请人放入该部门
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/system/users/" + idOf(applicant))
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("departmentId", departmentId))))
                .andExpect(status().isOk());

        return new Fixture(manager, applicant);
    }

    private Browser createUser(String username, String nickname, String departmentId) throws Exception {
        Long userRoleId = jdbcTemplate.queryForObject(
                "select id from sys_role where code = 'USER'", Long.class);
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("username", username);
        body.put("password", USER_PASSWORD);
        body.put("nickname", nickname);
        body.put("status", 0);
        body.put("roleIds", List.of(userRoleId));
        if (departmentId != null) {
            body.put("departmentId", departmentId);
        }
        JsonNode created = postJson(admin, "/api/system/users", body);
        long id = created.path("data").asLong();
        assertThat(id).isPositive();
        Browser browser = login(username, USER_PASSWORD);
        browser.userId = id;
        return browser;
    }

    private long idOf(Browser browser) {
        return browser.userId;
    }

    private JsonNode postJson(Browser browser, String url, Map<String, ?> body) throws Exception {
        MvcResult result = mockMvc.perform(post(url)
                        .session(browser.session())
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private Browser login(String username, String password) throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode csrf = objectMapper.readTree(
                csrfResult.getResponse().getContentAsString(StandardCharsets.UTF_8));
        MockHttpSession session = (MockHttpSession) csrfResult.getRequest().getSession(false);
        Browser browser = new Browser(session,
                csrf.path("data").path("headerName").asText(),
                csrf.path("data").path("token").asText());

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .session(session)
                        .header(browser.headerName(), browser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(login.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("\"code\":0");
        return browser;
    }

    private record Fixture(Browser manager, Browser applicant) {
    }

    private static final class Browser {
        private final MockHttpSession session;
        private final String headerName;
        private final String token;
        private long userId;

        private Browser(MockHttpSession session, String headerName, String token) {
            this.session = session;
            this.headerName = headerName;
            this.token = token;
        }

        private MockHttpSession session() {
            return session;
        }

        private String headerName() {
            return headerName;
        }

        private String token() {
            return token;
        }
    }
}

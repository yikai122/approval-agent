package com.approval.workflow.validation;

import com.approval.common.BusinessException;
import com.approval.workflow.condition.ConditionException;
import com.approval.workflow.condition.ConditionParser;
import com.approval.workflow.dto.WorkflowVersionSaveRequest.ActivityRequest;
import com.approval.workflow.dto.WorkflowVersionSaveRequest.TransitionRequest;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程定义发布前校验。
 *
 * <p>规则：恰好一个 SUBMIT、一个 END、至少一个人工/Agent 节点；开始节点是 SUBMIT；
 * NODE 必须绑定节点库且 SUBMIT/END 不得绑定；流转引用合法、不自环、来源不是 END、目标不是 SUBMIT；
 * 同一来源节点的优先级不重复；条件表达式可解析；所有节点从开始节点可达。
 */
public final class WorkflowDefinitionValidator {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String ALWAYS = "ALWAYS";

    private WorkflowDefinitionValidator() {
    }

    public static void validate(String startNodeCode, List<ActivityRequest> activities,
                                List<TransitionRequest> transitions) {
        if (activities == null || activities.isEmpty()) {
            throw new BusinessException("流程至少需要一个节点");
        }
        List<TransitionRequest> edges = transitions == null ? List.of() : transitions;

        Map<String, ActivityRequest> byCode = new LinkedHashMap<>();
        for (ActivityRequest activity : activities) {
            if (byCode.putIfAbsent(activity.nodeCode(), activity) != null) {
                throw new BusinessException("节点编码重复：" + activity.nodeCode());
            }
        }

        long submits = activities.stream().filter(a -> "SUBMIT".equals(a.nodeType())).count();
        long ends = activities.stream().filter(a -> "END".equals(a.nodeType())).count();
        if (submits != 1) {
            throw new BusinessException("流程必须有且仅有一个 SUBMIT 节点");
        }
        if (ends != 1) {
            throw new BusinessException("流程必须有且仅有一个 END 节点");
        }
        if (activities.stream().noneMatch(a -> "NODE".equals(a.nodeType()))) {
            throw new BusinessException("流程至少需要一个 NODE 节点");
        }

        ActivityRequest start = byCode.get(startNodeCode);
        if (start == null || !"SUBMIT".equals(start.nodeType())) {
            throw new BusinessException("开始节点必须是 SUBMIT：" + startNodeCode);
        }

        for (ActivityRequest activity : activities) {
            if ("NODE".equals(activity.nodeType()) && activity.nodeId() == null) {
                throw new BusinessException("节点未绑定节点库：" + activity.nodeCode());
            }
            if (!"NODE".equals(activity.nodeType()) && activity.nodeId() != null) {
                throw new BusinessException("SUBMIT/END 节点不能引用节点库：" + activity.nodeCode());
            }
        }

        Set<String> seenPriority = new HashSet<>();
        for (TransitionRequest transition : edges) {
            ActivityRequest from = byCode.get(transition.fromNodeCode());
            ActivityRequest to = byCode.get(transition.toNodeCode());
            if (from == null) {
                throw new BusinessException("流转来源节点不存在：" + transition.fromNodeCode());
            }
            if (to == null) {
                throw new BusinessException("流转目标节点不存在：" + transition.toNodeCode());
            }
            if (transition.fromNodeCode().equals(transition.toNodeCode())) {
                throw new BusinessException("流转不能指向自身：" + transition.fromNodeCode());
            }
            if ("END".equals(from.nodeType())) {
                throw new BusinessException("END 节点不能有出向流转：" + from.nodeCode());
            }
            if ("SUBMIT".equals(to.nodeType())) {
                throw new BusinessException("不能流转回 SUBMIT 节点：" + to.nodeCode());
            }
            int priority = transition.priority() == null ? 0 : transition.priority();
            if (!seenPriority.add(transition.fromNodeCode() + "#" + priority)) {
                throw new BusinessException("同一来源节点的优先级重复：" + transition.fromNodeCode() + "#" + priority);
            }
            if (!ALWAYS.equals(transition.conditionType())
                    && transition.conditionExpr() != null
                    && !transition.conditionExpr().isBlank()) {
                parseCondition(transition.conditionExpr(), transition.fromNodeCode());
            }
        }

        Map<String, List<String>> adjacency = new HashMap<>();
        for (TransitionRequest transition : edges) {
            adjacency.computeIfAbsent(transition.fromNodeCode(), key -> new ArrayList<>())
                    .add(transition.toNodeCode());
        }
        Set<String> reached = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        reached.add(startNodeCode);
        queue.add(startNodeCode);
        while (!queue.isEmpty()) {
            for (String next : adjacency.getOrDefault(queue.poll(), List.of())) {
                if (reached.add(next)) {
                    queue.add(next);
                }
            }
        }
        for (ActivityRequest activity : activities) {
            if (!reached.contains(activity.nodeCode())) {
                throw new BusinessException("节点不可达：" + activity.nodeCode());
            }
        }
    }

    private static void parseCondition(String expression, String fromCode) {
        Object json;
        try {
            json = MAPPER.readValue(expression, Object.class);
        } catch (Exception e) {
            throw new BusinessException("节点 " + fromCode + " 的流转条件不是合法 JSON");
        }
        try {
            ConditionParser.parse(json);
        } catch (ConditionException e) {
            throw new BusinessException("节点 " + fromCode + " 的流转条件非法：" + e.getMessage());
        }
    }
}

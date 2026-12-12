package com.approval.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 接口契约一致性测试：docs/api.md 与 Spring 实际暴露的端点必须一一对应。
 * 文档是契约来源；新增/删除接口时两边必须同步，否则本测试失败。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiContractTest {

    private static final Pattern DOC_LINE = Pattern.compile("^\\|\\s*(GET|POST|PUT|DELETE|PATCH)\\s*\\|\\s*`([^`]+)`");

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    void documentedEndpointsMatchControllers() throws IOException {
        Set<String> documented = documentedEndpoints();
        Set<String> actual = actualEndpoints();

        assertThat(documented).as("docs/api.md 应能解析出接口").isNotEmpty();

        for (String endpoint : documented) {
            String path = endpoint.substring(endpoint.indexOf(' ') + 1);
            boolean implemented = actual.contains(endpoint) || actual.contains("* " + path);
            assertThat(implemented)
                    .as("文档声明但控制器未实现：%s", endpoint)
                    .isTrue();
        }

        for (String endpoint : actual) {
            if (endpoint.startsWith("* ")) {
                String path = endpoint.substring(2);
                assertThat(documentedPaths(documented))
                        .as("控制器暴露但文档未声明：%s", path)
                        .contains(path);
            } else {
                assertThat(documented)
                        .as("控制器暴露但文档未声明：%s", endpoint)
                        .contains(endpoint);
            }
        }
    }

    private Set<String> documentedEndpoints() throws IOException {
        Path path = Path.of("..", "docs", "api.md");
        if (!Files.exists(path)) {
            path = Path.of("docs", "api.md");
        }
        assertThat(Files.exists(path)).as("契约文件 docs/api.md 应存在").isTrue();

        Set<String> endpoints = new LinkedHashSet<>();
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            Matcher matcher = DOC_LINE.matcher(line.trim());
            if (matcher.find()) {
                String url = matcher.group(2);
                int query = url.indexOf('?');
                endpoints.add(matcher.group(1) + " " + (query >= 0 ? url.substring(0, query) : url));
            }
        }
        return endpoints;
    }

    private Set<String> documentedPaths(Set<String> documented) {
        Set<String> paths = new LinkedHashSet<>();
        for (String endpoint : documented) {
            paths.add(endpoint.substring(endpoint.indexOf(' ') + 1));
        }
        return paths;
    }

    private Set<String> actualEndpoints() {
        Set<String> endpoints = new LinkedHashSet<>();
        for (RequestMappingInfo info : handlerMapping.getHandlerMethods().keySet()) {
            Set<String> patterns = info.getPatternValues();
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            for (String pattern : patterns) {
                if (pattern.startsWith("/actuator") || pattern.startsWith("/error")) {
                    continue;
                }
                if (methods.isEmpty()) {
                    endpoints.add("* " + pattern);
                } else {
                    for (RequestMethod method : methods) {
                        endpoints.add(method.name() + " " + pattern);
                    }
                }
            }
        }
        return endpoints;
    }
}

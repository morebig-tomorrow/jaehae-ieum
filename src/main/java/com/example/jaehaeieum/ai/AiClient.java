package com.example.jaehaeieum.ai;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 모든 AI 호출이 지나는 공통 Client. 저장과 분리해서 쓰고, 실패하면 AiCallException을 던진다.
 * 요청·응답 형식은 jaehae-ieum-ai 저장소의 docs/api-contract.md (v0.2)를 따른다. JSON은 snake_case다.
 */
@Component
@EnableConfigurationProperties(AiProperties.class)
public class AiClient {

    private final AiProperties properties;
    private final ObjectMapper mapper;
    private final MockAiResponder mockResponder;
    private final RestClient restClient;

    public AiClient(AiProperties properties, ObjectMapper mapper, MockAiResponder mockResponder) {
        this.properties = properties;
        this.mapper = mapper;
        this.mockResponder = mockResponder;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.timeoutOrDefault());
        factory.setReadTimeout(properties.timeoutOrDefault());
        this.restClient = RestClient.builder()
                .baseUrl(properties.baseUrl() == null ? "http://localhost:8000" : properties.baseUrl())
                .requestFactory(factory)
                .build();
    }

    /** 호출 전에 기록해 둘 출처. 실제 출처는 응답의 mode로 다시 정한다. */
    public AiSource expectedSource() {
        return properties.isMock() ? AiSource.MOCK : AiSource.LIVE;
    }

    public AiCallResult call(AiAgent agent, ObjectNode request) {
        if (properties.isMock()) {
            MockAiResponder.Response mock = mockResponder.respond(agent, request);
            return new AiCallResult(mock.result(), mock.nextAction(), List.of(), AiSource.MOCK);
        }
        String body;
        try {
            body = restClient.post()
                    .uri(agent.path())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(mapper.writeValueAsString(request))
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            // 422 등도 공통 응답 형식으로 오므로 errors를 꺼내 기록한다.
            throw new AiCallException("AI Service 오류 " + e.getStatusCode().value() + " (" + agent.path() + "): "
                    + errorsOf(e.getResponseBodyAsString()), e);
        } catch (RestClientException e) {
            throw new AiCallException("AI Service 호출 실패 (" + agent.path() + "): " + e.getMessage(), e);
        }
        return parse(agent, body);
    }

    private AiCallResult parse(AiAgent agent, String body) {
        JsonNode root = readTree(agent, body);
        List<String> errors = errors(root);
        if (!root.path("success").asBoolean(false)) {
            throw new AiCallException("AI 분석 실패 (" + agent.path() + "): " + errors);
        }
        JsonNode result = root.get("result");
        if (result == null || !result.isObject()) {
            throw new AiCallException("AI 응답에 result 객체가 없습니다 (" + agent.path() + ")");
        }
        JsonNode nextAction = root.get("next_action");
        AiSource source = "mock".equalsIgnoreCase(root.path("mode").asString("")) ? AiSource.MOCK : AiSource.LIVE;
        return new AiCallResult(result, nextAction == null || nextAction.isNull() ? null : nextAction.asString(),
                errors, source);
    }

    private JsonNode readTree(AiAgent agent, String body) {
        try {
            return mapper.readTree(body == null ? "" : body);
        } catch (JacksonException e) {
            throw new AiCallException("AI 응답이 JSON이 아닙니다 (" + agent.path() + ")", e);
        }
    }

    private List<String> errorsOf(String body) {
        try {
            return errors(mapper.readTree(body == null ? "" : body));
        } catch (JacksonException e) {
            return List.of();
        }
    }

    /** errors는 {code, message, field} 객체 배열이다. 화면에 보여줄 수 있는 문장으로 바꾼다. */
    private static List<String> errors(JsonNode root) {
        List<String> errors = new ArrayList<>();
        for (JsonNode error : root.path("errors")) {
            if (error.isObject()) {
                String field = error.path("field").isString() ? " [" + error.path("field").asString() + "]" : "";
                errors.add(error.path("code").asString("ERROR") + ": " + error.path("message").asString("") + field);
            } else {
                errors.add(error.isString() ? error.asString() : error.toString());
            }
        }
        return errors;
    }
}

package com.example.jaehaeieum.ai;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 모든 AI 호출이 지나는 공통 Client. 저장과 분리해서 쓰고, 실패하면 AiCallException을 던진다.
 * AI Service와 주고받는 JSON은 snake_case다.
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

    public AiSource currentSource() {
        return properties.isMock() ? AiSource.MOCK : AiSource.LIVE;
    }

    public AiCallResult call(AiAgent agent, ObjectNode request) {
        if (properties.isMock()) {
            return new AiCallResult(mockResponder.respond(agent, request), null, List.of(), AiSource.MOCK);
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
        } catch (RestClientException e) {
            throw new AiCallException("AI Service 호출 실패 (" + agent.path() + "): " + e.getMessage(), e);
        }
        return parse(agent, body);
    }

    private AiCallResult parse(AiAgent agent, String body) {
        JsonNode root;
        try {
            root = mapper.readTree(body == null ? "" : body);
        } catch (JacksonException e) {
            throw new AiCallException("AI 응답이 JSON이 아닙니다 (" + agent.path() + ")", e);
        }
        List<String> errors = new ArrayList<>();
        for (JsonNode error : root.path("errors")) {
            errors.add(error.isString() ? error.asString() : error.toString());
        }
        if (!root.path("success").asBoolean(false)) {
            throw new AiCallException("AI 응답 실패 (" + agent.path() + "): " + errors);
        }
        JsonNode result = root.get("result");
        if (result == null || !result.isObject()) {
            throw new AiCallException("AI 응답에 result 객체가 없습니다 (" + agent.path() + ")");
        }
        return new AiCallResult(result, root.get("next_action"), errors, AiSource.LIVE);
    }
}

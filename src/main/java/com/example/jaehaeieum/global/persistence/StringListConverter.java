package com.example.jaehaeieum.global.persistence;

import java.util.Arrays;
import java.util.List;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** 짧은 문자열 목록(예: 증상)을 줄바꿈으로 이어 컬럼 하나에 저장한다. 값 안의 줄바꿈은 공백으로 바꾼다. */
@Converter
public class StringListConverter implements AttributeConverter<List<String>, String> {

    @Override
    public String convertToDatabaseColumn(List<String> values) {
        if (values == null || values.isEmpty()) return "";
        return String.join("\n", values.stream().map(v -> v.replace('\n', ' ').trim()).filter(v -> !v.isEmpty()).toList());
    }

    @Override
    public List<String> convertToEntityAttribute(String column) {
        if (column == null || column.isBlank()) return List.of();
        return Arrays.stream(column.split("\n")).filter(v -> !v.isBlank()).toList();
    }
}

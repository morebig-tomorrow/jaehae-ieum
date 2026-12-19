package com.example.jaehaeieum.analysis;

import java.util.Arrays;
import java.util.List;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** 증거 ID 목록을 "1,2,3" 형태의 문자열 컬럼 하나로 저장한다. */
@Converter
public class LongListConverter implements AttributeConverter<List<Long>, String> {

    @Override
    public String convertToDatabaseColumn(List<Long> values) {
        if (values == null || values.isEmpty()) return "";
        return String.join(",", values.stream().map(String::valueOf).toList());
    }

    @Override
    public List<Long> convertToEntityAttribute(String column) {
        if (column == null || column.isBlank()) return List.of();
        return Arrays.stream(column.split(",")).map(String::trim).map(Long::valueOf).toList();
    }
}
